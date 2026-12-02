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

total_timeout="${CJK_FONTS_TOTAL_TIMEOUT:-300}"
update_timeout="${CJK_FONTS_UPDATE_TIMEOUT:-45}"
download_timeout="${CJK_FONTS_DOWNLOAD_TIMEOUT:-90}"
fallback_download_timeout="${CJK_FONTS_FALLBACK_DOWNLOAD_TIMEOUT:-120}"
install_timeout="${CJK_FONTS_INSTALL_TIMEOUT:-90}"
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
require_positive_int "CJK_FONTS_KILL_AFTER" "$kill_after"

mkdir -p "$deb_dir"

start_epoch="$(date +%s)"
deadline=$(( start_epoch + total_timeout ))

tmp_dir=""
cleanup() {
  if [ -n "$tmp_dir" ] && [ -d "$tmp_dir" ]; then
    rm -rf "$tmp_dir"
  fi
}
trap cleanup EXIT

remaining_budget() {
  local now rem
  now="$(date +%s)"
  rem=$(( deadline - now ))
  if [ "$rem" -le 0 ]; then
    printf '0\n'
  else
    printf '%s\n' "$rem"
  fi
}

run_bounded() {
  local cap="$1"
  shift
  local rem limit
  rem="$(remaining_budget)"
  if [ "$rem" -le 0 ]; then
    echo "::error::CJK font installation exceeded overall time limit (${total_timeout}s)"
    return 124
  fi
  if [ "$rem" -lt "$cap" ]; then
    limit="$rem"
  else
    limit="$cap"
  fi
  timeout --kill-after="$kill_after" "$limit" "$@"
}

run_root_bounded() {
  local cap="$1"
  shift
  local rem limit
  rem="$(remaining_budget)"
  if [ "$rem" -le 0 ]; then
    echo "::error::CJK font installation exceeded overall time limit (${total_timeout}s)"
    return 124
  fi
  if [ "$rem" -lt "$cap" ]; then
    limit="$rem"
  else
    limit="$cap"
  fi
  sudo timeout --kill-after="$kill_after" "$limit" "$@"
}

is_timeout_exit() {
  local rc="$1"
  [ "$rc" -eq 124 ] || [ "$rc" -eq 137 ]
}

apt_network_configured=0
configure_apt_network() {
  if [ "$apt_network_configured" -eq 1 ]; then
    return 0
  fi
  printf 'Acquire::http::Timeout "30";\nAcquire::https::Timeout "30";\nAcquire::Retries "3";\nAcquire::ForceIPv4 "true";\n' \
    | sudo tee "$apt_conf_file" >/dev/null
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
      printf '%s\n' "$fallback_mirror" | sudo tee "$apt_mirrors_file" >/dev/null
      changed=1
    fi
  fi

  if [ -f "$apt_sources_file" ]; then
    if grep -Eq '^[[:space:]]*URIs:[[:space:]]*https?://[^[:space:]]+\.archive\.ubuntu\.com/ubuntu/?([[:space:]]|$)' "$apt_sources_file"; then
      if rewritten="$(sed -E "s#^([[:space:]]*URIs:[[:space:]]*)https?://[^[:space:]]+\.archive\.ubuntu\.com/ubuntu/?([[:space:]]|$)#\1${fallback_mirror}\2#" "$apt_sources_file")" && [ -n "$rewritten" ]; then
        printf '%s\n' "$rewritten" | sudo tee "$apt_sources_file" >/dev/null
        changed=1
      fi
    elif [ "$changed" -eq 0 ] && grep -Eq '^[[:space:]]*URIs:[[:space:]]*mirror\+file://' "$apt_sources_file"; then
      if rewritten="$(sed -E "s#^([[:space:]]*URIs:[[:space:]]*)mirror\+file://[^[:space:]]+([[:space:]]|$)#\1${fallback_mirror}\2#" "$apt_sources_file")" && [ -n "$rewritten" ]; then
        printf '%s\n' "$rewritten" | sudo tee "$apt_sources_file" >/dev/null
        changed=1
      fi
    fi
  fi

  if [ "$changed" -eq 0 ] && [ -f "$apt_legacy_sources_file" ]; then
    if grep -Eq 'https?://[^[:space:]]+\.archive\.ubuntu\.com/ubuntu/?' "$apt_legacy_sources_file"; then
      if rewritten="$(sed -E "s#https?://[^[:space:]]+\.archive\.ubuntu\.com/ubuntu/?#${fallback_mirror}#g" "$apt_legacy_sources_file")" && [ -n "$rewritten" ]; then
        printf '%s\n' "$rewritten" | sudo tee "$apt_legacy_sources_file" >/dev/null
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
  local rc
  configure_apt_network
  if run_root_bounded "$update_timeout" apt-get update; then
    apt_index_updated=1
    return 0
  else
    rc=$?
    apt_index_updated=0
    return "$rc"
  fi
}

ensure_apt_index() {
  local rc fallback_rc
  if [ "$apt_index_updated" -eq 1 ]; then
    return 0
  fi
  if apt_update_once; then
    return 0
  else
    rc=$?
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
locate_valid_deb() {
  local candidate
  deb=""
  candidate="$(find "$deb_dir" -maxdepth 1 -type f -name 'fonts-noto-cjk_*.deb' -print -quit)"
  if [ -n "$candidate" ]; then
    if dpkg-deb --info "$candidate" >/dev/null 2>&1; then
      deb="$candidate"
      return 0
    fi
    echo "::warning::Discarding invalid cached archive: $candidate"
    rm -f "$candidate"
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
  local downloaded first_cap rc
  tmp_dir="$(mktemp -d)"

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
  if run_download_in_dir "$first_cap"; then
    rc=0
  else
    rc=$?
  fi

  if [ "$rc" -ne 0 ]; then
    rm -f "$tmp_dir"/fonts-noto-cjk_*.deb
    if [ "$switched_mirror" -eq 1 ]; then
      echo "::error::fonts-noto-cjk download failed on fallback mirror ${fallback_mirror} (exit ${rc})"
      if is_timeout_exit "$rc"; then
        failure_reason="timeout"
      else
        failure_reason="fallback_download_failed"
      fi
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
      rm -f "$tmp_dir"/fonts-noto-cjk_*.deb
      echo "::error::fonts-noto-cjk download failed on fallback mirror ${fallback_mirror} (exit ${rc})"
      if is_timeout_exit "$rc"; then
        failure_reason="timeout"
      else
        failure_reason="fallback_download_failed"
      fi
      return 1
    fi
  fi

  downloaded="$(find "$tmp_dir" -maxdepth 1 -type f -name 'fonts-noto-cjk_*.deb' -print -quit)"
  if [ -n "$downloaded" ] && dpkg-deb --info "$downloaded" >/dev/null 2>&1; then
    rm -f "$deb_dir"/fonts-noto-cjk_*.deb
    mv "$downloaded" "$deb_dir/"
    locate_valid_deb
    return 0
  fi

  echo "::warning::Downloaded fonts-noto-cjk archive is missing or invalid"
  failure_reason="invalid_deb"
  return 1
}

apt_install_fallback() {
  local rc
  if ! ensure_apt_index; then
    return 1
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
  if sudo dpkg -i "$deb"; then
    installed=1
  else
    echo "::warning::dpkg -i failed for cached $deb; discarding and re-downloading"
    rm -f "$deb"
    deb=""
    cache_repaired=1
  fi
fi

if [ "$installed" -eq 0 ]; then
  if [ -n "$matched_cache_key" ]; then
    cache_repaired=1
  fi
  if download_deb; then
    echo "Installing downloaded fonts-noto-cjk archive: $deb"
    if sudo dpkg -i "$deb"; then
      installed=1
      downloaded_fresh=1
    else
      echo "::warning::dpkg -i failed for downloaded $deb; falling back to bounded apt-get install"
      rm -f "$deb"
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

fc-cache -f
zh_fonts="$(fc-list :lang=zh)"
if [ -z "$zh_fonts" ]; then
  echo '::error::fc-list :lang=zh returned no fonts'
  exit 1
fi
printf '%s\n' "$zh_fonts"

if [ "$downloaded_fresh" -eq 1 ] && [ -n "$deb" ] && [ -f "$deb" ]; then
  deb_sha256="$(sha256sum "$deb" | awk '{print substr($1, 1, 16)}')"
  if [ "$cache_repaired" -eq 1 ]; then
    write_github_output "true" "${deb_sha256}-r${GITHUB_RUN_ID:-0}-${GITHUB_RUN_ATTEMPT:-0}"
  else
    write_github_output "true" "${deb_sha256}"
  fi
else
  write_github_output "false" ""
fi
