#!/usr/bin/env bash
set -euo pipefail

# Install Noto CJK fonts for Playwright Chinese text/screenshot assertions,
# preferring a cached .deb archive to avoid recurring 10-20 minute Ubuntu EC2
# mirror stalls across parallel frontend-ui shards.

deb_dir="${CJK_FONTS_CACHE_DIR:-$HOME/.cache/ci-fonts-noto-cjk}"
apt_conf_file="${CJK_FONTS_APT_CONF_FILE:-/etc/apt/apt.conf.d/99ci-network}"
apt_mirrors_file="${CJK_FONTS_APT_MIRRORS_FILE:-/etc/apt/apt-mirrors.txt}"
apt_sources_file="${CJK_FONTS_APT_SOURCES_FILE:-/etc/apt/sources.list.d/ubuntu.sources}"
apt_legacy_sources_file="${CJK_FONTS_APT_LEGACY_SOURCES_FILE:-/etc/apt/sources.list}"
fallback_mirror="${CJK_FONTS_FALLBACK_MIRROR:-http://archive.ubuntu.com/ubuntu/}"
matched_cache_key="${CJK_FONTS_MATCHED_CACHE_KEY:-}"
kill_cmd="${CJK_FONTS_KILL_CMD:-kill}"
sudo_kill_cmd="${CJK_FONTS_SUDO_KILL_CMD:-kill}"

total_timeout="${CJK_FONTS_TOTAL_TIMEOUT:-300}"
update_timeout="${CJK_FONTS_UPDATE_TIMEOUT:-45}"
download_timeout="${CJK_FONTS_DOWNLOAD_TIMEOUT:-90}"
fallback_download_timeout="${CJK_FONTS_FALLBACK_DOWNLOAD_TIMEOUT:-120}"
install_timeout="${CJK_FONTS_INSTALL_TIMEOUT:-90}"
dpkg_timeout="${CJK_FONTS_DPKG_TIMEOUT:-60}"
font_verify_timeout="${CJK_FONTS_FONT_VERIFY_TIMEOUT:-30}"
io_timeout="${CJK_FONTS_IO_TIMEOUT:-15}"
kill_after="${CJK_FONTS_KILL_AFTER:-5}"

require_positive_int() {
  local name="$1"
  local value="$2"
  if [[ ! "$value" =~ ^[1-9][0-9]*$ ]]; then
    echo "::error::${name} must be a positive integer (got: ${value})"
    exit 1
  fi
}

require_positive_int "CJK_FONTS_TOTAL_TIMEOUT" "$total_timeout"
require_positive_int "CJK_FONTS_UPDATE_TIMEOUT" "$update_timeout"
require_positive_int "CJK_FONTS_DOWNLOAD_TIMEOUT" "$download_timeout"
require_positive_int "CJK_FONTS_FALLBACK_DOWNLOAD_TIMEOUT" "$fallback_download_timeout"
require_positive_int "CJK_FONTS_INSTALL_TIMEOUT" "$install_timeout"
require_positive_int "CJK_FONTS_DPKG_TIMEOUT" "$dpkg_timeout"
require_positive_int "CJK_FONTS_FONT_VERIFY_TIMEOUT" "$font_verify_timeout"
require_positive_int "CJK_FONTS_IO_TIMEOUT" "$io_timeout"
require_positive_int "CJK_FONTS_KILL_AFTER" "$kill_after"

# Pure-bash millisecond clock (no external `date` process before or after watchdog).
now_ms_val=0
set_now_ms() {
  local rt="${EPOCHREALTIME:-}"
  if [[ "$rt" =~ ^([0-9]+)[.,]([0-9]{3}) ]]; then
    now_ms_val="${BASH_REMATCH[1]}${BASH_REMATCH[2]}"
    return 0
  fi
  if [[ "${EPOCHSECONDS:-}" =~ ^[0-9]+$ ]]; then
    now_ms_val="${EPOCHSECONDS}000"
    return 0
  fi
  now_ms_val=$(( SECONDS * 1000 ))
}

format_ms_as_seconds() {
  local ms="$1"
  printf '%d.%03d\n' $(( ms / 1000 )) $(( ms % 1000 ))
}

is_timeout_exit() {
  local rc="$1"
  [ "$rc" -eq 124 ] || [ "$rc" -eq 137 ]
}

# Split budget_ms into TERM wait + KILL grace so (split_term_ms + split_kill_ms) <= budget_ms.
split_term_ms=0
split_kill_ms=0
split_term_and_kill() {
  local budget_ms="$1"
  local kill_ms max_kill_ms term_ms
  kill_ms=$(( kill_after * 1000 ))
  max_kill_ms=$(( budget_ms * 15 / 100 ))
  if [ "$max_kill_ms" -lt 100 ]; then
    max_kill_ms=100
  fi
  if [ "$kill_ms" -gt "$max_kill_ms" ]; then
    kill_ms="$max_kill_ms"
  fi
  if [ "$kill_ms" -ge "$budget_ms" ]; then
    kill_ms=$(( budget_ms / 2 ))
  fi
  term_ms=$(( budget_ms - kill_ms ))
  if [ "$term_ms" -lt 50 ]; then
    term_ms=50
  fi
  split_term_ms="$term_ms"
  split_kill_ms="$kill_ms"
}

# Inspect /proc to distinguish live non-zombie processes from zombie-only entries.
# Returns: 0 = live non-zombie found, 1 = matching process(es) exist but all are Z/X,
#          2 = /proc unavailable or no matching readable entry.
proc_has_live_pid() {
  local target_pid="$1"
  local stat_file="/proc/${target_pid}/stat"
  local line rest state
  if [ ! -d /proc ] || [ ! -r "$stat_file" ]; then
    return 2
  fi
  if read -r line < "$stat_file" 2>/dev/null; then
    rest="${line##*) }"
    read -r state _ <<< "$rest"
    if [ "$state" != "Z" ] && [ "$state" != "X" ] && [ "$state" != "x" ]; then
      return 0
    fi
    return 1
  fi
  return 2
}

proc_has_live_pgid() {
  local target_pgid="$1"
  if [ ! -d /proc ]; then
    return 2
  fi
  LC_ALL=C awk -v g="$target_pgid" '
    {
      i = index($0, ") ")
      if (i > 0) {
        split(substr($0, i + 2), a, " ")
        if (a[3] == g) {
          seen = 1
          if (a[1] != "Z" && a[1] != "X" && a[1] != "x") {
            live = 1
            exit 0
          }
        }
      }
    }
    END {
      if (live) exit 0
      if (seen) exit 1
      exit 2
    }
  ' /proc/[0-9]*/stat 2>/dev/null
}

# Sets target_state_val to "gone", "alive_owned", or "alive_eperm".
# Distinguishes EPERM (root-owned live group) from ESRCH (nonexistent),
# and treats zombie-only entries as "gone" so teardown never spins on zombies.
target_state_val="gone"
inspect_target_state() {
  local target="$1"
  local err rc proc_rc numeric
  if err="$(LC_ALL=C "$kill_cmd" -0 -- "$target" 2>&1)"; then
    rc=0
  else
    rc=$?
  fi

  if [ "$rc" -ne 0 ]; then
    case "$err" in
      *"Operation not permitted"*|*"not permitted"*|*"EPERM"*)
        target_state_val="alive_eperm"
        ;;
      *)
        target_state_val="gone"
        return 0
        ;;
    esac
  else
    target_state_val="alive_owned"
  fi

  if [[ "$target" == -* ]]; then
    numeric="${target#-}"
    if proc_has_live_pgid "$numeric"; then
      proc_rc=0
    else
      proc_rc=$?
    fi
  else
    numeric="$target"
    if proc_has_live_pid "$numeric"; then
      proc_rc=0
    else
      proc_rc=$?
    fi
  fi

  if [ "$proc_rc" -eq 1 ]; then
    target_state_val="gone"
  fi
  return 0
}

run_sudo_kill_bounded() {
  local sig="$1"
  local target="$2"
  local limit_deadline_ms="$3"
  local rem_ms t_arg k_arg
  set_now_ms
  rem_ms=$(( limit_deadline_ms - now_ms_val ))
  if [ "$rem_ms" -le 40 ]; then
    return 124
  fi
  split_term_and_kill "$rem_ms"
  t_arg="$(format_ms_as_seconds "$split_term_ms")"
  k_arg="$(format_ms_as_seconds "$split_kill_ms")"
  timeout --kill-after="$k_arg" "$t_arg" sudo -n "$sudo_kill_cmd" -s "$sig" -- "$target" 2>/dev/null || true
}

deliver_signal_with_state() {
  local sig="$1"
  local target="$2"
  local state="$3"
  local limit_deadline_ms="$4"
  local numeric="${target#-}"
  if [[ ! "$numeric" =~ ^[1-9][0-9]*$ ]] || [ "$numeric" -le 1 ] || [ "$numeric" -eq "$$" ]; then
    return 0
  fi
  case "$state" in
    alive_owned)
      "$kill_cmd" -s "$sig" -- "$target" 2>/dev/null || true
      ;;
    alive_eperm)
      run_sudo_kill_bounded "$sig" "$target" "$limit_deadline_ms"
      ;;
    gone)
      return 0
      ;;
  esac
}

send_signal_to_target() {
  local sig="$1"
  local target="$2"
  local limit_deadline_ms="$3"
  inspect_target_state "$target"
  deliver_signal_with_state "$sig" "$target" "$target_state_val" "$limit_deadline_ms"
}

terminate_pid_and_pgid() {
  local pid="$1"
  local grace_ms="$2"
  local limit_deadline_ms="$3"
  local known_pgid_state="${4:-}"
  local end_ms max_phase2_end pgid_escalated=0 pid_escalated=0
  if [ -z "$pid" ] || [[ ! "$pid" =~ ^[1-9][0-9]*$ ]] || [ "$pid" -le 1 ] || [ "$pid" -eq "$$" ]; then
    return 0
  fi

  if [ "$grace_ms" -gt 0 ]; then
    if [ -n "$known_pgid_state" ]; then
      deliver_signal_with_state TERM "-$pid" "$known_pgid_state" "$limit_deadline_ms"
    else
      send_signal_to_target TERM "-$pid" "$limit_deadline_ms"
    fi
    send_signal_to_target TERM "$pid" "$limit_deadline_ms"
    known_pgid_state=""

    set_now_ms
    end_ms=$(( now_ms_val + grace_ms ))
    max_phase2_end=$(( limit_deadline_ms - 120 ))
    if [ "$end_ms" -gt "$max_phase2_end" ]; then
      end_ms="$max_phase2_end"
    fi
    while [ "$now_ms_val" -lt "$end_ms" ]; do
      inspect_target_state "-$pid"
      if [ "$target_state_val" = "gone" ]; then
        inspect_target_state "$pid"
        if [ "$target_state_val" = "gone" ]; then
          return 0
        fi
      fi
      set_now_ms
    done
  fi

  if [ -n "$known_pgid_state" ]; then
    if [ "$known_pgid_state" = "alive_eperm" ]; then
      pgid_escalated=1
    fi
    deliver_signal_with_state KILL "-$pid" "$known_pgid_state" "$limit_deadline_ms"
  else
    inspect_target_state "-$pid"
    if [ "$target_state_val" = "alive_eperm" ]; then
      pgid_escalated=1
    fi
    deliver_signal_with_state KILL "-$pid" "$target_state_val" "$limit_deadline_ms"
  fi
  inspect_target_state "$pid"
  if [ "$target_state_val" = "alive_eperm" ]; then
    pid_escalated=1
  fi
  deliver_signal_with_state KILL "$pid" "$target_state_val" "$limit_deadline_ms"

  set_now_ms
  end_ms=$(( now_ms_val + 60 ))
  if [ "$end_ms" -gt "$limit_deadline_ms" ]; then
    end_ms="$limit_deadline_ms"
  fi
  while [ "$now_ms_val" -lt "$end_ms" ]; do
    inspect_target_state "-$pid"
    if [ "$target_state_val" = "alive_eperm" ] && [ "$pgid_escalated" -eq 0 ]; then
      pgid_escalated=1
      deliver_signal_with_state KILL "-$pid" "alive_eperm" "$limit_deadline_ms"
      set_now_ms
      end_ms=$(( now_ms_val + 60 ))
      if [ "$end_ms" -gt "$limit_deadline_ms" ]; then
        end_ms="$limit_deadline_ms"
      fi
      continue
    fi
    if [ "$target_state_val" = "gone" ]; then
      inspect_target_state "$pid"
      if [ "$target_state_val" = "alive_eperm" ] && [ "$pid_escalated" -eq 0 ]; then
        pid_escalated=1
        deliver_signal_with_state KILL "$pid" "alive_eperm" "$limit_deadline_ms"
        set_now_ms
        end_ms=$(( now_ms_val + 60 ))
        if [ "$end_ms" -gt "$limit_deadline_ms" ]; then
          end_ms="$limit_deadline_ms"
        fi
        continue
      fi
      if [ "$target_state_val" = "gone" ]; then
        return 0
      fi
    fi
    set_now_ms
  done
}

bounded_wait_pid() {
  local pid="$1"
  local limit_deadline_ms="$2"
  if [ -z "$pid" ] || [[ ! "$pid" =~ ^[1-9][0-9]*$ ]]; then
    return 0
  fi
  set_now_ms
  while [ "$now_ms_val" -lt "$limit_deadline_ms" ]; do
    inspect_target_state "$pid"
    if [ "$target_state_val" = "gone" ]; then
      wait "$pid" 2>/dev/null || true
      return 0
    fi
    set_now_ms
  done
  inspect_target_state "$pid"
  if [ "$target_state_val" = "gone" ]; then
    wait "$pid" 2>/dev/null || true
  fi
}

cleanup_all_tracked_pgids() {
  local root_pid="$1"
  local grace_ms="$2"
  local tracking_file="$3"
  local limit_deadline_ms="$4"
  local targets=()
  local line p t live end_ms

  if [ -n "$root_pid" ] && [[ "$root_pid" =~ ^[1-9][0-9]*$ ]]; then
    targets+=("-$root_pid" "$root_pid")
  fi
  if [ -n "$tracking_file" ] && [ -f "$tracking_file" ]; then
    while IFS= read -r line; do
      if [[ "$line" =~ ^PGID:([1-9][0-9]*)$ ]]; then
        p="${BASH_REMATCH[1]}"
        targets+=("-$p")
      fi
    done < "$tracking_file"
  fi
  if [ "${#targets[@]}" -eq 0 ]; then
    return 0
  fi

  local live_targets=()
  local live_states=()
  local idx
  for t in "${targets[@]}"; do
    inspect_target_state "$t"
    if [ "$target_state_val" != "gone" ]; then
      live_targets+=("$t")
      live_states+=("$target_state_val")
    fi
  done
  if [ "${#live_targets[@]}" -eq 0 ]; then
    return 0
  fi

  if [ "$grace_ms" -gt 0 ]; then
    for idx in "${!live_targets[@]}"; do
      deliver_signal_with_state TERM "${live_targets[$idx]}" "${live_states[$idx]}" "$limit_deadline_ms"
    done

    set_now_ms
    end_ms=$(( now_ms_val + grace_ms ))
    local max_phase2_end=$(( limit_deadline_ms - 120 ))
    if [ "$end_ms" -gt "$max_phase2_end" ]; then
      end_ms="$max_phase2_end"
    fi
    while [ "$now_ms_val" -lt "$end_ms" ]; do
      live=0
      for t in "${live_targets[@]}"; do
        inspect_target_state "$t"
        if [ "$target_state_val" != "gone" ]; then
          live=1
          break
        fi
      done
      if [ "$live" -eq 0 ]; then
        return 0
      fi
      set_now_ms
    done

    local still_targets=()
    local still_states=()
    for t in "${live_targets[@]}"; do
      inspect_target_state "$t"
      if [ "$target_state_val" != "gone" ]; then
        still_targets+=("$t")
        still_states+=("$target_state_val")
      fi
    done
    live_targets=("${still_targets[@]}")
    live_states=("${still_states[@]}")
    if [ "${#live_targets[@]}" -eq 0 ]; then
      return 0
    fi
  fi

  local escalated_flags=()
  for idx in "${!live_targets[@]}"; do
    if [ "${live_states[$idx]}" = "alive_eperm" ]; then
      escalated_flags+=(1)
    else
      escalated_flags+=(0)
    fi
    deliver_signal_with_state KILL "${live_targets[$idx]}" "${live_states[$idx]}" "$limit_deadline_ms"
  done

  set_now_ms
  end_ms=$(( now_ms_val + 60 ))
  if [ "$end_ms" -gt "$limit_deadline_ms" ]; then
    end_ms="$limit_deadline_ms"
  fi
  while [ "$now_ms_val" -lt "$end_ms" ]; do
    live=0
    for idx in "${!live_targets[@]}"; do
      t="${live_targets[$idx]}"
      inspect_target_state "$t"
      if [ "$target_state_val" = "alive_eperm" ] && [ "${escalated_flags[$idx]}" -eq 0 ]; then
        escalated_flags[idx]=1
        deliver_signal_with_state KILL "$t" "alive_eperm" "$limit_deadline_ms"
        set_now_ms
        end_ms=$(( now_ms_val + 60 ))
        if [ "$end_ms" -gt "$limit_deadline_ms" ]; then
          end_ms="$limit_deadline_ms"
        fi
        live=1
      elif [ "$target_state_val" != "gone" ]; then
        live=1
      fi
    done
    if [ "$live" -eq 0 ]; then
      return 0
    fi
    set_now_ms
  done
}

cleanup_recorded_workdirs() {
  local tracking_file="$1"
  local limit_deadline_ms="$2"
  local line dir rem_ms t_arg k_arg rc status=0
  if [ -z "$tracking_file" ] || [ ! -f "$tracking_file" ]; then
    return 0
  fi
  while IFS= read -r line; do
    if [[ "$line" == WORKDIR:* ]]; then
      dir="${line#WORKDIR:}"
      if [ -n "$dir" ] && [ -d "$dir" ]; then
        set_now_ms
        rem_ms=$(( limit_deadline_ms - now_ms_val ))
        if [ "$rem_ms" -le 40 ]; then
          echo "::error::Insufficient remaining budget to remove work directory ${dir}"
          status=1
          continue
        fi
        split_term_and_kill "$rem_ms"
        t_arg="$(format_ms_as_seconds "$split_term_ms")"
        k_arg="$(format_ms_as_seconds "$split_kill_ms")"
        if timeout --kill-after="$k_arg" "$t_arg" rm -rf "$dir"; then
          if [ -d "$dir" ]; then
            echo "::error::Work directory still exists after rm: ${dir}"
            status=1
          fi
        else
          rc=$?
          echo "::error::Failed to remove work directory ${dir} (exit ${rc})"
          status=1
        fi
      fi
    fi
  done < "$tracking_file"
  return "$status"
}

entry_pgid_file=""
entry_watchdog_pid=""
outer_hard_deadline_ms=0

remove_entry_pgid_file() {
  local limit_deadline_ms="$1"
  if [ -z "$entry_pgid_file" ] || [ ! -e "$entry_pgid_file" ]; then
    return 0
  fi
  local rem_ms t_arg k_arg rc
  set_now_ms
  rem_ms=$(( limit_deadline_ms - now_ms_val ))
  if [ "$rem_ms" -le 40 ]; then
    echo "::error::Insufficient remaining budget to remove tracking file ${entry_pgid_file}"
    return 124
  fi
  split_term_and_kill "$rem_ms"
  t_arg="$(format_ms_as_seconds "$split_term_ms")"
  k_arg="$(format_ms_as_seconds "$split_kill_ms")"
  if timeout --kill-after="$k_arg" "$t_arg" rm -f "$entry_pgid_file"; then
    if [ -e "$entry_pgid_file" ]; then
      echo "::error::Tracking file still exists after rm: ${entry_pgid_file}"
      return 1
    fi
    return 0
  else
    rc=$?
    echo "::error::Failed to remove tracking file ${entry_pgid_file} (exit ${rc})"
    return "$rc"
  fi
}

on_entry_signal() {
  local sig_rc="$1"
  local sig_deadline_ms
  trap - TERM INT HUP
  set_now_ms
  sig_deadline_ms=$(( now_ms_val + 800 ))
  if [ "$outer_hard_deadline_ms" -gt 0 ] && [ "$outer_hard_deadline_ms" -lt "$sig_deadline_ms" ]; then
    sig_deadline_ms="$outer_hard_deadline_ms"
  fi
  if [ "$sig_deadline_ms" -lt $(( now_ms_val + 250 )) ]; then
    sig_deadline_ms=$(( now_ms_val + 250 ))
  fi
  cleanup_all_tracked_pgids "$entry_watchdog_pid" 80 "$entry_pgid_file" "$sig_deadline_ms"
  bounded_wait_pid "$entry_watchdog_pid" "$sig_deadline_ms"
  cleanup_recorded_workdirs "$entry_pgid_file" "$sig_deadline_ms" || true
  remove_entry_pgid_file "$sig_deadline_ms" || true
  exit "$sig_rc"
}

# Overall watchdog established before any external command runs.
# Covers startup, all subcommands, EXIT cleanup, post-watchdog PGID teardown,
# and entry-signal cancellation inside the single CJK_FONTS_TOTAL_TIMEOUT budget.
if [ "${_CJK_FONTS_WATCHDOG_ACTIVE:-0}" != "1" ] && [ -f "$0" ]; then
  set_now_ms
  watchdog_start_ms="$now_ms_val"
  watchdog_total_ms=$(( total_timeout * 1000 ))
  outer_hard_deadline_ms=$(( watchdog_start_ms + watchdog_total_ms ))

  teardown_reserve_ms=$(( watchdog_total_ms * 15 / 100 ))
  if [ "$teardown_reserve_ms" -lt 150 ]; then
    teardown_reserve_ms=150
  elif [ "$teardown_reserve_ms" -gt 5000 ]; then
    teardown_reserve_ms=5000
  fi
  if [ "$teardown_reserve_ms" -ge $(( watchdog_total_ms / 2 )) ]; then
    teardown_reserve_ms=$(( watchdog_total_ms / 3 ))
  fi
  outer_window_ms=$(( watchdog_total_ms - teardown_reserve_ms ))

  split_term_and_kill "$outer_window_ms"
  outer_term_arg="$(format_ms_as_seconds "$split_term_ms")"
  outer_kill_arg="$(format_ms_as_seconds "$split_kill_ms")"
  inner_deadline_ms=$(( watchdog_start_ms + split_term_ms - 50 ))
  if [ "$inner_deadline_ms" -le "$watchdog_start_ms" ]; then
    inner_deadline_ms=$(( watchdog_start_ms + split_term_ms ))
  fi

  entry_pgid_file="${TMPDIR:-/tmp}/.cjk-fonts-pgids-$$-${watchdog_start_ms}.tmp"
  : > "$entry_pgid_file"

  trap 'on_entry_signal 143' TERM
  trap 'on_entry_signal 130' INT
  trap 'on_entry_signal 129' HUP

  _CJK_FONTS_WATCHDOG_ACTIVE=1 \
    _CJK_FONTS_DEADLINE_MS="$inner_deadline_ms" \
    _CJK_FONTS_PGID_FILE="$entry_pgid_file" \
    setsid timeout --kill-after="$outer_kill_arg" "$outer_term_arg" bash "$0" "$@" <&0 &
  entry_watchdog_pid=$!

  if wait "$entry_watchdog_pid"; then
    watchdog_rc=0
  else
    watchdog_rc=$?
  fi

  # Post-watchdog teardown: the inner script has already exited, so any
  # surviving tracked process group is an orphan and gets SIGKILL immediately.
  cleanup_all_tracked_pgids "$entry_watchdog_pid" 0 "$entry_pgid_file" "$outer_hard_deadline_ms"
  bounded_wait_pid "$entry_watchdog_pid" "$outer_hard_deadline_ms"

  if ! cleanup_recorded_workdirs "$entry_pgid_file" "$outer_hard_deadline_ms"; then
    if [ "$watchdog_rc" -eq 0 ]; then
      watchdog_rc=1
    fi
  fi
  if ! remove_entry_pgid_file "$outer_hard_deadline_ms"; then
    if [ "$watchdog_rc" -eq 0 ]; then
      watchdog_rc=1
    fi
  fi

  if is_timeout_exit "$watchdog_rc"; then
    echo "::error::CJK font installation exceeded overall time limit (${total_timeout}s) (exit ${watchdog_rc})"
  fi
  exit "$watchdog_rc"
fi

pgid_file="${_CJK_FONTS_PGID_FILE:-}"
if [[ "${_CJK_FONTS_DEADLINE_MS:-}" =~ ^[0-9]+$ ]]; then
  deadline_ms="$_CJK_FONTS_DEADLINE_MS"
else
  set_now_ms
  deadline_ms=$(( now_ms_val + total_timeout * 1000 ))
fi

rem_budget_ms_val=0
update_remaining_budget_ms() {
  local rem
  set_now_ms
  rem=$(( deadline_ms - now_ms_val ))
  if [ "$rem" -le 0 ]; then
    rem_budget_ms_val=0
  else
    rem_budget_ms_val="$rem"
  fi
}

step_limit_arg=""
step_kill_arg=""
step_capped_by_overall=0
compute_step_limits() {
  local cap_s="$1"
  local cap_ms eff_ms
  update_remaining_budget_ms
  if [ "$rem_budget_ms_val" -le 0 ]; then
    step_capped_by_overall=1
    return 124
  fi
  cap_ms=$(( cap_s * 1000 ))
  if [ "$rem_budget_ms_val" -le "$cap_ms" ]; then
    eff_ms="$rem_budget_ms_val"
    step_capped_by_overall=1
  else
    eff_ms="$cap_ms"
    step_capped_by_overall=0
  fi
  split_term_and_kill "$eff_ms"
  step_limit_arg="$(format_ms_as_seconds "$split_term_ms")"
  step_kill_arg="$(format_ms_as_seconds "$split_kill_ms")"
  return 0
}

record_tracking_entry() {
  local entry="$1"
  if [ -n "$pgid_file" ] && [ -n "$entry" ]; then
    printf '%s\n' "$entry" >> "$pgid_file" 2>/dev/null || true
  fi
}

active_child_pgid=""

run_pgid_bounded() {
  local is_root="$1"
  local cap="$2"
  shift 2
  local rc child_pgid grace_ms

  if ! compute_step_limits "$cap"; then
    echo "::error::CJK font installation exceeded overall time limit (${total_timeout}s)"
    return 124
  fi

  if [ "$is_root" -eq 1 ]; then
    setsid sudo timeout --foreground --kill-after="$step_kill_arg" "$step_limit_arg" "$@" <&0 &
  else
    setsid timeout --kill-after="$step_kill_arg" "$step_limit_arg" "$@" <&0 &
  fi
  child_pgid=$!
  active_child_pgid="$child_pgid"
  record_tracking_entry "PGID:${child_pgid}"

  if wait "$child_pgid"; then
    rc=0
  else
    rc=$?
  fi
  active_child_pgid=""

  # Guarantee no live descendant (owned or root-only) survives if the direct
  # child exited before timeout's delayed SIGKILL could fire.
  inspect_target_state "-$child_pgid"
  if [ "$target_state_val" != "gone" ]; then
    local pgid_state="$target_state_val"
    if is_timeout_exit "$rc"; then
      grace_ms=0
    else
      update_remaining_budget_ms
      grace_ms="$split_kill_ms"
      if [ "$grace_ms" -gt 40 ]; then
        grace_ms=40
      fi
      if [ "$rem_budget_ms_val" -lt $(( grace_ms + 80 )) ]; then
        grace_ms=0
      fi
    fi
    terminate_pid_and_pgid "$child_pgid" "$grace_ms" "$deadline_ms" "$pgid_state"
  fi

  if is_timeout_exit "$rc" && [ "$step_capped_by_overall" -eq 1 ]; then
    echo "::error::CJK font installation exceeded overall time limit (${total_timeout}s)"
  fi
  return "$rc"
}

run_bounded() {
  local cap="$1"
  shift
  run_pgid_bounded 0 "$cap" "$@"
}

run_root_bounded() {
  local cap="$1"
  shift
  run_pgid_bounded 1 "$cap" "$@"
}

on_inner_signal() {
  local sig_rc="$1"
  local sig_deadline_ms
  trap - TERM INT HUP EXIT
  set_now_ms
  sig_deadline_ms=$(( now_ms_val + 150 ))
  if [ "$deadline_ms" -lt "$sig_deadline_ms" ]; then
    sig_deadline_ms="$deadline_ms"
  fi
  if [ -n "$active_child_pgid" ]; then
    terminate_pid_and_pgid "$active_child_pgid" 50 "$sig_deadline_ms"
    bounded_wait_pid "$active_child_pgid" "$sig_deadline_ms"
  fi
  exit "$sig_rc"
}

trap 'on_inner_signal 143' TERM
trap 'on_inner_signal 130' INT
trap 'on_inner_signal 129' HUP

work_dir=""
tmp_dir=""
cleanup() {
  local exit_rc=$?
  local rm_rc
  if [ -n "$work_dir" ] && [ -d "$work_dir" ]; then
    update_remaining_budget_ms
    if [ "$rem_budget_ms_val" -le 0 ]; then
      if [ "$exit_rc" -eq 0 ]; then
        echo "::error::CJK font installation exceeded overall time limit (${total_timeout}s) before cleanup"
        exit 1
      fi
      return 0
    fi
    if run_bounded "$io_timeout" rm -rf "$work_dir"; then
      :
    else
      rm_rc=$?
      if is_timeout_exit "$rm_rc"; then
        echo "::error::Cleanup timed out for ${work_dir} (exit ${rm_rc})"
        exit 1
      fi
      echo "::error::Cleanup failed for ${work_dir} (exit ${rm_rc})"
      if [ "$exit_rc" -eq 0 ]; then
        exit 1
      fi
    fi
  fi
}
trap cleanup EXIT

if run_bounded "$io_timeout" mkdir -p "$deb_dir"; then
  :
else
  rc=$?
  echo "::error::Failed to create cache directory ${deb_dir} (exit ${rc})"
  exit 1
fi

if work_dir="$(run_bounded "$io_timeout" mktemp -d)"; then
  record_tracking_entry "WORKDIR:${work_dir}"
else
  rc=$?
  work_dir=""
  echo "::error::Failed to create temporary working directory (exit ${rc})"
  exit 1
fi

write_root_file() {
  local target="$1"
  local content="$2"
  local rc rm_rc content_file
  content_file="$work_dir/write.tmp"
  printf '%s\n' "$content" > "$content_file"
  if run_root_bounded "$io_timeout" tee "$target" < "$content_file" >/dev/null; then
    if run_bounded "$io_timeout" rm -f "$content_file"; then
      return 0
    else
      rm_rc=$?
      echo "::error::Failed to remove temporary file ${content_file} (exit ${rm_rc})"
      return "$rm_rc"
    fi
  else
    rc=$?
    run_bounded "$io_timeout" rm -f "$content_file" || true
    echo "::error::Failed to write ${target} (exit ${rc})"
    return "$rc"
  fi
}

apt_network_configured=0
configure_apt_network() {
  if [ "$apt_network_configured" -eq 1 ]; then
    return 0
  fi
  local conf_body
  conf_body=$'Acquire::http::Timeout "30";\nAcquire::https::Timeout "30";\nAcquire::Retries "3";\nAcquire::ForceIPv4 "true";\nAPT::Update::Error-Mode "any";'
  if ! write_root_file "$apt_conf_file" "$conf_body"; then
    return 1
  fi
  apt_network_configured=1
}

switched_mirror=0
switch_to_fallback_mirror() {
  if [ "$switched_mirror" -eq 1 ]; then
    return 1
  fi
  switched_mirror=1

  local changed=0
  local current_mirrors rewritten

  if [ -f "$apt_mirrors_file" ]; then
    current_mirrors="$(tr -d '\r' < "$apt_mirrors_file" | sed -e '/^[[:space:]]*$/d')"
    if [ "$current_mirrors" != "$fallback_mirror" ]; then
      if ! write_root_file "$apt_mirrors_file" "$fallback_mirror"; then
        return 1
      fi
      if [ "$(tr -d '\r' < "$apt_mirrors_file" | sed -e '/^[[:space:]]*$/d')" != "$fallback_mirror" ]; then
        echo "::error::Mirror switch verification failed for ${apt_mirrors_file}"
        return 1
      fi
      changed=1
    fi
  fi

  if [ -f "$apt_sources_file" ]; then
    if grep -Eq '^[[:space:]]*URIs:[[:space:]]*https?://[^[:space:]]+\.archive\.ubuntu\.com/ubuntu/?([[:space:]]|$)' "$apt_sources_file"; then
      if rewritten="$(sed -E "s#^([[:space:]]*URIs:[[:space:]]*)https?://[^[:space:]]+\.archive\.ubuntu\.com/ubuntu/?([[:space:]]|$)#\1${fallback_mirror}\2#" "$apt_sources_file")" && [ -n "$rewritten" ]; then
        if ! write_root_file "$apt_sources_file" "$rewritten"; then
          return 1
        fi
        if ! grep -Fq "$fallback_mirror" "$apt_sources_file"; then
          echo "::error::Mirror switch verification failed for ${apt_sources_file}"
          return 1
        fi
        changed=1
      fi
    elif [ "$changed" -eq 0 ] && grep -Eq '^[[:space:]]*URIs:[[:space:]]*mirror\+file://' "$apt_sources_file"; then
      if rewritten="$(sed -E "s#^([[:space:]]*URIs:[[:space:]]*)mirror\+file://[^[:space:]]+([[:space:]]|$)#\1${fallback_mirror}\2#" "$apt_sources_file")" && [ -n "$rewritten" ]; then
        if ! write_root_file "$apt_sources_file" "$rewritten"; then
          return 1
        fi
        if ! grep -Fq "$fallback_mirror" "$apt_sources_file"; then
          echo "::error::Mirror switch verification failed for ${apt_sources_file}"
          return 1
        fi
        changed=1
      fi
    fi
  fi

  if [ "$changed" -eq 0 ] && [ -f "$apt_legacy_sources_file" ]; then
    if grep -Eq 'https?://[^[:space:]]+\.archive\.ubuntu\.com/ubuntu/?' "$apt_legacy_sources_file"; then
      if rewritten="$(sed -E "s#https?://[^[:space:]]+\.archive\.ubuntu\.com/ubuntu/?#${fallback_mirror}#g" "$apt_legacy_sources_file")" && [ -n "$rewritten" ]; then
        if ! write_root_file "$apt_legacy_sources_file" "$rewritten"; then
          return 1
        fi
        if ! grep -Fq "$fallback_mirror" "$apt_legacy_sources_file"; then
          echo "::error::Mirror switch verification failed for ${apt_legacy_sources_file}"
          return 1
        fi
        changed=1
      fi
    fi
  fi

  if [ "$changed" -eq 1 ]; then
    echo "::warning::Switched apt mirror to ${fallback_mirror}"
    return 0
  fi

  echo "::warning::No switchable Ubuntu mirror found (already using ${fallback_mirror} or unmanaged apt sources)"
  return 1
}

apt_index_updated=0
apt_update_once() {
  local rc cat_rc grep_rc rm_rc update_log
  if ! configure_apt_network; then
    apt_index_updated=0
    return 1
  fi

  update_log="$work_dir/apt-update.log"
  if run_root_bounded "$update_timeout" apt-get update -o APT::Update::Error-Mode=any >"$update_log" 2>&1; then
    rc=0
  else
    rc=$?
  fi
  if [ -f "$update_log" ]; then
    if run_bounded "$io_timeout" cat "$update_log"; then
      :
    else
      cat_rc=$?
      if is_timeout_exit "$cat_rc"; then
        apt_index_updated=0
        return "$cat_rc"
      fi
    fi
  fi

  if [ "$rc" -ne 0 ]; then
    run_bounded "$io_timeout" rm -f "$update_log" || true
    apt_index_updated=0
    return "$rc"
  fi

  # Defense in depth: treat APT index fetch errors reported alongside exit 0
  # as an index update failure so mirror switching and error reporting trigger.
  if run_bounded "$io_timeout" grep -Eiq '(^|[[:space:]])Err:[0-9]+|^E:[[:space:]]|Failed to fetch|Some index files failed to download|Unable to fetch|does not have a Release file|Release file for .* is not valid' "$update_log"; then
    run_bounded "$io_timeout" rm -f "$update_log" || true
    echo "::warning::apt-get update exited 0 but reported index fetch errors"
    apt_index_updated=0
    return 100
  else
    grep_rc=$?
    if is_timeout_exit "$grep_rc"; then
      apt_index_updated=0
      return "$grep_rc"
    fi
  fi

  if run_bounded "$io_timeout" rm -f "$update_log"; then
    :
  else
    rm_rc=$?
    echo "::error::Failed to remove temporary log ${update_log} (exit ${rm_rc})"
    apt_index_updated=0
    return "$rm_rc"
  fi
  apt_index_updated=1
  return 0
}

ensure_apt_index() {
  local rc fallback_rc overall_capped=0
  if [ "$apt_index_updated" -eq 1 ]; then
    return 0
  fi
  update_remaining_budget_ms
  if [ "$rem_budget_ms_val" -le $(( update_timeout * 1000 )) ]; then
    overall_capped=1
  fi
  if apt_update_once; then
    return 0
  else
    rc=$?
  fi

  update_remaining_budget_ms
  if [ "$rem_budget_ms_val" -le 0 ] || { is_timeout_exit "$rc" && [ "$overall_capped" -eq 1 ]; }; then
    return 124
  fi

  echo "::warning::apt-get update failed on default mirror (exit ${rc}); switching to ${fallback_mirror}"
  if ! switch_to_fallback_mirror; then
    echo "::error::Unable to switch apt mirror after apt-get update failure (exit ${rc})"
    return "$rc"
  fi

  if apt_update_once; then
    return 0
  else
    fallback_rc=$?
    echo "::error::apt-get update failed on fallback mirror ${fallback_mirror} (exit ${fallback_rc})"
    return "$fallback_rc"
  fi
}

deb=""
cache_repaired=0
budget_exceeded=0
locate_valid_deb() {
  local candidate candidate_file rc
  deb=""
  candidate=""
  candidate_file="$work_dir/cached.path"
  if run_bounded "$io_timeout" find "$deb_dir" -maxdepth 1 -type f -name 'fonts-noto-cjk_*.deb' -print -quit >"$candidate_file"; then
    candidate="$(< "$candidate_file")"
  else
    rc=$?
    if is_timeout_exit "$rc"; then
      budget_exceeded=1
      echo "::error::find timed out while checking cache directory (exit ${rc})"
      return "$rc"
    fi
    return 1
  fi

  if [ -n "$candidate" ]; then
    if run_bounded "$io_timeout" dpkg-deb --info "$candidate" >/dev/null 2>&1; then
      deb="$candidate"
      return 0
    else
      rc=$?
      if is_timeout_exit "$rc"; then
        budget_exceeded=1
        echo "::error::dpkg-deb --info timed out for cached archive: $candidate (exit ${rc})"
        return "$rc"
      fi
    fi
    echo "::warning::Discarding invalid cached archive: $candidate"
    if run_bounded "$io_timeout" rm -f "$candidate"; then
      :
    else
      rc=$?
      if is_timeout_exit "$rc"; then
        budget_exceeded=1
        echo "::error::rm timed out while discarding invalid archive: $candidate (exit ${rc})"
        return "$rc"
      fi
    fi
    cache_repaired=1
  fi
  return 1
}

run_download_in_dir() {
  local cap="$1"
  (
    cd "$tmp_dir"
    run_bounded "$cap" apt-get download fonts-noto-cjk
  )
}

failure_reason=""
download_deb() {
  local downloaded downloaded_file first_cap rc target_deb overall_capped
  tmp_dir="$work_dir/download"
  if run_bounded "$io_timeout" mkdir -p "$tmp_dir"; then
    :
  else
    rc=$?
    echo "::error::Failed to create download directory ${tmp_dir} (exit ${rc})"
    if is_timeout_exit "$rc"; then
      failure_reason="timeout"
    else
      failure_reason="mkdir_failed"
    fi
    return 1
  fi

  if ! ensure_apt_index; then
    failure_reason="apt_update_failed"
    return 1
  fi

  if [ "$switched_mirror" -eq 1 ]; then
    first_cap="$fallback_download_timeout"
  else
    first_cap="$download_timeout"
  fi

  # Bound a trickling AWS EC2 Ubuntu mirror (observed at ~60 kB/s for 61 MB);
  # if it stalls or fails, switch to official archive.ubuntu.com and retry once.
  overall_capped=0
  update_remaining_budget_ms
  if [ "$rem_budget_ms_val" -le $(( first_cap * 1000 )) ]; then
    overall_capped=1
  fi
  if run_download_in_dir "$first_cap"; then
    rc=0
  else
    rc=$?
  fi

  if [ "$rc" -ne 0 ]; then
    if is_timeout_exit "$rc" && [ "$overall_capped" -eq 1 ]; then
      failure_reason="timeout"
      return 1
    fi
    run_bounded "$io_timeout" rm -f "$tmp_dir"/fonts-noto-cjk_*.deb || true
    if [ "$switched_mirror" -eq 1 ]; then
      echo "::error::fonts-noto-cjk download failed on fallback mirror ${fallback_mirror} (exit ${rc})"
      if is_timeout_exit "$rc"; then
        failure_reason="timeout"
      else
        failure_reason="fallback_download_failed"
      fi
      return 1
    fi

    update_remaining_budget_ms
    if [ "$rem_budget_ms_val" -le 0 ]; then
      echo "::error::CJK font installation exceeded overall time limit (${total_timeout}s)"
      failure_reason="timeout"
      return 1
    fi

    echo "::warning::Default apt mirror was slow or failed for fonts-noto-cjk (exit ${rc}); switching to ${fallback_mirror}"
    if ! switch_to_fallback_mirror; then
      echo "::error::Unable to switch apt mirror after fonts-noto-cjk download failure (exit ${rc})"
      failure_reason="no_fallback_mirror"
      return 1
    fi

    apt_index_updated=0
    if apt_update_once; then
      rc=0
    else
      rc=$?
    fi
    if [ "$rc" -ne 0 ]; then
      echo "::error::apt-get update failed on fallback mirror ${fallback_mirror} (exit ${rc})"
      failure_reason="fallback_update_failed"
      return 1
    fi

    if run_download_in_dir "$fallback_download_timeout"; then
      rc=0
    else
      rc=$?
    fi
    if [ "$rc" -ne 0 ]; then
      run_bounded "$io_timeout" rm -f "$tmp_dir"/fonts-noto-cjk_*.deb || true
      echo "::error::fonts-noto-cjk download failed on fallback mirror ${fallback_mirror} (exit ${rc})"
      if is_timeout_exit "$rc"; then
        failure_reason="timeout"
      else
        failure_reason="fallback_download_failed"
      fi
      return 1
    fi
  fi

  downloaded=""
  downloaded_file="$work_dir/downloaded.path"
  if run_bounded "$io_timeout" find "$tmp_dir" -maxdepth 1 -type f -name 'fonts-noto-cjk_*.deb' -print -quit >"$downloaded_file"; then
    downloaded="$(< "$downloaded_file")"
  else
    rc=$?
    if is_timeout_exit "$rc"; then
      budget_exceeded=1
      echo "::error::find timed out while locating downloaded archive (exit ${rc})"
      failure_reason="timeout"
      return 1
    fi
  fi

  if [ -n "$downloaded" ]; then
    if run_bounded "$io_timeout" dpkg-deb --info "$downloaded" >/dev/null 2>&1; then
      if run_bounded "$io_timeout" rm -f "$deb_dir"/fonts-noto-cjk_*.deb; then
        :
      else
        rc=$?
        if is_timeout_exit "$rc"; then
          budget_exceeded=1
          echo "::error::rm timed out while clearing cache directory (exit ${rc})"
          failure_reason="timeout"
          return 1
        fi
      fi
      target_deb="$deb_dir/${downloaded##*/}"
      if run_bounded "$io_timeout" mv "$downloaded" "$target_deb"; then
        deb="$target_deb"
        return 0
      else
        rc=$?
        if is_timeout_exit "$rc"; then
          budget_exceeded=1
          echo "::error::mv timed out while caching downloaded archive (exit ${rc})"
          failure_reason="timeout"
          return 1
        fi
        echo "::error::Failed to move downloaded archive into ${deb_dir} (exit ${rc})"
        failure_reason="cache_move_failed"
        return 1
      fi
    else
      rc=$?
      if is_timeout_exit "$rc"; then
        budget_exceeded=1
        echo "::error::dpkg-deb --info timed out for downloaded archive (exit ${rc})"
        failure_reason="timeout"
        return 1
      fi
    fi
  fi

  echo "::warning::Downloaded fonts-noto-cjk archive is missing or invalid"
  failure_reason="invalid_deb"
  return 1
}

apt_install_fallback() {
  local rc overall_capped=0
  if ! ensure_apt_index; then
    return 1
  fi

  update_remaining_budget_ms
  if [ "$rem_budget_ms_val" -le $(( install_timeout * 1000 )) ]; then
    overall_capped=1
  fi
  if run_root_bounded "$install_timeout" apt-get install -f -y --no-install-recommends fonts-noto-cjk; then
    return 0
  else
    rc=$?
  fi

  if [ "$switched_mirror" -eq 1 ]; then
    echo "::error::apt-get install fonts-noto-cjk failed on fallback mirror ${fallback_mirror} (exit ${rc})"
    return 1
  fi

  update_remaining_budget_ms
  if [ "$rem_budget_ms_val" -le 0 ] || { is_timeout_exit "$rc" && [ "$overall_capped" -eq 1 ]; }; then
    return 124
  fi

  echo "::warning::apt-get install fonts-noto-cjk failed on default mirror (exit ${rc}); switching to ${fallback_mirror}"
  if ! switch_to_fallback_mirror; then
    echo "::error::Unable to switch apt mirror after apt-get install failure (exit ${rc})"
    return 1
  fi

  apt_index_updated=0
  if ! apt_update_once; then
    echo "::error::apt-get update failed on fallback mirror ${fallback_mirror} before apt-get install retry"
    return 1
  fi

  if run_root_bounded "$install_timeout" apt-get install -f -y --no-install-recommends fonts-noto-cjk; then
    return 0
  else
    rc=$?
    echo "::error::apt-get install fonts-noto-cjk failed on fallback mirror ${fallback_mirror} (exit ${rc})"
    return 1
  fi
}

write_github_output() {
  local save_needed="$1"
  local key_suffix="$2"
  if [ -n "${GITHUB_OUTPUT:-}" ]; then
    {
      printf 'cache_save_needed=%s\n' "$save_needed"
      printf 'cache_key_suffix=%s\n' "$key_suffix"
    } >> "$GITHUB_OUTPUT"
  fi
}

installed=0
downloaded_fresh=0

if locate_valid_deb; then
  echo "Installing fonts-noto-cjk from cached archive: $deb"
  if run_root_bounded "$dpkg_timeout" dpkg -i "$deb"; then
    installed=1
  else
    dpkg_rc=$?
    if is_timeout_exit "$dpkg_rc"; then
      echo "::error::dpkg -i timed out for cached $deb (exit ${dpkg_rc})"
      exit 1
    fi
    echo "::warning::dpkg -i failed for cached $deb (exit ${dpkg_rc}); discarding and re-downloading"
    run_bounded "$io_timeout" rm -f "$deb" || true
    deb=""
    cache_repaired=1
  fi
elif [ "$budget_exceeded" -eq 1 ]; then
  exit 1
fi

if [ "$installed" -eq 0 ]; then
  if [ -n "$matched_cache_key" ]; then
    cache_repaired=1
  fi
  if download_deb; then
    echo "Installing downloaded fonts-noto-cjk archive: $deb"
    if run_root_bounded "$dpkg_timeout" dpkg -i "$deb"; then
      installed=1
      downloaded_fresh=1
    else
      dpkg_rc=$?
      if is_timeout_exit "$dpkg_rc"; then
        echo "::error::dpkg -i timed out for downloaded $deb (exit ${dpkg_rc})"
        exit 1
      fi
      echo "::warning::dpkg -i failed for downloaded $deb (exit ${dpkg_rc}); falling back to bounded apt-get install"
      run_bounded "$io_timeout" rm -f "$deb" || true
      deb=""
      failure_reason="dpkg_failed"
    fi
  fi
fi

if [ "$installed" -eq 0 ]; then
  case "$failure_reason" in
    dpkg_failed|invalid_deb)
      if apt_install_fallback; then
        installed=1
      else
        failure_reason="apt_install_failed"
      fi
      ;;
  esac
fi

if [ "$installed" -eq 0 ]; then
  echo "::error::Failed to install fonts-noto-cjk (reason: ${failure_reason:-unknown})"
  exit 1
fi

if run_bounded "$font_verify_timeout" fc-cache -f; then
  :
else
  fc_rc=$?
  echo "::error::fc-cache -f failed (exit ${fc_rc})"
  exit 1
fi

fc_list_out="$work_dir/fc-list.txt"
if run_bounded "$font_verify_timeout" fc-list :lang=zh >"$fc_list_out"; then
  zh_fonts="$(< "$fc_list_out")"
else
  fc_rc=$?
  echo "::error::fc-list :lang=zh failed (exit ${fc_rc})"
  exit 1
fi

if [ -z "$zh_fonts" ]; then
  echo '::error::fc-list :lang=zh returned no fonts'
  exit 1
fi
printf '%s\n' "$zh_fonts"

if [ "$downloaded_fresh" -eq 1 ] && [ -n "$deb" ] && [ -f "$deb" ]; then
  sha256_out="$work_dir/deb.sha256"
  if run_bounded "$io_timeout" sha256sum "$deb" >"$sha256_out"; then
    read -r sha_full _ < "$sha256_out"
    deb_sha256="${sha_full:0:16}"
  else
    sha_rc=$?
    echo "::error::sha256sum failed for $deb (exit ${sha_rc})"
    exit 1
  fi
  if [ "$cache_repaired" -eq 1 ]; then
    write_github_output "true" "${deb_sha256}-r${GITHUB_RUN_ID:-0}-${GITHUB_RUN_ATTEMPT:-0}"
  else
    write_github_output "true" "${deb_sha256}"
  fi
else
  write_github_output "false" ""
fi
