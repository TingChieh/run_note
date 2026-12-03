"""Offline tests for .github/scripts/install_cjk_fonts.sh and its CI cache wiring.

backend/.venv/bin/python -m unittest discover -s infra/native/tests -v
"""

import os
import shutil
import signal
import stat
import subprocess
import tempfile
import textwrap
import time
import unittest
from pathlib import Path

import yaml

REPO = Path(__file__).resolve().parents[3]
SCRIPT = REPO / ".github" / "scripts" / "install_cjk_fonts.sh"
CI_YML = REPO / ".github" / "workflows" / "ci.yml"
DEFAULT_MIRROR = "http://us-west-2.ec2.archive.ubuntu.com/ubuntu/"
FALLBACK_MIRROR = "http://archive.ubuntu.com/ubuntu/"


def write_executable(path: Path, body: str) -> None:
    path.write_text(textwrap.dedent(body).lstrip(), encoding="utf-8")
    path.chmod(path.stat().st_mode | stat.S_IXUSR | stat.S_IXGRP | stat.S_IXOTH)


def parse_github_output(path: Path) -> dict[str, str]:
    if not path.exists():
        return {}
    result = {}
    for line in path.read_text(encoding="utf-8").splitlines():
        if "=" in line:
            key, value = line.split("=", 1)
            result[key] = value
    return result


class InstallCjkFontsTest(unittest.TestCase):
    def setUp(self) -> None:
        self._tmp = tempfile.TemporaryDirectory()
        self.root = Path(self._tmp.name)
        self.bin_dir = self.root / "bin"
        self.cache_dir = self.root / "cache"
        self.etc_dir = self.root / "etc"
        self.bin_dir.mkdir()
        self.cache_dir.mkdir()
        self.etc_dir.mkdir()

        self.apt_conf = self.etc_dir / "99ci-network"
        self.apt_mirrors = self.etc_dir / "apt-mirrors.txt"
        self.apt_sources = self.etc_dir / "ubuntu.sources"
        self.apt_legacy_sources = self.etc_dir / "sources.list"
        self.call_log = self.root / "calls.log"
        self.github_output = self.root / "github_output.txt"

        self.apt_mirrors.write_text(f"{DEFAULT_MIRROR}\n", encoding="utf-8")
        self._install_fake_tools()

    def tearDown(self) -> None:
        self._tmp.cleanup()

    def _install_fake_tools(self) -> None:
        real_tee = shutil.which("tee") or "/usr/bin/tee"
        real_mv = shutil.which("mv") or "/usr/bin/mv"
        real_mkdir = shutil.which("mkdir") or "/usr/bin/mkdir"
        real_mktemp = shutil.which("mktemp") or "/usr/bin/mktemp"
        real_rm = shutil.which("rm") or "/usr/bin/rm"
        real_date = shutil.which("date") or "/usr/bin/date"
        real_cat = shutil.which("cat") or "/usr/bin/cat"
        real_setsid = shutil.which("setsid") or "/usr/bin/setsid"
        real_kill = shutil.which("kill") or "/usr/bin/kill"
        real_awk = shutil.which("awk") or "/usr/bin/awk"
        self.real_kill = real_kill

        write_executable(
            self.bin_dir / "sudo",
            """
            #!/usr/bin/env bash
            set -euo pipefail
            if [ "${1:-}" = "-n" ]; then
              shift
              printf 'sudo -n %s\n' "$*" >> "$FAKE_CALL_LOG"
              sudo_sleep="${FAKE_SUDO_KILL_SLEEP:-0}"
              case " $* " in
                *" -s TERM "*)
                  if [ "${FAKE_SUDO_TERM_SLEEP:-0}" != "0" ]; then
                    sudo_sleep="$FAKE_SUDO_TERM_SLEEP"
                  fi
                  ;;
              esac
              if [ "$sudo_sleep" != "0" ]; then
                sleep "$sudo_sleep"
              fi
            fi
            if [ "${FAKE_SUDO_WRAP:-0}" = "1" ]; then
              "$@" &
              child=$!
              trap 'kill -TERM "$child" 2>/dev/null || true; exit 143' TERM
              rc=0
              wait "$child" || rc=$?
              exit "$rc"
            fi
            exec "$@"
            """,
        )
        write_executable(
            self.bin_dir / "fake-mixed-kill",
            f"""
            #!/usr/bin/env bash
            set -euo pipefail
            orig_args="$*"
            target="${{@: -1}}"
            sig="0"
            if [ "${{1:-}}" = "-s" ]; then
              sig="${{2:-0}}"
            fi

            pid_live() {{
              local p="$1"
              if [ -z "$p" ] || [ ! -r "/proc/${{p}}/stat" ]; then
                return 1
              fi
              local line rest st
              read -r line < "/proc/${{p}}/stat" 2>/dev/null || return 1
              rest="${{line##*) }}"
              read -r st _ <<< "$rest"
              [ "$st" != "Z" ] && [ "$st" != "X" ] && [ "$st" != "x" ]
            }}

            pid_pgid() {{
              local p="$1"
              if [ -z "$p" ] || [ ! -r "/proc/${{p}}/stat" ]; then
                return 1
              fi
              local line rest _st _pp pg
              read -r line < "/proc/${{p}}/stat" 2>/dev/null || return 1
              rest="${{line##*) }}"
              read -r _st _pp pg _ <<< "$rest"
              printf '%s\\n' "$pg"
            }}

            handle_mixed_pgid() {{
              local pg="$1"
              local rp="$2"
              mapfile -t non_root_pids < <(
                LC_ALL=C {real_awk} -v g="$pg" -v r="$rp" -v inc_z="${{FAKE_MIXED_INCLUDE_ZOMBIES:-0}}" '
                  {{
                    i = index($0, ") ")
                    if (i > 0) {{
                      split(substr($0, 1, i - 1), h, " ")
                      p = h[1]
                      split(substr($0, i + 2), a, " ")
                      if (a[3] == g && p != r && (inc_z == "1" || (a[1] != "Z" && a[1] != "X" && a[1] != "x"))) {{
                        print p
                      }}
                    }}
                  }}
                ' /proc/[0-9]*/stat 2>/dev/null || true
              )
              if [ "$sig" = "0" ]; then
                if [ "${{#non_root_pids[@]}}" -gt 0 ]; then
                  exit 0
                fi
                if pid_live "$rp"; then
                  echo "kill: (${{target}}) - Operation not permitted" >&2
                  exit 1
                fi
                echo "kill: (${{target}}) - No such process" >&2
                exit 1
              fi
              printf 'unpriv-kill %s\\n' "$orig_args" >> "$FAKE_CALL_LOG"
              # Unprivileged group signal hits normal-user members only and leaves
              # the simulated root member alive in the same process group.
              if [ "${{#non_root_pids[@]}}" -gt 0 ]; then
                for p in "${{non_root_pids[@]}}"; do
                  {real_kill} -s "$sig" "$p" 2>/dev/null || true
                done
                exit 0
              fi
              if pid_live "$rp"; then
                echo "kill: (${{target}}) - Operation not permitted" >&2
                exit 1
              fi
              echo "kill: (${{target}}) - No such process" >&2
              exit 1
            }}

            if [ -n "${{FAKE_MIXED_GROUPS_FILE:-}}" ] && [ -f "$FAKE_MIXED_GROUPS_FILE" ]; then
              while read -r g_pgid g_root _rest; do
                if [ -z "${{g_pgid:-}}" ] || [ -z "${{g_root:-}}" ]; then
                  continue
                fi
                if [ "$target" = "-${{g_pgid}}" ]; then
                  handle_mixed_pgid "$g_pgid" "$g_root"
                fi
                if [ "$target" = "$g_root" ]; then
                  if pid_live "$g_root"; then
                    echo "kill: (${{target}}) - Operation not permitted" >&2
                    exit 1
                  fi
                  echo "kill: (${{target}}) - No such process" >&2
                  exit 1
                fi
              done < "$FAKE_MIXED_GROUPS_FILE"
            fi

            user_pid=""
            root_pid=""
            if [ -n "${{FAKE_MIXED_USER_PID_FILE:-}}" ] && [ -f "$FAKE_MIXED_USER_PID_FILE" ]; then
              user_pid="$(cat "$FAKE_MIXED_USER_PID_FILE" 2>/dev/null || true)"
            fi
            if [ -n "${{FAKE_MIXED_ROOT_PID_FILE:-}}" ] && [ -f "$FAKE_MIXED_ROOT_PID_FILE" ]; then
              root_pid="$(cat "$FAKE_MIXED_ROOT_PID_FILE" 2>/dev/null || true)"
            fi

            mixed_pgid=""
            if [ -n "$root_pid" ]; then
              mixed_pgid="$(pid_pgid "$root_pid" || true)"
            fi
            if [ -z "$mixed_pgid" ] && [ -n "$user_pid" ]; then
              mixed_pgid="$(pid_pgid "$user_pid" || true)"
            fi

            if [ -n "$mixed_pgid" ] && [ "$target" = "-${{mixed_pgid}}" ]; then
              handle_mixed_pgid "$mixed_pgid" "$root_pid"
            fi

            if [ -n "$root_pid" ] && [ "$target" = "$root_pid" ]; then
              if pid_live "$root_pid"; then
                echo "kill: (${{target}}) - Operation not permitted" >&2
                exit 1
              fi
              echo "kill: (${{target}}) - No such process" >&2
              exit 1
            fi

            exec {real_kill} "$@"
            """,
        )
        write_executable(
            self.bin_dir / "setsid",
            f"""
            #!/usr/bin/env bash
            set -euo pipefail
            if [ "${{FAKE_SETSID_TERM_THEN_SETSID:-0}}" = "1" ] && [ "${{_CJK_FONTS_WATCHDOG_ACTIVE:-0}}" = "1" ]; then
              sleeper=""
              on_fake_setsid_term() {{
                if [ -n "$sleeper" ]; then
                  {real_kill} -KILL "$sleeper" 2>/dev/null || true
                fi
                exec {real_setsid} bash -c '
                  trap "" TERM
                  (trap "" TERM; exec sleep 30) >/dev/null 2>&1 &
                  printf "%s\\n" "$!" > "$FAKE_SETSID_DESC_PID_FILE"
                  exit 0
                '
              }}
              trap on_fake_setsid_term TERM
              if [ -n "${{FAKE_SETSID_PID_FILE:-}}" ]; then
                printf '%s\\n' "$$" > "$FAKE_SETSID_PID_FILE"
              fi
              if [ -n "${{FAKE_SETSID_READY_FILE:-}}" ]; then
                : > "$FAKE_SETSID_READY_FILE"
              fi
              sleep 30 &
              sleeper=$!
              wait "$sleeper" || true
              exit 0
            fi
            if [ "${{FAKE_SETSID_HOLD:-0}}" = "1" ] && [ "${{_CJK_FONTS_WATCHDOG_ACTIVE:-0}}" = "1" ]; then
              if [ "${{FAKE_SETSID_IGNORE_TERM:-0}}" = "1" ]; then
                trap '' TERM
              fi
              if [ -n "${{FAKE_SETSID_PID_FILE:-}}" ]; then
                printf '%s\\n' "$$" > "$FAKE_SETSID_PID_FILE"
              fi
              if [ -n "${{FAKE_SETSID_READY_FILE:-}}" ]; then
                : > "$FAKE_SETSID_READY_FILE"
              fi
              exec sleep 30
            fi
            exec {real_setsid} "$@"
            """,
        )
        write_executable(
            self.bin_dir / "awk",
            f"""
            #!/usr/bin/env bash
            set -euo pipefail
            if [ "${{FAKE_AWK_BLOCK_PROC_SCAN:-0}}" = "1" ]; then
              for arg in "$@"; do
                case "$arg" in
                  /proc/*/stat)
                    if [ -n "${{FAKE_AWK_MARKER_FILE:-}}" ]; then
                      : > "$FAKE_AWK_MARKER_FILE"
                    fi
                    if [ "${{FAKE_AWK_IGNORE_TERM:-0}}" = "1" ]; then
                      trap '' TERM
                    fi
                    sleep "${{FAKE_AWK_SLEEP:-3}}"
                    ;;
                esac
              done
            fi
            exec {real_awk} "$@"
            """,
        )
        write_executable(
            self.bin_dir / "fake-eperm-kill",
            f"""
            #!/usr/bin/env bash
            set -euo pipefail
            # Simulate an unprivileged kill receiving EPERM for any negative PGID
            # that owns the process recorded in FAKE_EPERM_DESC_PID_FILE.
            target="${{@: -1}}"
            if [ -n "${{FAKE_EPERM_DESC_PID_FILE:-}}" ] && [ -f "$FAKE_EPERM_DESC_PID_FILE" ]; then
              desc_pid="$(cat "$FAKE_EPERM_DESC_PID_FILE" 2>/dev/null || true)"
              if [ -n "$desc_pid" ] && [ -r "/proc/${{desc_pid}}/stat" ]; then
                read -r line < "/proc/${{desc_pid}}/stat" 2>/dev/null || true
                rest="${{line##*) }}"
                read -r _st _pp desc_pgid _ <<< "$rest"
                if [ "$target" = "-${{desc_pgid}}" ] || [ "$target" = "$desc_pid" ]; then
                  echo "kill: (${{target}}) - Operation not permitted" >&2
                  exit 1
                fi
              fi
            fi
            exec {real_kill} "$@"
            """,
        )
        write_executable(
            self.bin_dir / "date",
            f"""
            #!/usr/bin/env bash
            set -euo pipefail
            if [ "${{FAKE_DATE_IGNORE_TERM:-0}}" = "1" ]; then
              trap '' TERM
            fi
            if [ "${{FAKE_DATE_SLEEP:-0}}" != "0" ]; then
              sleep "$FAKE_DATE_SLEEP"
            fi
            exec {real_date} "$@"
            """,
        )
        write_executable(
            self.bin_dir / "cat",
            f"""
            #!/usr/bin/env bash
            set -euo pipefail
            if [ "${{FAKE_CAT_SLEEP:-0}}" != "0" ]; then
              if [ -n "${{FAKE_CAT_DESC_PID_FILE:-}}" ]; then
                (trap '' TERM; exec sleep 30) >/dev/null 2>&1 &
                printf '%s\n' "$!" > "$FAKE_CAT_DESC_PID_FILE"
              fi
              sleep "$FAKE_CAT_SLEEP" &
              wait "$!"
            fi
            exec {real_cat} "$@"
            """,
        )
        write_executable(
            self.bin_dir / "tee",
            f"""
            #!/usr/bin/env bash
            set -euo pipefail
            if [ -n "${{FAKE_TEE_EACCES_TARGET:-}}" ]; then
              for arg in "$@"; do
                if [ "$arg" = "$FAKE_TEE_EACCES_TARGET" ]; then
                  echo "tee: ${{arg}}: Permission denied" >&2
                  exit 1
                fi
              done
            fi
            exec {real_tee} "$@"
            """,
        )
        write_executable(
            self.bin_dir / "mv",
            f"""
            #!/usr/bin/env bash
            set -euo pipefail
            if [ "${{FAKE_MV_IGNORE_TERM:-0}}" = "1" ]; then
              trap '' TERM
            fi
            if [ "${{FAKE_MV_SLEEP:-0}}" != "0" ]; then
              sleep "$FAKE_MV_SLEEP"
            fi
            exec {real_mv} "$@"
            """,
        )
        write_executable(
            self.bin_dir / "mkdir",
            f"""
            #!/usr/bin/env bash
            set -euo pipefail
            if [ "${{FAKE_MKDIR_IGNORE_TERM:-0}}" = "1" ]; then
              trap '' TERM
            fi
            if [ "${{FAKE_MKDIR_SLEEP:-0}}" != "0" ]; then
              sleep "$FAKE_MKDIR_SLEEP"
            fi
            exec {real_mkdir} "$@"
            """,
        )
        write_executable(
            self.bin_dir / "mktemp",
            f"""
            #!/usr/bin/env bash
            set -euo pipefail
            if [ "${{FAKE_MKTEMP_CREATE_THEN_HANG:-0}}" = "1" ]; then
              created="$({real_mktemp} "$@")"
              if [ -n "${{FAKE_MKTEMP_CREATED_FILE:-}}" ]; then
                printf '%s\\n' "$created" > "$FAKE_MKTEMP_CREATED_FILE"
              fi
              if [ "${{FAKE_MKTEMP_IGNORE_TERM:-0}}" = "1" ]; then
                trap '' TERM
              fi
              sleep "${{FAKE_MKTEMP_SLEEP:-3}}"
              printf '%s\\n' "$created"
              exit 0
            fi
            if [ "${{FAKE_MKTEMP_IGNORE_TERM:-0}}" = "1" ]; then
              trap '' TERM
            fi
            if [ "${{FAKE_MKTEMP_SLEEP:-0}}" != "0" ]; then
              sleep "$FAKE_MKTEMP_SLEEP"
            fi
            exec {real_mktemp} "$@"
            """,
        )
        write_executable(
            self.bin_dir / "rm",
            f"""
            #!/usr/bin/env bash
            set -euo pipefail
            if [ "${{FAKE_RM_FAIL_TRACKING:-0}}" = "1" ]; then
              for arg in "$@"; do
                case "$arg" in
                  *.cjk-fonts-pgids-*)
                    echo "rm: cannot remove '${{arg}}': Permission denied" >&2
                    exit 1
                    ;;
                esac
              done
            fi
            if [ "${{FAKE_RM_FAIL_CLEANUP:-0}}" = "1" ]; then
              for arg in "$@"; do
                if [ "$arg" = "-rf" ]; then
                  echo "rm: cannot remove: Permission denied" >&2
                  exit 1
                fi
              done
            fi
            if [ "${{FAKE_RM_BLOCK_CLEANUP:-0}}" = "1" ]; then
              for arg in "$@"; do
                if [ "$arg" = "-rf" ]; then
                  if [ "${{FAKE_RM_IGNORE_TERM:-0}}" = "1" ]; then
                    trap '' TERM
                  fi
                  sleep "${{FAKE_RM_SLEEP:-3}}"
                fi
              done
            fi
            exec {real_rm} "$@"
            """,
        )
        write_executable(
            self.bin_dir / "dpkg-deb",
            """
            #!/usr/bin/env bash
            set -euo pipefail
            if [ "${1:-}" = "--info" ] && [ -f "${2:-}" ] && grep -q '^VALID-DEB$' "$2"; then
              exit 0
            fi
            exit 2
            """,
        )
        write_executable(
            self.bin_dir / "dpkg",
            """
            #!/usr/bin/env bash
            set -euo pipefail
            printf 'dpkg %s\n' "$*" >> "$FAKE_CALL_LOG"
            if [ "${FAKE_DPKG_IGNORE_TERM:-0}" = "1" ]; then
              trap '' TERM
            fi
            if [ -n "${FAKE_DPKG_DESC_PID_FILE:-}" ]; then
              (trap '' TERM; exec sleep 30) >/dev/null 2>&1 &
              printf '%s\n' "$!" > "$FAKE_DPKG_DESC_PID_FILE"
            fi
            if [ -n "${FAKE_MIXED_USER_PID_FILE:-}" ]; then
              (trap '' TERM; exec sleep 30) >/dev/null 2>&1 &
              printf '%s\n' "$!" > "$FAKE_MIXED_USER_PID_FILE"
            fi
            if [ -n "${FAKE_MIXED_ROOT_PID_FILE:-}" ]; then
              (trap '' TERM; exec sleep 30) >/dev/null 2>&1 &
              printf '%s\n' "$!" > "$FAKE_MIXED_ROOT_PID_FILE"
            fi
            if [ -n "${FAKE_DPKG_MULTI_MIXED_GROUPS_FILE:-}" ]; then
              python3 -c '
import os, signal, time
groups_file = os.environ["FAKE_DPKG_MULTI_MIXED_GROUPS_FILE"]
pids_file = os.environ["FAKE_DPKG_MULTI_MIXED_PIDS_FILE"]
pgid_track = os.environ.get("_CJK_FONTS_PGID_FILE", "")
extra_count = int(os.environ.get("FAKE_DPKG_EXTRA_MIXED_GROUPS", "2"))

def spawn_sleeper_in_current_pgid() -> int:
    pid = os.fork()
    if pid == 0:
        devnull = os.open(os.devnull, os.O_RDWR)
        for fd in (0, 1, 2):
            os.dup2(devnull, fd)
        if devnull > 2:
            os.close(devnull)
        signal.signal(signal.SIGTERM, signal.SIG_IGN)
        time.sleep(30)
        os._exit(0)
    return pid

records = []
g1_pgid = os.getpgrp()
g1_user = spawn_sleeper_in_current_pgid()
g1_root = spawn_sleeper_in_current_pgid()
records.append((g1_pgid, g1_user, g1_root))

for _ in range(extra_count):
    r_fd, w_fd = os.pipe()
    leader = os.fork()
    if leader == 0:
        os.close(r_fd)
        devnull = os.open(os.devnull, os.O_RDWR)
        for fd in (0, 1, 2):
            os.dup2(devnull, fd)
        if devnull > 2:
            os.close(devnull)
        os.setsid()
        signal.signal(signal.SIGTERM, signal.SIG_IGN)
        pg = os.getpgrp()
        u_pid = spawn_sleeper_in_current_pgid()
        r_pid = spawn_sleeper_in_current_pgid()
        os.write(w_fd, f"{pg} {u_pid} {r_pid}\\n".encode("ascii"))
        os.close(w_fd)
        os._exit(0)
    os.close(w_fd)
    line = os.read(r_fd, 128).decode("ascii").strip()
    os.close(r_fd)
    os.waitpid(leader, 0)
    pg_s, u_s, r_s = line.split()
    pg, u_pid, r_pid = int(pg_s), int(u_s), int(r_s)
    records.append((pg, u_pid, r_pid))
    if pgid_track:
        with open(pgid_track, "a", encoding="utf-8") as fh:
            fh.write(f"PGID:{pg}\\n")

with open(groups_file, "w", encoding="utf-8") as fh:
    for pg, _u, r_pid in records:
        fh.write(f"{pg} {r_pid}\\n")
with open(pids_file, "w", encoding="utf-8") as fh:
    for pg, u_pid, r_pid in records:
        fh.write(f"{pg} {u_pid} {r_pid}\\n")
' >/dev/null 2>&1
            fi
            if [ "${FAKE_DPKG_SPAWN_ZOMBIE:-0}" = "1" ]; then
              # Spawn a parent in a separate wait loop that leaves a dead child unreaped (zombie)
              # inside the same process group while the parent honors SIGTERM.
              python3 -c '
import os, signal, time
child = os.fork()
if child == 0:
    os._exit(0)
time.sleep(30)
' >/dev/null 2>&1 &
            fi
            if [ -n "${FAKE_DPKG_ZOMBIE_HOLDER_PID_FILE:-}" ]; then
              # Create a real Linux zombie in this PGID whose parent lives in a
              # different PGID (same session), so after dpkg exits the PGID holds
              # a signal-able user zombie alongside the simulated root descendant.
              python3 -c '
import os, time
target_pgid = os.getpgrp()
r_fd, w_fd = os.pipe()
holder = os.fork()
if holder == 0:
    os.close(r_fd)
    devnull = os.open(os.devnull, os.O_RDWR)
    for fd in (0, 1, 2):
        os.dup2(devnull, fd)
    if devnull > 2:
        os.close(devnull)
    os.setpgid(0, 0)
    zombie = os.fork()
    if zombie == 0:
        os.close(w_fd)
        os.setpgid(0, target_pgid)
        os._exit(0)
    deadline = time.monotonic() + 2.0
    while time.monotonic() < deadline:
        try:
            with open(f"/proc/{zombie}/stat", "r", encoding="utf-8") as fh:
                rest = fh.read().rsplit(") ", 1)[1].split()
            if rest[0] == "Z" and int(rest[2]) == target_pgid:
                break
        except OSError:
            pass
        time.sleep(0.01)
    os.write(w_fd, f"{os.getpid()}:{zombie}\\n".encode("ascii"))
    os.close(w_fd)
    time.sleep(30)
    os._exit(0)
os.close(w_fd)
data = os.read(r_fd, 64).decode("ascii").strip()
os.close(r_fd)
holder_pid, zombie_pid = data.split(":", 1)
with open(os.environ["FAKE_DPKG_ZOMBIE_HOLDER_PID_FILE"], "w", encoding="utf-8") as fh:
    fh.write(f"{holder_pid}\\n")
if os.environ.get("FAKE_DPKG_ZOMBIE_PID_FILE"):
    with open(os.environ["FAKE_DPKG_ZOMBIE_PID_FILE"], "w", encoding="utf-8") as fh:
        fh.write(f"{zombie_pid}\\n")
' >/dev/null 2>&1
            fi
            if [ -n "${FAKE_DPKG_SELF_PID_FILE:-}" ]; then
              printf '%s\n' "$$" > "$FAKE_DPKG_SELF_PID_FILE"
            fi
            if [ -n "${FAKE_DPKG_READY_FILE:-}" ]; then
              : > "$FAKE_DPKG_READY_FILE"
            fi
            if [ "${FAKE_DPKG_SLEEP:-0}" != "0" ]; then
              if [ "${FAKE_DPKG_EXIT_FIRST_ON_TERM:-0}" = "1" ]; then
                trap 'exit 143' TERM
                sleep "$FAKE_DPKG_SLEEP" >/dev/null 2>&1 &
                wait "$!"
              else
                sleep "$FAKE_DPKG_SLEEP"
              fi
            fi
            if [ "${FAKE_DPKG_FAIL:-0}" = "1" ]; then
              exit 1
            fi
            exit 0
            """,
        )
        write_executable(
            self.bin_dir / "fc-cache",
            """
            #!/usr/bin/env bash
            printf 'fc-cache %s\n' "$*" >> "$FAKE_CALL_LOG"
            if [ "${FAKE_FC_CACHE_SLEEP:-0}" != "0" ]; then
              sleep "$FAKE_FC_CACHE_SLEEP"
            fi
            exit 0
            """,
        )
        write_executable(
            self.bin_dir / "fc-list",
            """
            #!/usr/bin/env bash
            printf 'fc-list %s\n' "$*" >> "$FAKE_CALL_LOG"
            if [ "${FAKE_FC_LIST_SLEEP:-0}" != "0" ]; then
              sleep "$FAKE_FC_LIST_SLEEP"
            fi
            if [ "${FAKE_FC_LIST_EMPTY:-0}" = "1" ]; then
              exit 0
            fi
            echo '/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc: Noto Sans CJK SC'
            """,
        )
        write_executable(
            self.bin_dir / "apt-get",
            """
            #!/usr/bin/env bash
            set -euo pipefail

            active_mirror="unknown"
            if [ -f "$CJK_FONTS_APT_MIRRORS_FILE" ]; then
              active_mirror="$(head -n 1 "$CJK_FONTS_APT_MIRRORS_FILE" | tr -d '\\r')"
            elif [ -f "$CJK_FONTS_APT_SOURCES_FILE" ]; then
              active_mirror="$(awk '/^[[:space:]]*URIs:/ {print $2; exit}' "$CJK_FONTS_APT_SOURCES_FILE")"
            fi

            subcmd="${1:-}"
            printf 'apt-get %s mirror=%s\n' "$subcmd" "$active_mirror" >> "$FAKE_CALL_LOG"
            if [ "${FAKE_LOG_APT_ARGS:-0}" = "1" ]; then
              printf 'apt-args %s\n' "$*" >> "$FAKE_CALL_LOG"
            fi

            is_fallback=0
            if [ "$active_mirror" = "${CJK_FONTS_FALLBACK_MIRROR:-http://archive.ubuntu.com/ubuntu/}" ]; then
              is_fallback=1
            fi

            run_behavior() {
              local behavior="$1"
              case "$behavior" in
                ok)
                  if [ "$subcmd" = "download" ]; then
                    printf 'VALID-DEB\n' > fonts-noto-cjk_1%3a20230817+repack1-3_all.deb
                  fi
                  exit 0
                  ;;
                invalid_deb)
                  printf 'CORRUPT-DEB\n' > fonts-noto-cjk_1%3a20230817+repack1-3_all.deb
                  exit 0
                  ;;
                fail100)
                  exit 100
                  ;;
                partial_warn_exit0)
                  echo "Err:1 ${active_mirror} noble InRelease" >&2
                  echo "  Connection failed" >&2
                  echo "W: Failed to fetch ${active_mirror}dists/noble/InRelease  Connection failed" >&2
                  echo "W: Some index files failed to download. They have been ignored, or old ones used instead." >&2
                  exit 0
                  ;;
                hang)
                  sleep 30
                  exit 0
                  ;;
                sleep1_ok)
                  sleep 1
                  if [ "$subcmd" = "download" ]; then
                    printf 'VALID-DEB\n' > fonts-noto-cjk_1%3a20230817+repack1-3_all.deb
                  fi
                  exit 0
                  ;;
                sleep1_fail100)
                  sleep 1
                  exit 100
                  ;;
                *)
                  echo "unknown fake behavior: $behavior" >&2
                  exit 99
                  ;;
              esac
            }

            case "$subcmd" in
              update)
                if [ "$is_fallback" -eq 1 ]; then
                  run_behavior "${FAKE_FALLBACK_UPDATE:-ok}"
                else
                  run_behavior "${FAKE_PRIMARY_UPDATE:-ok}"
                fi
                ;;
              download)
                if [ "$is_fallback" -eq 1 ]; then
                  run_behavior "${FAKE_FALLBACK_DOWNLOAD:-ok}"
                else
                  run_behavior "${FAKE_PRIMARY_DOWNLOAD:-ok}"
                fi
                ;;
              install)
                if [ "$is_fallback" -eq 1 ]; then
                  run_behavior "${FAKE_FALLBACK_INSTALL:-ok}"
                else
                  run_behavior "${FAKE_PRIMARY_INSTALL:-ok}"
                fi
                ;;
              *)
                exit 0
                ;;
            esac
            """,
        )

    def _run_script(
        self, extra_env: dict[str, str] | None = None
    ) -> tuple[subprocess.CompletedProcess, float]:
        env = {
            "PATH": f"{self.bin_dir}{os.pathsep}{os.environ['PATH']}",
            "HOME": str(self.root),
            "CJK_FONTS_CACHE_DIR": str(self.cache_dir),
            "CJK_FONTS_APT_CONF_FILE": str(self.apt_conf),
            "CJK_FONTS_APT_MIRRORS_FILE": str(self.apt_mirrors),
            "CJK_FONTS_APT_SOURCES_FILE": str(self.apt_sources),
            "CJK_FONTS_APT_LEGACY_SOURCES_FILE": str(self.apt_legacy_sources),
            "CJK_FONTS_FALLBACK_MIRROR": FALLBACK_MIRROR,
            "CJK_FONTS_TOTAL_TIMEOUT": "6",
            "CJK_FONTS_UPDATE_TIMEOUT": "2",
            "CJK_FONTS_DOWNLOAD_TIMEOUT": "1",
            "CJK_FONTS_FALLBACK_DOWNLOAD_TIMEOUT": "1",
            "CJK_FONTS_INSTALL_TIMEOUT": "1",
            "CJK_FONTS_DPKG_TIMEOUT": "2",
            "CJK_FONTS_FONT_VERIFY_TIMEOUT": "2",
            "CJK_FONTS_IO_TIMEOUT": "2",
            "CJK_FONTS_KILL_AFTER": "1",
            "FAKE_CALL_LOG": str(self.call_log),
            "GITHUB_OUTPUT": str(self.github_output),
            "GITHUB_RUN_ID": "123456",
            "GITHUB_RUN_ATTEMPT": "2",
        }
        if extra_env:
            env.update(extra_env)
        started = time.monotonic()
        done = subprocess.run(
            ["bash", str(SCRIPT)],
            env=env,
            capture_output=True,
            text=True,
            check=False,
            timeout=20,
        )
        elapsed = time.monotonic() - started
        return done, elapsed

    def _calls(self) -> list[str]:
        if not self.call_log.exists():
            return []
        return self.call_log.read_text(encoding="utf-8").splitlines()

    def test_valid_cached_deb_skips_network_and_does_not_resave_cache(self) -> None:
        cached = self.cache_dir / "fonts-noto-cjk_1%3a20230817+repack1-3_all.deb"
        cached.write_text("VALID-DEB\n", encoding="utf-8")

        done, _ = self._run_script(
            {"CJK_FONTS_MATCHED_CACHE_KEY": "fonts-noto-cjk-ubuntu-24.04-v2-abc"}
        )
        self.assertEqual(done.returncode, 0, done.stdout + done.stderr)
        calls = self._calls()
        self.assertFalse(any(c.startswith("apt-get ") for c in calls), calls)
        self.assertTrue(any(c.startswith("dpkg -i ") for c in calls), calls)
        outputs = parse_github_output(self.github_output)
        self.assertEqual(outputs.get("cache_save_needed"), "false")

    def test_corrupted_cached_deb_is_discarded_repaired_and_requests_new_cache_key(self) -> None:
        cached = self.cache_dir / "fonts-noto-cjk_1%3a20230817+repack1-3_all.deb"
        cached.write_text("CORRUPT-DATA\n", encoding="utf-8")

        done, _ = self._run_script(
            {"CJK_FONTS_MATCHED_CACHE_KEY": "fonts-noto-cjk-ubuntu-24.04-v2-broken"}
        )
        self.assertEqual(done.returncode, 0, done.stdout + done.stderr)
        self.assertIn("Discarding invalid cached archive", done.stdout)
        self.assertEqual(cached.read_text(encoding="utf-8"), "VALID-DEB\n")

        outputs = parse_github_output(self.github_output)
        self.assertEqual(outputs.get("cache_save_needed"), "true")
        self.assertTrue(outputs.get("cache_key_suffix", "").endswith("-r123456-2"), outputs)

    def test_empty_restored_cache_triggers_repaired_cache_key(self) -> None:
        done, _ = self._run_script(
            {"CJK_FONTS_MATCHED_CACHE_KEY": "fonts-noto-cjk-ubuntu-24.04-v2-empty"}
        )
        self.assertEqual(done.returncode, 0, done.stdout + done.stderr)

        outputs = parse_github_output(self.github_output)
        self.assertEqual(outputs.get("cache_save_needed"), "true")
        self.assertTrue(outputs.get("cache_key_suffix", "").endswith("-r123456-2"), outputs)

    def test_index_update_failure_switches_apt_mirrors_file_and_succeeds(self) -> None:
        done, _ = self._run_script(
            {
                "FAKE_PRIMARY_UPDATE": "fail100",
                "FAKE_FALLBACK_UPDATE": "ok",
                "FAKE_FALLBACK_DOWNLOAD": "ok",
            }
        )
        self.assertEqual(done.returncode, 0, done.stdout + done.stderr)
        self.assertEqual(self.apt_mirrors.read_text(encoding="utf-8").strip(), FALLBACK_MIRROR)
        self.assertEqual(
            [c for c in self._calls() if c.startswith("apt-get ")],
            [
                f"apt-get update mirror={DEFAULT_MIRROR}",
                f"apt-get update mirror={FALLBACK_MIRROR}",
                f"apt-get download mirror={FALLBACK_MIRROR}",
            ],
        )
        outputs = parse_github_output(self.github_output)
        self.assertEqual(outputs.get("cache_save_needed"), "true")
        self.assertTrue(outputs.get("cache_key_suffix"))

    def test_primary_index_partial_failure_exit_0_switches_mirror_and_succeeds(self) -> None:
        done, _ = self._run_script(
            {
                "FAKE_LOG_APT_ARGS": "1",
                "FAKE_PRIMARY_UPDATE": "partial_warn_exit0",
                "FAKE_FALLBACK_UPDATE": "ok",
                "FAKE_FALLBACK_DOWNLOAD": "ok",
            }
        )
        self.assertEqual(done.returncode, 0, done.stdout + done.stderr)
        self.assertIn('APT::Update::Error-Mode "any";', self.apt_conf.read_text(encoding="utf-8"))
        self.assertTrue(
            any("APT::Update::Error-Mode=any" in c for c in self._calls() if c.startswith("apt-args ")),
            self._calls(),
        )
        self.assertEqual(self.apt_mirrors.read_text(encoding="utf-8").strip(), FALLBACK_MIRROR)
        self.assertEqual(
            [c for c in self._calls() if c.startswith("apt-get ")],
            [
                f"apt-get update mirror={DEFAULT_MIRROR}",
                f"apt-get update mirror={FALLBACK_MIRROR}",
                f"apt-get download mirror={FALLBACK_MIRROR}",
            ],
        )

    def test_fallback_index_partial_failure_exit_0_reports_failure(self) -> None:
        done, _ = self._run_script(
            {
                "FAKE_PRIMARY_UPDATE": "partial_warn_exit0",
                "FAKE_FALLBACK_UPDATE": "partial_warn_exit0",
                "FAKE_FALLBACK_DOWNLOAD": "ok",
            }
        )
        self.assertNotEqual(
            done.returncode, 0, "expected failure when fallback apt-get update reports index errors"
        )
        self.assertEqual(self.apt_mirrors.read_text(encoding="utf-8").strip(), FALLBACK_MIRROR)
        self.assertEqual(
            [c for c in self._calls() if c.startswith("apt-get ")],
            [
                f"apt-get update mirror={DEFAULT_MIRROR}",
                f"apt-get update mirror={FALLBACK_MIRROR}",
            ],
        )
        self.assertFalse(any(c.startswith("fc-cache ") for c in self._calls()))
        self.assertEqual(parse_github_output(self.github_output), {})

    def test_index_update_failure_switches_ubuntu_sources_when_mirrors_file_absent(self) -> None:
        self.apt_mirrors.unlink()
        self.apt_sources.write_text(
            textwrap.dedent(
                """\
                Types: deb
                URIs: http://azure.archive.ubuntu.com/ubuntu/
                Suites: noble noble-updates

                Types: deb
                URIs: http://security.ubuntu.com/ubuntu/
                Suites: noble-security
                """
            ),
            encoding="utf-8",
        )

        done, _ = self._run_script(
            {
                "FAKE_PRIMARY_UPDATE": "fail100",
                "FAKE_FALLBACK_UPDATE": "ok",
                "FAKE_FALLBACK_DOWNLOAD": "ok",
            }
        )
        self.assertEqual(done.returncode, 0, done.stdout + done.stderr)
        updated_sources = self.apt_sources.read_text(encoding="utf-8")
        self.assertIn(f"URIs: {FALLBACK_MIRROR}", updated_sources)
        self.assertIn("URIs: http://security.ubuntu.com/ubuntu/", updated_sources)
        self.assertNotIn("azure.archive.ubuntu.com", updated_sources)
        self.assertEqual(
            [c for c in self._calls() if c.startswith("apt-get ")],
            [
                "apt-get update mirror=http://azure.archive.ubuntu.com/ubuntu/",
                f"apt-get update mirror={FALLBACK_MIRROR}",
                f"apt-get download mirror={FALLBACK_MIRROR}",
            ],
        )

    def test_mirror_rewrite_eacces_fails_without_retrying_original_mirror(self) -> None:
        done, _ = self._run_script(
            {
                "FAKE_PRIMARY_UPDATE": "fail100",
                "FAKE_TEE_EACCES_TARGET": str(self.apt_mirrors),
            }
        )
        self.assertNotEqual(done.returncode, 0, "expected failure when mirror rewrite returns EACCES")
        self.assertIn("Failed to write", done.stdout)
        self.assertEqual(self.apt_mirrors.read_text(encoding="utf-8").strip(), DEFAULT_MIRROR)
        self.assertEqual(
            [c for c in self._calls() if c.startswith("apt-get ")],
            [f"apt-get update mirror={DEFAULT_MIRROR}"],
        )
        self.assertFalse(any(c.startswith("fc-cache ") for c in self._calls()))

    def test_both_deb_downloads_time_out_fails_fast_within_overall_budget(self) -> None:
        done, elapsed = self._run_script(
            {
                "FAKE_PRIMARY_UPDATE": "ok",
                "FAKE_PRIMARY_DOWNLOAD": "hang",
                "FAKE_FALLBACK_UPDATE": "ok",
                "FAKE_FALLBACK_DOWNLOAD": "hang",
                "FAKE_PRIMARY_INSTALL": "hang",
                "FAKE_FALLBACK_INSTALL": "hang",
            }
        )
        self.assertNotEqual(done.returncode, 0, "expected failure when both deb downloads time out")
        self.assertLess(elapsed, 5.5, f"expected fail-fast within budget, took {elapsed:.2f}s")
        self.assertEqual(self.apt_mirrors.read_text(encoding="utf-8").strip(), FALLBACK_MIRROR)
        apt_calls = [c for c in self._calls() if c.startswith("apt-get ")]
        self.assertEqual(
            apt_calls,
            [
                f"apt-get update mirror={DEFAULT_MIRROR}",
                f"apt-get download mirror={DEFAULT_MIRROR}",
                f"apt-get update mirror={FALLBACK_MIRROR}",
                f"apt-get download mirror={FALLBACK_MIRROR}",
            ],
        )
        self.assertFalse(any(c.startswith("fc-cache ") for c in self._calls()))
        self.assertEqual(parse_github_output(self.github_output), {})

    def test_fallback_mirror_index_update_failure_reports_failure(self) -> None:
        done, _ = self._run_script(
            {
                "FAKE_PRIMARY_UPDATE": "fail100",
                "FAKE_FALLBACK_UPDATE": "fail100",
            }
        )
        self.assertNotEqual(done.returncode, 0, "expected failure when fallback apt-get update fails")
        self.assertIn("::error::", done.stdout)
        self.assertEqual(self.apt_mirrors.read_text(encoding="utf-8").strip(), FALLBACK_MIRROR)
        self.assertEqual(
            [c for c in self._calls() if c.startswith("apt-get ")],
            [
                f"apt-get update mirror={DEFAULT_MIRROR}",
                f"apt-get update mirror={FALLBACK_MIRROR}",
            ],
        )
        self.assertFalse(any(c.startswith("fc-cache ") for c in self._calls()))

    def test_fallback_mirror_index_timeout_fails_fast_within_budget(self) -> None:
        done, elapsed = self._run_script(
            {
                "CJK_FONTS_TOTAL_TIMEOUT": "4",
                "CJK_FONTS_UPDATE_TIMEOUT": "1",
                "FAKE_PRIMARY_UPDATE": "fail100",
                "FAKE_FALLBACK_UPDATE": "hang",
            }
        )
        self.assertNotEqual(done.returncode, 0)
        self.assertLess(elapsed, 3.0, f"expected fast fallback index timeout, took {elapsed:.2f}s")
        self.assertEqual(
            [c for c in self._calls() if c.startswith("apt-get ")],
            [
                f"apt-get update mirror={DEFAULT_MIRROR}",
                f"apt-get update mirror={FALLBACK_MIRROR}",
            ],
        )

    def test_fallback_mirror_download_failure_reports_failure(self) -> None:
        done, _ = self._run_script(
            {
                "FAKE_PRIMARY_UPDATE": "ok",
                "FAKE_PRIMARY_DOWNLOAD": "fail100",
                "FAKE_FALLBACK_UPDATE": "ok",
                "FAKE_FALLBACK_DOWNLOAD": "fail100",
            }
        )
        self.assertNotEqual(done.returncode, 0, "expected failure when fallback download fails")
        self.assertIn("::error::", done.stdout)
        self.assertEqual(
            [c for c in self._calls() if c.startswith("apt-get ")],
            [
                f"apt-get update mirror={DEFAULT_MIRROR}",
                f"apt-get download mirror={DEFAULT_MIRROR}",
                f"apt-get update mirror={FALLBACK_MIRROR}",
                f"apt-get download mirror={FALLBACK_MIRROR}",
            ],
        )
        self.assertFalse(any(c.startswith("fc-cache ") for c in self._calls()))

    def test_dpkg_failure_bounded_apt_install_fallback_switches_mirror_and_respects_timeout(
        self,
    ) -> None:
        done, elapsed = self._run_script(
            {
                "FAKE_DPKG_FAIL": "1",
                "FAKE_PRIMARY_UPDATE": "ok",
                "FAKE_PRIMARY_DOWNLOAD": "ok",
                "FAKE_PRIMARY_INSTALL": "hang",
                "FAKE_FALLBACK_UPDATE": "ok",
                "FAKE_FALLBACK_INSTALL": "hang",
            }
        )
        self.assertNotEqual(
            done.returncode, 0, "expected failure when bounded apt-get install times out"
        )
        self.assertLess(elapsed, 5.5, f"expected bounded apt-get install fallback, took {elapsed:.2f}s")
        self.assertEqual(
            [c for c in self._calls() if c.startswith("apt-get ")],
            [
                f"apt-get update mirror={DEFAULT_MIRROR}",
                f"apt-get download mirror={DEFAULT_MIRROR}",
                f"apt-get install mirror={DEFAULT_MIRROR}",
                f"apt-get update mirror={FALLBACK_MIRROR}",
                f"apt-get install mirror={FALLBACK_MIRROR}",
            ],
        )

    def test_blocking_dpkg_on_cached_deb_respects_overall_budget(self) -> None:
        cached = self.cache_dir / "fonts-noto-cjk_1%3a20230817+repack1-3_all.deb"
        cached.write_text("VALID-DEB\n", encoding="utf-8")

        done, elapsed = self._run_script(
            {
                "CJK_FONTS_TOTAL_TIMEOUT": "1",
                "CJK_FONTS_DPKG_TIMEOUT": "10",
                "FAKE_DPKG_SLEEP": "3",
            }
        )
        self.assertNotEqual(done.returncode, 0, "blocking dpkg must not succeed past overall budget")
        self.assertLess(elapsed, 2.0, f"expected dpkg timeout within 1s budget, took {elapsed:.2f}s")
        self.assertIn("dpkg -i timed out", done.stdout)
        self.assertTrue(cached.exists(), "timeout must not discard a valid cached deb")
        self.assertFalse(any(c.startswith("apt-get ") for c in self._calls()))
        self.assertFalse(any(c.startswith("fc-cache ") for c in self._calls()))

    def test_blocking_fc_cache_respects_overall_budget(self) -> None:
        cached = self.cache_dir / "fonts-noto-cjk_1%3a20230817+repack1-3_all.deb"
        cached.write_text("VALID-DEB\n", encoding="utf-8")

        done, elapsed = self._run_script(
            {
                "CJK_FONTS_TOTAL_TIMEOUT": "1",
                "CJK_FONTS_FONT_VERIFY_TIMEOUT": "10",
                "FAKE_FC_CACHE_SLEEP": "3",
            }
        )
        self.assertNotEqual(done.returncode, 0, "blocking fc-cache must fail within overall budget")
        self.assertLess(elapsed, 2.0, f"expected fc-cache timeout within 1s budget, took {elapsed:.2f}s")
        self.assertIn("fc-cache -f failed (exit 124)", done.stdout)
        self.assertFalse(any(c.startswith("fc-list ") for c in self._calls()))

    def test_blocking_fc_list_respects_overall_budget(self) -> None:
        cached = self.cache_dir / "fonts-noto-cjk_1%3a20230817+repack1-3_all.deb"
        cached.write_text("VALID-DEB\n", encoding="utf-8")

        done, elapsed = self._run_script(
            {
                "CJK_FONTS_TOTAL_TIMEOUT": "1",
                "CJK_FONTS_FONT_VERIFY_TIMEOUT": "10",
                "FAKE_FC_LIST_SLEEP": "3",
            }
        )
        self.assertNotEqual(done.returncode, 0, "blocking fc-list must fail within overall budget")
        self.assertLess(elapsed, 2.0, f"expected fc-list timeout within 1s budget, took {elapsed:.2f}s")
        self.assertIn("fc-list :lang=zh failed (exit 124)", done.stdout)

    def test_term_ignoring_dpkg_fits_inside_overall_budget(self) -> None:
        cached = self.cache_dir / "fonts-noto-cjk_1%3a20230817+repack1-3_all.deb"
        cached.write_text("VALID-DEB\n", encoding="utf-8")

        done, elapsed = self._run_script(
            {
                "CJK_FONTS_TOTAL_TIMEOUT": "2",
                "CJK_FONTS_DPKG_TIMEOUT": "10",
                "CJK_FONTS_KILL_AFTER": "5",
                "FAKE_DPKG_IGNORE_TERM": "1",
                "FAKE_DPKG_SLEEP": "30",
            }
        )
        self.assertNotEqual(done.returncode, 0, "TERM-ignoring dpkg must fail within overall budget")
        self.assertLess(
            elapsed,
            2.3,
            f"expected TERM+KILL to fit inside 2s budget, took {elapsed:.2f}s",
        )
        self.assertTrue(
            "dpkg -i timed out" in done.stdout or "exceeded overall time limit" in done.stdout,
            done.stdout + done.stderr,
        )
        self.assertTrue(cached.exists(), "timeout must not discard a valid cached deb")
        self.assertFalse(any(c.startswith("fc-cache ") for c in self._calls()))

    def test_blocking_mv_respects_overall_budget(self) -> None:
        done, elapsed = self._run_script(
            {
                "CJK_FONTS_TOTAL_TIMEOUT": "1",
                "CJK_FONTS_IO_TIMEOUT": "10",
                "CJK_FONTS_KILL_AFTER": "5",
                "FAKE_PRIMARY_UPDATE": "ok",
                "FAKE_PRIMARY_DOWNLOAD": "ok",
                "FAKE_MV_IGNORE_TERM": "1",
                "FAKE_MV_SLEEP": "3",
            }
        )
        self.assertNotEqual(done.returncode, 0, "blocking mv must fail within overall budget")
        self.assertLess(elapsed, 1.5, f"expected mv timeout within 1s budget, took {elapsed:.2f}s")
        self.assertTrue(
            "mv timed out" in done.stdout or "exceeded overall time limit" in done.stdout,
            done.stdout + done.stderr,
        )
        self.assertFalse(any(c.startswith("dpkg ") for c in self._calls()))
        self.assertFalse(any(c.startswith("fc-cache ") for c in self._calls()))

    def test_blocking_startup_mkdir_respects_overall_budget(self) -> None:
        done, elapsed = self._run_script(
            {
                "CJK_FONTS_TOTAL_TIMEOUT": "1",
                "CJK_FONTS_IO_TIMEOUT": "10",
                "CJK_FONTS_KILL_AFTER": "5",
                "FAKE_MKDIR_IGNORE_TERM": "1",
                "FAKE_MKDIR_SLEEP": "3",
            }
        )
        self.assertNotEqual(done.returncode, 0, "blocking startup mkdir must fail within budget")
        self.assertLess(
            elapsed, 1.5, f"expected startup mkdir timeout within 1s budget, took {elapsed:.2f}s"
        )
        self.assertFalse(any(c.startswith("apt-get ") for c in self._calls()))
        self.assertFalse(any(c.startswith("dpkg ") for c in self._calls()))

    def test_blocking_startup_mktemp_respects_overall_budget(self) -> None:
        done, elapsed = self._run_script(
            {
                "CJK_FONTS_TOTAL_TIMEOUT": "1",
                "CJK_FONTS_IO_TIMEOUT": "10",
                "CJK_FONTS_KILL_AFTER": "5",
                "FAKE_MKTEMP_IGNORE_TERM": "1",
                "FAKE_MKTEMP_SLEEP": "3",
            }
        )
        self.assertNotEqual(done.returncode, 0, "blocking startup mktemp must fail within budget")
        self.assertLess(
            elapsed, 1.5, f"expected startup mktemp timeout within 1s budget, took {elapsed:.2f}s"
        )
        self.assertFalse(any(c.startswith("apt-get ") for c in self._calls()))

    def test_blocking_cleanup_rm_respects_overall_budget(self) -> None:
        cached = self.cache_dir / "fonts-noto-cjk_1%3a20230817+repack1-3_all.deb"
        cached.write_text("VALID-DEB\n", encoding="utf-8")

        done, elapsed = self._run_script(
            {
                "CJK_FONTS_TOTAL_TIMEOUT": "1",
                "CJK_FONTS_IO_TIMEOUT": "10",
                "CJK_FONTS_KILL_AFTER": "5",
                "FAKE_RM_BLOCK_CLEANUP": "1",
                "FAKE_RM_IGNORE_TERM": "1",
                "FAKE_RM_SLEEP": "3",
            }
        )
        self.assertNotEqual(done.returncode, 0, "blocking cleanup rm must fail within budget")
        self.assertLess(
            elapsed, 1.5, f"expected cleanup rm timeout within 1s budget, took {elapsed:.2f}s"
        )
        self.assertTrue(
            "Cleanup timed out" in done.stdout or "exceeded overall time limit" in done.stdout,
            done.stdout + done.stderr,
        )

    def _assert_pid_dead(self, pid: int, label: str) -> None:
        try:
            os.kill(pid, 0)
        except ProcessLookupError:
            return
        try:
            os.kill(pid, signal.SIGKILL)
        except ProcessLookupError:
            return
        self.fail(f"{label} (pid={pid}) survived after script returned")

    def test_blocking_date_does_not_bypass_overall_budget(self) -> None:
        cached = self.cache_dir / "fonts-noto-cjk_1%3a20230817+repack1-3_all.deb"
        cached.write_text("VALID-DEB\n", encoding="utf-8")

        done, elapsed = self._run_script(
            {
                "CJK_FONTS_TOTAL_TIMEOUT": "1",
                "FAKE_DATE_IGNORE_TERM": "1",
                "FAKE_DATE_SLEEP": "3",
            }
        )
        self.assertEqual(done.returncode, 0, done.stdout + done.stderr)
        self.assertLess(elapsed, 0.8, f"external blocking date slowed startup: {elapsed:.2f}s")

    def test_parent_first_exit_kills_term_ignoring_descendant(self) -> None:
        cached = self.cache_dir / "fonts-noto-cjk_1%3a20230817+repack1-3_all.deb"
        cached.write_text("VALID-DEB\n", encoding="utf-8")
        desc_pid_file = self.root / "dpkg_desc.pid"

        done, elapsed = self._run_script(
            {
                "CJK_FONTS_TOTAL_TIMEOUT": "1",
                "CJK_FONTS_DPKG_TIMEOUT": "10",
                "CJK_FONTS_KILL_AFTER": "5",
                "FAKE_DPKG_DESC_PID_FILE": str(desc_pid_file),
                "FAKE_DPKG_EXIT_FIRST_ON_TERM": "1",
                "FAKE_DPKG_SLEEP": "30",
            }
        )
        self.assertNotEqual(done.returncode, 0, done.stdout + done.stderr)
        self.assertLess(elapsed, 1.5, f"expected completion within 1s budget, took {elapsed:.2f}s")
        self.assertTrue(desc_pid_file.exists(), "expected descendant pid file to be written")
        desc_pid = int(desc_pid_file.read_text(encoding="utf-8").strip())
        self._assert_pid_dead(desc_pid, "TERM-ignoring dpkg descendant")

    def test_blocking_cat_with_term_ignoring_descendant_is_cleaned_up(self) -> None:
        desc_pid_file = self.root / "cat_desc.pid"

        done, elapsed = self._run_script(
            {
                "CJK_FONTS_TOTAL_TIMEOUT": "1",
                "CJK_FONTS_IO_TIMEOUT": "10",
                "CJK_FONTS_KILL_AFTER": "5",
                "FAKE_PRIMARY_UPDATE": "ok",
                "FAKE_PRIMARY_DOWNLOAD": "ok",
                "FAKE_CAT_DESC_PID_FILE": str(desc_pid_file),
                "FAKE_CAT_SLEEP": "30",
            }
        )
        self.assertNotEqual(done.returncode, 0, done.stdout + done.stderr)
        self.assertLess(elapsed, 1.5, f"expected completion within 1s budget, took {elapsed:.2f}s")
        self.assertTrue(desc_pid_file.exists(), "expected cat descendant pid file to be written")
        desc_pid = int(desc_pid_file.read_text(encoding="utf-8").strip())
        self._assert_pid_dead(desc_pid, "TERM-ignoring cat descendant")

    def test_entry_sigterm_cleans_up_child_and_term_ignoring_descendant(self) -> None:
        cached = self.cache_dir / "fonts-noto-cjk_1%3a20230817+repack1-3_all.deb"
        cached.write_text("VALID-DEB\n", encoding="utf-8")
        desc_pid_file = self.root / "entry_desc.pid"
        dpkg_pid_file = self.root / "entry_dpkg.pid"
        ready_file = self.root / "entry_ready.flag"

        env = {
            "PATH": f"{self.bin_dir}{os.pathsep}{os.environ['PATH']}",
            "HOME": str(self.root),
            "CJK_FONTS_CACHE_DIR": str(self.cache_dir),
            "CJK_FONTS_APT_CONF_FILE": str(self.apt_conf),
            "CJK_FONTS_APT_MIRRORS_FILE": str(self.apt_mirrors),
            "CJK_FONTS_APT_SOURCES_FILE": str(self.apt_sources),
            "CJK_FONTS_APT_LEGACY_SOURCES_FILE": str(self.apt_legacy_sources),
            "CJK_FONTS_FALLBACK_MIRROR": FALLBACK_MIRROR,
            "CJK_FONTS_TOTAL_TIMEOUT": "10",
            "CJK_FONTS_DPKG_TIMEOUT": "10",
            "FAKE_CALL_LOG": str(self.call_log),
            "FAKE_DPKG_DESC_PID_FILE": str(desc_pid_file),
            "FAKE_DPKG_SELF_PID_FILE": str(dpkg_pid_file),
            "FAKE_DPKG_READY_FILE": str(ready_file),
            "FAKE_DPKG_EXIT_FIRST_ON_TERM": "1",
            "FAKE_DPKG_SLEEP": "30",
        }

        proc = subprocess.Popen(
            ["bash", str(SCRIPT)],
            env=env,
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            text=True,
            start_new_session=True,
        )
        try:
            wait_until = time.monotonic() + 5.0
            while not ready_file.exists() and time.monotonic() < wait_until:
                time.sleep(0.02)
            self.assertTrue(ready_file.exists(), "fake dpkg never started")

            t_sig = time.monotonic()
            proc.send_signal(signal.SIGTERM)
            stdout, stderr = proc.communicate(timeout=5)
            elapsed_after_sig = time.monotonic() - t_sig
        finally:
            if proc.poll() is None:
                proc.kill()
                proc.wait(timeout=5)

        self.assertNotEqual(proc.returncode, 0, stdout + stderr)
        self.assertLess(
            elapsed_after_sig,
            1.5,
            f"entry SIGTERM cleanup took too long: {elapsed_after_sig:.2f}s",
        )
        dpkg_pid = int(dpkg_pid_file.read_text(encoding="utf-8").strip())
        desc_pid = int(desc_pid_file.read_text(encoding="utf-8").strip())
        self._assert_pid_dead(dpkg_pid, "fake dpkg after entry SIGTERM")
        self._assert_pid_dead(desc_pid, "TERM-ignoring descendant after entry SIGTERM")

    def test_normal_exit_cleanup_rm_failure_fails_accurately(self) -> None:
        cached = self.cache_dir / "fonts-noto-cjk_1%3a20230817+repack1-3_all.deb"
        cached.write_text("VALID-DEB\n", encoding="utf-8")

        done, _ = self._run_script({"FAKE_RM_FAIL_CLEANUP": "1"})
        self.assertNotEqual(
            done.returncode, 0, "expected failure when normal EXIT cleanup rm returns 1"
        )
        self.assertIn("Cleanup failed", done.stdout)

    def test_eperm_root_only_pgid_escalates_to_sudo_kill(self) -> None:
        cached = self.cache_dir / "fonts-noto-cjk_1%3a20230817+repack1-3_all.deb"
        cached.write_text("VALID-DEB\n", encoding="utf-8")
        desc_pid_file = self.root / "eperm_desc.pid"

        done, elapsed = self._run_script(
            {
                "CJK_FONTS_TOTAL_TIMEOUT": "1",
                "CJK_FONTS_DPKG_TIMEOUT": "10",
                "CJK_FONTS_KILL_AFTER": "5",
                "CJK_FONTS_KILL_CMD": str(self.bin_dir / "fake-eperm-kill"),
                "CJK_FONTS_SUDO_KILL_CMD": self.real_kill,
                "FAKE_EPERM_DESC_PID_FILE": str(desc_pid_file),
                "FAKE_DPKG_DESC_PID_FILE": str(desc_pid_file),
                "FAKE_DPKG_EXIT_FIRST_ON_TERM": "1",
                "FAKE_DPKG_SLEEP": "30",
            }
        )
        self.assertNotEqual(done.returncode, 0, done.stdout + done.stderr)
        self.assertLess(elapsed, 1.5, f"expected EPERM escalation within 1s budget, took {elapsed:.2f}s")
        self.assertTrue(desc_pid_file.exists(), "expected descendant pid file")
        desc_pid = int(desc_pid_file.read_text(encoding="utf-8").strip())
        self._assert_pid_dead(desc_pid, "simulated root-only descendant after sudo kill")
        self.assertTrue(
            any(c.startswith("sudo -n ") and "KILL" in c for c in self._calls()),
            f"expected sudo -n kill escalation on EPERM, got calls: {self._calls()}",
        )

    def test_mixed_privilege_pgid_single_group_escalates_to_sudo_kill(self) -> None:
        cached = self.cache_dir / "fonts-noto-cjk_1%3a20230817+repack1-3_all.deb"
        cached.write_text("VALID-DEB\n", encoding="utf-8")
        user_pid_file = self.root / "mixed_single_user.pid"
        root_pid_file = self.root / "mixed_single_root.pid"

        try:
            done, elapsed = self._run_script(
                {
                    "CJK_FONTS_TOTAL_TIMEOUT": "1",
                    "CJK_FONTS_DPKG_TIMEOUT": "10",
                    "CJK_FONTS_KILL_AFTER": "5",
                    "CJK_FONTS_KILL_CMD": str(self.bin_dir / "fake-mixed-kill"),
                    "CJK_FONTS_SUDO_KILL_CMD": self.real_kill,
                    "FAKE_SUDO_WRAP": "1",
                    "FAKE_MIXED_USER_PID_FILE": str(user_pid_file),
                    "FAKE_MIXED_ROOT_PID_FILE": str(root_pid_file),
                    "FAKE_DPKG_EXIT_FIRST_ON_TERM": "1",
                    "FAKE_DPKG_SLEEP": "30",
                }
            )
            self.assertNotEqual(done.returncode, 0, done.stdout + done.stderr)
            self.assertLess(
                elapsed,
                1.5,
                f"mixed-privilege single-group cleanup exceeded 1s budget: {elapsed:.2f}s",
            )
            self.assertTrue(user_pid_file.exists(), "expected normal-user member pid file")
            self.assertTrue(root_pid_file.exists(), "expected simulated root member pid file")
            user_pid = int(user_pid_file.read_text(encoding="utf-8").strip())
            root_pid = int(root_pid_file.read_text(encoding="utf-8").strip())
            self._assert_pid_dead(user_pid, "mixed-privilege normal-user member")
            self._assert_pid_dead(root_pid, "mixed-privilege simulated root member")

            calls = self._calls()
            unpriv_kill_idx = next(
                (i for i, c in enumerate(calls) if c.startswith("unpriv-kill -s KILL ")),
                None,
            )
            sudo_kill_idx = next(
                (i for i, c in enumerate(calls) if c.startswith("sudo -n ") and "KILL" in c),
                None,
            )
            self.assertIsNotNone(
                unpriv_kill_idx, f"expected initial unprivileged KILL on mixed group: {calls}"
            )
            self.assertIsNotNone(
                sudo_kill_idx, f"expected sudo KILL escalation after unprivileged KILL: {calls}"
            )
            self.assertGreater(
                sudo_kill_idx,
                unpriv_kill_idx,
                f"expected sudo KILL after unprivileged KILL: {calls}",
            )
        finally:
            for pid_file in (user_pid_file, root_pid_file):
                if pid_file.exists():
                    pid = int(pid_file.read_text(encoding="utf-8").strip())
                    try:
                        os.kill(pid, signal.SIGKILL)
                    except ProcessLookupError:
                        pass

    def test_mixed_privilege_pgid_multi_group_entry_sigterm_escalates_to_sudo_kill(self) -> None:
        cached = self.cache_dir / "fonts-noto-cjk_1%3a20230817+repack1-3_all.deb"
        cached.write_text("VALID-DEB\n", encoding="utf-8")
        user_pid_file = self.root / "mixed_multi_user.pid"
        root_pid_file = self.root / "mixed_multi_root.pid"
        ready_file = self.root / "mixed_multi.ready"
        tmpdir = self.root / "mixed_multi_tmp"
        tmpdir.mkdir()

        env = {
            "PATH": f"{self.bin_dir}{os.pathsep}{os.environ['PATH']}",
            "HOME": str(self.root),
            "TMPDIR": str(tmpdir),
            "CJK_FONTS_CACHE_DIR": str(self.cache_dir),
            "CJK_FONTS_APT_CONF_FILE": str(self.apt_conf),
            "CJK_FONTS_APT_MIRRORS_FILE": str(self.apt_mirrors),
            "CJK_FONTS_APT_SOURCES_FILE": str(self.apt_sources),
            "CJK_FONTS_APT_LEGACY_SOURCES_FILE": str(self.apt_legacy_sources),
            "CJK_FONTS_FALLBACK_MIRROR": FALLBACK_MIRROR,
            "CJK_FONTS_TOTAL_TIMEOUT": "10",
            "CJK_FONTS_DPKG_TIMEOUT": "10",
            "CJK_FONTS_KILL_CMD": str(self.bin_dir / "fake-mixed-kill"),
            "CJK_FONTS_SUDO_KILL_CMD": self.real_kill,
            "FAKE_CALL_LOG": str(self.call_log),
            "FAKE_SUDO_WRAP": "1",
            "FAKE_MIXED_USER_PID_FILE": str(user_pid_file),
            "FAKE_MIXED_ROOT_PID_FILE": str(root_pid_file),
            "FAKE_DPKG_READY_FILE": str(ready_file),
            "FAKE_DPKG_EXIT_FIRST_ON_TERM": "1",
            "FAKE_DPKG_SLEEP": "30",
        }

        proc = subprocess.Popen(
            ["bash", str(SCRIPT)],
            env=env,
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            text=True,
            start_new_session=True,
        )
        try:
            wait_until = time.monotonic() + 5.0
            while not ready_file.exists() and time.monotonic() < wait_until:
                time.sleep(0.02)
            self.assertTrue(ready_file.exists(), "fake dpkg never started")

            t_sig = time.monotonic()
            proc.send_signal(signal.SIGTERM)
            stdout, stderr = proc.communicate(timeout=5)
            elapsed_after_sig = time.monotonic() - t_sig

            self.assertEqual(proc.returncode, 143, stdout + stderr)
            self.assertLess(
                elapsed_after_sig,
                1.5,
                f"mixed-privilege entry SIGTERM took too long: {elapsed_after_sig:.2f}s",
            )
            user_pid = int(user_pid_file.read_text(encoding="utf-8").strip())
            root_pid = int(root_pid_file.read_text(encoding="utf-8").strip())
            self._assert_pid_dead(
                user_pid, "mixed-privilege normal-user member after entry SIGTERM"
            )
            self._assert_pid_dead(
                root_pid, "mixed-privilege simulated root member after entry SIGTERM"
            )
            calls = self._calls()
            self.assertTrue(
                any(c.startswith("unpriv-kill -s KILL ") for c in calls),
                f"expected unprivileged KILL on mixed group: {calls}",
            )
            self.assertTrue(
                any(c.startswith("sudo -n ") and "KILL" in c for c in calls),
                f"expected sudo KILL escalation on mixed group: {calls}",
            )
            self.assertEqual(
                list(tmpdir.iterdir()), [], f"leftover files: {list(tmpdir.iterdir())}"
            )
        finally:
            if proc.poll() is None:
                proc.kill()
                proc.wait(timeout=5)
            for pid_file in (user_pid_file, root_pid_file):
                if pid_file.exists():
                    pid = int(pid_file.read_text(encoding="utf-8").strip())
                    try:
                        os.kill(pid, signal.SIGKILL)
                    except ProcessLookupError:
                        pass

    def test_mixed_zombie_and_root_descendant_pgid_escalates_to_sudo_kill(self) -> None:
        cached = self.cache_dir / "fonts-noto-cjk_1%3a20230817+repack1-3_all.deb"
        cached.write_text("VALID-DEB\n", encoding="utf-8")
        root_pid_file = self.root / "mixed_zombie_root.pid"
        holder_pid_file = self.root / "mixed_zombie_holder.pid"
        zombie_pid_file = self.root / "mixed_zombie.pid"
        tmpdir = self.root / "mixed_zombie_tmp"
        tmpdir.mkdir()

        try:
            done, elapsed = self._run_script(
                {
                    "TMPDIR": str(tmpdir),
                    "CJK_FONTS_TOTAL_TIMEOUT": "1",
                    "CJK_FONTS_DPKG_TIMEOUT": "10",
                    "CJK_FONTS_KILL_AFTER": "5",
                    "CJK_FONTS_KILL_CMD": str(self.bin_dir / "fake-mixed-kill"),
                    "CJK_FONTS_SUDO_KILL_CMD": self.real_kill,
                    "FAKE_SUDO_WRAP": "1",
                    "FAKE_MIXED_INCLUDE_ZOMBIES": "1",
                    "FAKE_MIXED_ROOT_PID_FILE": str(root_pid_file),
                    "FAKE_DPKG_ZOMBIE_HOLDER_PID_FILE": str(holder_pid_file),
                    "FAKE_DPKG_ZOMBIE_PID_FILE": str(zombie_pid_file),
                    "FAKE_DPKG_EXIT_FIRST_ON_TERM": "1",
                    "FAKE_DPKG_SLEEP": "30",
                }
            )
            self.assertNotEqual(done.returncode, 0, done.stdout + done.stderr)
            self.assertLess(
                elapsed,
                1.5,
                f"mixed zombie + root descendant cleanup exceeded 1s budget: {elapsed:.2f}s",
            )
            self.assertTrue(root_pid_file.exists(), "expected simulated root member pid file")
            self.assertTrue(holder_pid_file.exists(), "expected zombie holder pid file")
            self.assertTrue(zombie_pid_file.exists(), "expected zombie pid file")
            root_pid = int(root_pid_file.read_text(encoding="utf-8").strip())
            self._assert_pid_dead(root_pid, "simulated root descendant masked by user zombie")
            calls = self._calls()
            self.assertTrue(
                any(c.startswith("sudo -n ") and "KILL" in c for c in calls),
                f"expected sudo KILL escalation when user zombie masks root member: {calls}",
            )
            self.assertEqual(
                list(tmpdir.iterdir()), [], f"leftover files: {list(tmpdir.iterdir())}"
            )
        finally:
            for pid_file in (root_pid_file, holder_pid_file):
                if pid_file.exists():
                    pid = int(pid_file.read_text(encoding="utf-8").strip())
                    try:
                        os.kill(pid, signal.SIGKILL)
                    except ProcessLookupError:
                        pass

    def test_entry_sigterm_interleaved_with_setsid_kills_new_pgid_descendant(self) -> None:
        cached = self.cache_dir / "fonts-noto-cjk_1%3a20230817+repack1-3_all.deb"
        cached.write_text("VALID-DEB\n", encoding="utf-8")
        setsid_pid_file = self.root / "interleaved_setsid.pid"
        setsid_ready_file = self.root / "interleaved_setsid.ready"
        desc_pid_file = self.root / "interleaved_setsid_desc.pid"
        tmpdir = self.root / "interleaved_setsid_tmp"
        tmpdir.mkdir()

        env = {
            "PATH": f"{self.bin_dir}{os.pathsep}{os.environ['PATH']}",
            "HOME": str(self.root),
            "TMPDIR": str(tmpdir),
            "CJK_FONTS_CACHE_DIR": str(self.cache_dir),
            "CJK_FONTS_APT_CONF_FILE": str(self.apt_conf),
            "CJK_FONTS_APT_MIRRORS_FILE": str(self.apt_mirrors),
            "CJK_FONTS_APT_SOURCES_FILE": str(self.apt_sources),
            "CJK_FONTS_APT_LEGACY_SOURCES_FILE": str(self.apt_legacy_sources),
            "CJK_FONTS_FALLBACK_MIRROR": FALLBACK_MIRROR,
            "CJK_FONTS_TOTAL_TIMEOUT": "10",
            "FAKE_CALL_LOG": str(self.call_log),
            "FAKE_SETSID_TERM_THEN_SETSID": "1",
            "FAKE_SETSID_PID_FILE": str(setsid_pid_file),
            "FAKE_SETSID_READY_FILE": str(setsid_ready_file),
            "FAKE_SETSID_DESC_PID_FILE": str(desc_pid_file),
        }

        proc = subprocess.Popen(
            ["bash", str(SCRIPT)],
            env=env,
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            text=True,
            start_new_session=True,
        )
        try:
            wait_until = time.monotonic() + 5.0
            while not setsid_ready_file.exists() and time.monotonic() < wait_until:
                time.sleep(0.02)
            self.assertTrue(setsid_ready_file.exists(), "fake setsid launcher never started")

            t_sig = time.monotonic()
            proc.send_signal(signal.SIGTERM)
            stdout, stderr = proc.communicate(timeout=5)
            elapsed_after_sig = time.monotonic() - t_sig

            self.assertEqual(proc.returncode, 143, stdout + stderr)
            self.assertLess(
                elapsed_after_sig,
                1.5,
                f"TERM/setsid interleaved cleanup took too long: {elapsed_after_sig:.2f}s",
            )
            self.assertTrue(
                desc_pid_file.exists(),
                "expected fake setsid to cross setsid(2) on TERM and spawn descendant",
            )
            desc_pid = int(desc_pid_file.read_text(encoding="utf-8").strip())
            self._assert_pid_dead(desc_pid, "TERM-ignoring descendant in newly created PGID")
            self.assertEqual(
                list(tmpdir.iterdir()), [], f"leftover tracking files: {list(tmpdir.iterdir())}"
            )
        finally:
            if proc.poll() is None:
                proc.kill()
                proc.wait(timeout=5)
            if desc_pid_file.exists():
                desc_pid = int(desc_pid_file.read_text(encoding="utf-8").strip())
                try:
                    os.kill(desc_pid, signal.SIGKILL)
                except ProcessLookupError:
                    pass

    def test_mixed_zombie_and_root_with_scan_timeout_escalates_and_fails_cleanly(self) -> None:
        cached = self.cache_dir / "fonts-noto-cjk_1%3a20230817+repack1-3_all.deb"
        cached.write_text("VALID-DEB\n", encoding="utf-8")
        root_pid_file = self.root / "scan_to_zombie_root.pid"
        holder_pid_file = self.root / "scan_to_zombie_holder.pid"
        zombie_pid_file = self.root / "scan_to_zombie.pid"
        awk_marker_file = self.root / "scan_to_zombie_awk.marker"
        tmpdir = self.root / "scan_to_zombie_tmp"
        tmpdir.mkdir()

        try:
            done, elapsed = self._run_script(
                {
                    "TMPDIR": str(tmpdir),
                    "CJK_FONTS_TOTAL_TIMEOUT": "2",
                    "CJK_FONTS_DPKG_TIMEOUT": "10",
                    "CJK_FONTS_KILL_AFTER": "5",
                    "CJK_FONTS_KILL_CMD": str(self.bin_dir / "fake-mixed-kill"),
                    "CJK_FONTS_SUDO_KILL_CMD": self.real_kill,
                    "FAKE_SUDO_WRAP": "1",
                    "FAKE_MIXED_INCLUDE_ZOMBIES": "1",
                    "FAKE_MIXED_ROOT_PID_FILE": str(root_pid_file),
                    "FAKE_DPKG_ZOMBIE_HOLDER_PID_FILE": str(holder_pid_file),
                    "FAKE_DPKG_ZOMBIE_PID_FILE": str(zombie_pid_file),
                    "FAKE_DPKG_SLEEP": "0",
                    "FAKE_AWK_BLOCK_PROC_SCAN": "1",
                    "FAKE_AWK_IGNORE_TERM": "1",
                    "FAKE_AWK_SLEEP": "3",
                    "FAKE_AWK_MARKER_FILE": str(awk_marker_file),
                }
            )
            self.assertNotEqual(
                done.returncode,
                0,
                "incomplete /proc scan over a zombie-masked group must not exit 0",
            )
            self.assertLess(
                elapsed,
                2.5,
                f"mixed zombie+root scan-timeout cleanup exceeded budget: {elapsed:.2f}s",
            )
            self.assertTrue(awk_marker_file.exists(), "expected /proc scan awk path to time out")
            self.assertTrue(root_pid_file.exists(), "expected simulated root member pid file")
            self.assertTrue(holder_pid_file.exists(), "expected zombie holder pid file")
            self.assertTrue(zombie_pid_file.exists(), "expected zombie pid file")
            root_pid = int(root_pid_file.read_text(encoding="utf-8").strip())
            self._assert_pid_dead(
                root_pid, "simulated root descendant after conservative scan-timeout escalation"
            )
            calls = self._calls()
            self.assertTrue(
                any(c.startswith("sudo -n ") and "KILL" in c for c in calls),
                f"expected conservative sudo KILL on incomplete /proc scan: {calls}",
            )
            self.assertIn("::error::", done.stdout)
            self.assertEqual(
                list(tmpdir.iterdir()), [], f"leftover files: {list(tmpdir.iterdir())}"
            )
        finally:
            for pid_file in (root_pid_file, holder_pid_file):
                if pid_file.exists():
                    pid = int(pid_file.read_text(encoding="utf-8").strip())
                    try:
                        os.kill(pid, signal.SIGKILL)
                    except ProcessLookupError:
                        pass

    def test_multi_group_delayed_sudo_term_reserves_budget_for_sudo_kill(self) -> None:
        cached = self.cache_dir / "fonts-noto-cjk_1%3a20230817+repack1-3_all.deb"
        cached.write_text("VALID-DEB\n", encoding="utf-8")
        groups_file = self.root / "multi3_groups.txt"
        pids_file = self.root / "multi3_pids.txt"
        ready_file = self.root / "multi3.ready"
        tmpdir = self.root / "multi3_tmp"
        tmpdir.mkdir()

        env = {
            "PATH": f"{self.bin_dir}{os.pathsep}{os.environ['PATH']}",
            "HOME": str(self.root),
            "TMPDIR": str(tmpdir),
            "CJK_FONTS_CACHE_DIR": str(self.cache_dir),
            "CJK_FONTS_APT_CONF_FILE": str(self.apt_conf),
            "CJK_FONTS_APT_MIRRORS_FILE": str(self.apt_mirrors),
            "CJK_FONTS_APT_SOURCES_FILE": str(self.apt_sources),
            "CJK_FONTS_APT_LEGACY_SOURCES_FILE": str(self.apt_legacy_sources),
            "CJK_FONTS_FALLBACK_MIRROR": FALLBACK_MIRROR,
            "CJK_FONTS_TOTAL_TIMEOUT": "10",
            "CJK_FONTS_DPKG_TIMEOUT": "10",
            "CJK_FONTS_KILL_CMD": str(self.bin_dir / "fake-mixed-kill"),
            "CJK_FONTS_SUDO_KILL_CMD": self.real_kill,
            "FAKE_CALL_LOG": str(self.call_log),
            "FAKE_SUDO_WRAP": "1",
            "FAKE_SUDO_TERM_SLEEP": "0.33",
            "FAKE_SUDO_KILL_SLEEP": "0.10",
            "FAKE_MIXED_GROUPS_FILE": str(groups_file),
            "FAKE_DPKG_MULTI_MIXED_GROUPS_FILE": str(groups_file),
            "FAKE_DPKG_MULTI_MIXED_PIDS_FILE": str(pids_file),
            "FAKE_DPKG_EXTRA_MIXED_GROUPS": "2",
            "FAKE_DPKG_READY_FILE": str(ready_file),
            "FAKE_DPKG_EXIT_FIRST_ON_TERM": "1",
            "FAKE_DPKG_SLEEP": "30",
        }

        proc = subprocess.Popen(
            ["bash", str(SCRIPT)],
            env=env,
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            text=True,
            start_new_session=True,
        )
        try:
            wait_until = time.monotonic() + 5.0
            while not ready_file.exists() and time.monotonic() < wait_until:
                time.sleep(0.02)
            self.assertTrue(ready_file.exists(), "fake dpkg with 3 mixed groups never started")

            t_sig = time.monotonic()
            proc.send_signal(signal.SIGTERM)
            stdout, stderr = proc.communicate(timeout=5)
            elapsed_after_sig = time.monotonic() - t_sig

            self.assertEqual(proc.returncode, 143, stdout + stderr)
            self.assertLess(
                elapsed_after_sig,
                1.5,
                f"3-group delayed sudo TERM cleanup took too long: {elapsed_after_sig:.2f}s",
            )
            rows = [
                tuple(int(tok) for tok in line.split())
                for line in pids_file.read_text(encoding="utf-8").splitlines()
                if line.strip()
            ]
            self.assertEqual(len(rows), 3, f"expected 3 mixed-privilege groups, got {rows}")
            calls = self._calls()
            for pgid, user_pid, root_pid in rows:
                self._assert_pid_dead(user_pid, f"group -{pgid} normal-user member")
                self._assert_pid_dead(root_pid, f"group -{pgid} simulated root member")
                self.assertTrue(
                    any(
                        c.startswith("sudo -n ") and "KILL" in c and f"-{pgid}" in c
                        for c in calls
                    ),
                    f"expected sudo KILL for group -{pgid}, got calls: {calls}",
                )
            self.assertEqual(
                list(tmpdir.iterdir()), [], f"leftover files: {list(tmpdir.iterdir())}"
            )
        finally:
            if proc.poll() is None:
                proc.kill()
                proc.wait(timeout=5)
            if pids_file.exists():
                for line in pids_file.read_text(encoding="utf-8").splitlines():
                    for tok in line.split()[1:]:
                        try:
                            os.kill(int(tok), signal.SIGKILL)
                        except (ValueError, ProcessLookupError):
                            pass

    def test_multi_group_over_budget_sudo_kill_reports_explicit_not_clean(self) -> None:
        cached = self.cache_dir / "fonts-noto-cjk_1%3a20230817+repack1-3_all.deb"
        cached.write_text("VALID-DEB\n", encoding="utf-8")
        groups_file = self.root / "multi3_ob_groups.txt"
        pids_file = self.root / "multi3_ob_pids.txt"
        ready_file = self.root / "multi3_ob.ready"
        tmpdir = self.root / "multi3_ob_tmp"
        tmpdir.mkdir()

        env = {
            "PATH": f"{self.bin_dir}{os.pathsep}{os.environ['PATH']}",
            "HOME": str(self.root),
            "TMPDIR": str(tmpdir),
            "CJK_FONTS_CACHE_DIR": str(self.cache_dir),
            "CJK_FONTS_APT_CONF_FILE": str(self.apt_conf),
            "CJK_FONTS_APT_MIRRORS_FILE": str(self.apt_mirrors),
            "CJK_FONTS_APT_SOURCES_FILE": str(self.apt_sources),
            "CJK_FONTS_APT_LEGACY_SOURCES_FILE": str(self.apt_legacy_sources),
            "CJK_FONTS_FALLBACK_MIRROR": FALLBACK_MIRROR,
            "CJK_FONTS_TOTAL_TIMEOUT": "10",
            "CJK_FONTS_DPKG_TIMEOUT": "10",
            "CJK_FONTS_KILL_CMD": str(self.bin_dir / "fake-mixed-kill"),
            "CJK_FONTS_SUDO_KILL_CMD": self.real_kill,
            "FAKE_CALL_LOG": str(self.call_log),
            "FAKE_SUDO_WRAP": "1",
            "FAKE_SUDO_TERM_SLEEP": "0.33",
            "FAKE_SUDO_KILL_SLEEP": "3",
            "FAKE_MIXED_GROUPS_FILE": str(groups_file),
            "FAKE_DPKG_MULTI_MIXED_GROUPS_FILE": str(groups_file),
            "FAKE_DPKG_MULTI_MIXED_PIDS_FILE": str(pids_file),
            "FAKE_DPKG_EXTRA_MIXED_GROUPS": "2",
            "FAKE_DPKG_READY_FILE": str(ready_file),
            "FAKE_DPKG_EXIT_FIRST_ON_TERM": "1",
            "FAKE_DPKG_SLEEP": "30",
        }

        proc = subprocess.Popen(
            ["bash", str(SCRIPT)],
            env=env,
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            text=True,
            start_new_session=True,
        )
        try:
            wait_until = time.monotonic() + 5.0
            while not ready_file.exists() and time.monotonic() < wait_until:
                time.sleep(0.02)
            self.assertTrue(ready_file.exists(), "fake dpkg with 3 mixed groups never started")

            t_sig = time.monotonic()
            proc.send_signal(signal.SIGTERM)
            stdout, stderr = proc.communicate(timeout=5)
            elapsed_after_sig = time.monotonic() - t_sig

            self.assertEqual(
                proc.returncode,
                124,
                f"over-budget teardown must exit 124 (not clean 143): rc={proc.returncode} {stdout}{stderr}",
            )
            self.assertLess(
                elapsed_after_sig,
                1.5,
                f"over-budget 3-group teardown exceeded signal budget: {elapsed_after_sig:.2f}s",
            )
            calls = self._calls()
            self.assertTrue(
                any(c.startswith("sudo -n ") and "KILL" in c for c in calls),
                f"expected sudo KILL to be attempted despite delayed sudo TERM: {calls}",
            )
            self.assertIn("did not confirm complete cleanup", stdout)
            self.assertEqual(
                list(tmpdir.iterdir()), [], f"leftover files: {list(tmpdir.iterdir())}"
            )
        finally:
            if proc.poll() is None:
                proc.kill()
                proc.wait(timeout=5)
            if pids_file.exists():
                for line in pids_file.read_text(encoding="utf-8").splitlines():
                    for tok in line.split()[1:]:
                        try:
                            os.kill(int(tok), signal.SIGKILL)
                        except (ValueError, ProcessLookupError):
                            pass

    def test_blocking_proc_scan_awk_during_post_watchdog_cleanup_stays_within_budget(
        self,
    ) -> None:
        cached = self.cache_dir / "fonts-noto-cjk_1%3a20230817+repack1-3_all.deb"
        cached.write_text("VALID-DEB\n", encoding="utf-8")
        desc_pid_file = self.root / "awk_block_desc.pid"
        awk_marker_file = self.root / "awk_block.marker"
        tmpdir = self.root / "awk_block_tmp"
        tmpdir.mkdir()

        try:
            done, elapsed = self._run_script(
                {
                    "TMPDIR": str(tmpdir),
                    "CJK_FONTS_TOTAL_TIMEOUT": "1",
                    "CJK_FONTS_DPKG_TIMEOUT": "10",
                    "CJK_FONTS_KILL_AFTER": "5",
                    "FAKE_DPKG_DESC_PID_FILE": str(desc_pid_file),
                    "FAKE_DPKG_EXIT_FIRST_ON_TERM": "1",
                    "FAKE_DPKG_SLEEP": "30",
                    "FAKE_AWK_BLOCK_PROC_SCAN": "1",
                    "FAKE_AWK_IGNORE_TERM": "1",
                    "FAKE_AWK_SLEEP": "3",
                    "FAKE_AWK_MARKER_FILE": str(awk_marker_file),
                }
            )
            self.assertNotEqual(done.returncode, 0, done.stdout + done.stderr)
            self.assertLess(
                elapsed,
                1.4,
                f"blocking /proc awk scan exceeded 1s overall budget: {elapsed:.2f}s",
            )
            self.assertTrue(
                awk_marker_file.exists(),
                "expected /proc scan awk path to be exercised during teardown",
            )
            self.assertTrue(desc_pid_file.exists(), "expected descendant pid file")
            desc_pid = int(desc_pid_file.read_text(encoding="utf-8").strip())
            self._assert_pid_dead(desc_pid, "orphan descendant after bounded /proc scan timeout")
            self.assertEqual(
                list(tmpdir.iterdir()),
                [],
                f"post-watchdog cleanup left files behind: {list(tmpdir.iterdir())}",
            )
        finally:
            if desc_pid_file.exists():
                pid = int(desc_pid_file.read_text(encoding="utf-8").strip())
                try:
                    os.kill(pid, signal.SIGKILL)
                except ProcessLookupError:
                    pass

    def test_mktemp_timeout_after_creating_directory_leaves_no_orphan_dir(self) -> None:
        tmpdir = self.root / "mktemp_orphan_tmp"
        tmpdir.mkdir()
        created_file = self.root / "mktemp_created.path"

        done, elapsed = self._run_script(
            {
                "TMPDIR": str(tmpdir),
                "CJK_FONTS_TOTAL_TIMEOUT": "1",
                "CJK_FONTS_IO_TIMEOUT": "10",
                "CJK_FONTS_KILL_AFTER": "5",
                "FAKE_MKTEMP_CREATE_THEN_HANG": "1",
                "FAKE_MKTEMP_IGNORE_TERM": "1",
                "FAKE_MKTEMP_SLEEP": "3",
                "FAKE_MKTEMP_CREATED_FILE": str(created_file),
            }
        )
        self.assertNotEqual(done.returncode, 0, done.stdout + done.stderr)
        self.assertLess(
            elapsed,
            1.5,
            f"mktemp hang after dir creation exceeded 1s budget: {elapsed:.2f}s",
        )
        self.assertTrue(
            created_file.exists(), "expected fake mktemp to create directory before hanging"
        )
        created_dir = Path(created_file.read_text(encoding="utf-8").strip())
        self.assertFalse(
            created_dir.exists(),
            f"mktemp-created directory leaked after timeout: {created_dir}",
        )
        self.assertEqual(
            list(tmpdir.iterdir()),
            [],
            f"mktemp timeout left files/directories behind: {list(tmpdir.iterdir())}",
        )

    def test_delayed_sudo_during_post_watchdog_cleanup_stays_within_budget(self) -> None:
        cached = self.cache_dir / "fonts-noto-cjk_1%3a20230817+repack1-3_all.deb"
        cached.write_text("VALID-DEB\n", encoding="utf-8")
        desc_pid_file = self.root / "delayed_sudo_desc.pid"

        try:
            done, elapsed = self._run_script(
                {
                    "CJK_FONTS_TOTAL_TIMEOUT": "1",
                    "CJK_FONTS_DPKG_TIMEOUT": "10",
                    "CJK_FONTS_KILL_AFTER": "5",
                    "CJK_FONTS_KILL_CMD": str(self.bin_dir / "fake-eperm-kill"),
                    "CJK_FONTS_SUDO_KILL_CMD": self.real_kill,
                    "FAKE_EPERM_DESC_PID_FILE": str(desc_pid_file),
                    "FAKE_DPKG_DESC_PID_FILE": str(desc_pid_file),
                    "FAKE_DPKG_EXIT_FIRST_ON_TERM": "1",
                    "FAKE_DPKG_SLEEP": "30",
                    "FAKE_SUDO_KILL_SLEEP": "3",
                }
            )
            self.assertNotEqual(done.returncode, 0, done.stdout + done.stderr)
            self.assertLess(
                elapsed,
                1.4,
                f"delayed sudo cleanup exceeded 1s overall budget: took {elapsed:.2f}s",
            )
        finally:
            if desc_pid_file.exists():
                pid = int(desc_pid_file.read_text(encoding="utf-8").strip())
                try:
                    os.kill(pid, signal.SIGKILL)
                except ProcessLookupError:
                    pass

    def test_zombie_descendant_does_not_spin_or_overshoot_budget(self) -> None:
        cached = self.cache_dir / "fonts-noto-cjk_1%3a20230817+repack1-3_all.deb"
        cached.write_text("VALID-DEB\n", encoding="utf-8")

        done, elapsed = self._run_script(
            {
                "CJK_FONTS_TOTAL_TIMEOUT": "1",
                "CJK_FONTS_DPKG_TIMEOUT": "10",
                "CJK_FONTS_KILL_AFTER": "5",
                "FAKE_DPKG_SPAWN_ZOMBIE": "1",
                "FAKE_DPKG_EXIT_FIRST_ON_TERM": "1",
                "FAKE_DPKG_SLEEP": "30",
                "FAKE_SUDO_KILL_SLEEP": "3",
            }
        )
        self.assertNotEqual(done.returncode, 0, done.stdout + done.stderr)
        self.assertLess(
            elapsed,
            1.3,
            f"zombie descendant triggered extra teardown wait: took {elapsed:.2f}s",
        )
        self.assertFalse(
            any(c.startswith("sudo -n ") for c in self._calls()),
            f"zombie descendant should not invoke sudo kill: {self._calls()}",
        )

    def test_entry_sigterm_between_fork_and_setsid_exits_fast_and_kills_launcher(self) -> None:
        cached = self.cache_dir / "fonts-noto-cjk_1%3a20230817+repack1-3_all.deb"
        cached.write_text("VALID-DEB\n", encoding="utf-8")
        setsid_pid_file = self.root / "held_setsid.pid"
        setsid_ready_file = self.root / "held_setsid.ready"
        tmpdir = self.root / "fork_setsid_tmp"
        tmpdir.mkdir()

        env = {
            "PATH": f"{self.bin_dir}{os.pathsep}{os.environ['PATH']}",
            "HOME": str(self.root),
            "TMPDIR": str(tmpdir),
            "CJK_FONTS_CACHE_DIR": str(self.cache_dir),
            "CJK_FONTS_APT_CONF_FILE": str(self.apt_conf),
            "CJK_FONTS_APT_MIRRORS_FILE": str(self.apt_mirrors),
            "CJK_FONTS_APT_SOURCES_FILE": str(self.apt_sources),
            "CJK_FONTS_APT_LEGACY_SOURCES_FILE": str(self.apt_legacy_sources),
            "CJK_FONTS_FALLBACK_MIRROR": FALLBACK_MIRROR,
            "CJK_FONTS_TOTAL_TIMEOUT": "10",
            "FAKE_CALL_LOG": str(self.call_log),
            "FAKE_SETSID_HOLD": "1",
            "FAKE_SETSID_IGNORE_TERM": "1",
            "FAKE_SETSID_PID_FILE": str(setsid_pid_file),
            "FAKE_SETSID_READY_FILE": str(setsid_ready_file),
        }

        proc = subprocess.Popen(
            ["bash", str(SCRIPT)],
            env=env,
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            text=True,
            start_new_session=True,
        )
        try:
            wait_until = time.monotonic() + 5.0
            while not setsid_ready_file.exists() and time.monotonic() < wait_until:
                time.sleep(0.02)
            self.assertTrue(setsid_ready_file.exists(), "fake setsid launcher never started")

            t_sig = time.monotonic()
            proc.send_signal(signal.SIGTERM)
            stdout, stderr = proc.communicate(timeout=5)
            elapsed_after_sig = time.monotonic() - t_sig
        finally:
            if proc.poll() is None:
                proc.kill()
                proc.wait(timeout=5)

        self.assertEqual(proc.returncode, 143, stdout + stderr)
        self.assertLess(
            elapsed_after_sig,
            0.8,
            f"entry SIGTERM between fork and setsid hung: took {elapsed_after_sig:.2f}s",
        )
        held_pid = int(setsid_pid_file.read_text(encoding="utf-8").strip())
        self._assert_pid_dead(held_pid, "pre-setsid launcher after entry SIGTERM")
        self.assertEqual(list(tmpdir.iterdir()), [], f"leftover tracking files: {list(tmpdir.iterdir())}")

    def test_tracking_file_rm_failure_returns_nonzero(self) -> None:
        cached = self.cache_dir / "fonts-noto-cjk_1%3a20230817+repack1-3_all.deb"
        cached.write_text("VALID-DEB\n", encoding="utf-8")
        tmpdir = self.root / "tracking_fail_tmp"
        tmpdir.mkdir()

        done, _ = self._run_script({"TMPDIR": str(tmpdir), "FAKE_RM_FAIL_TRACKING": "1"})
        self.assertNotEqual(
            done.returncode, 0, "expected failure when tracking file removal returns 1"
        )
        self.assertIn("Failed to remove tracking file", done.stdout)

    def test_timeout_and_entry_sigterm_clean_up_workdir_and_tracking_file(self) -> None:
        cached = self.cache_dir / "fonts-noto-cjk_1%3a20230817+repack1-3_all.deb"
        cached.write_text("VALID-DEB\n", encoding="utf-8")

        timeout_tmp = self.root / "timeout_cleanup_tmp"
        timeout_tmp.mkdir()
        done, elapsed = self._run_script(
            {
                "TMPDIR": str(timeout_tmp),
                "CJK_FONTS_TOTAL_TIMEOUT": "1",
                "CJK_FONTS_DPKG_TIMEOUT": "10",
                "FAKE_DPKG_SLEEP": "30",
            }
        )
        self.assertNotEqual(done.returncode, 0, done.stdout + done.stderr)
        self.assertLess(elapsed, 1.5)
        self.assertEqual(
            list(timeout_tmp.iterdir()),
            [],
            f"timeout left files/workdirs behind: {list(timeout_tmp.iterdir())}",
        )

        sigterm_tmp = self.root / "sigterm_cleanup_tmp"
        sigterm_tmp.mkdir()
        ready_file = self.root / "sigterm_cleanup.ready"
        env = {
            "PATH": f"{self.bin_dir}{os.pathsep}{os.environ['PATH']}",
            "HOME": str(self.root),
            "TMPDIR": str(sigterm_tmp),
            "CJK_FONTS_CACHE_DIR": str(self.cache_dir),
            "CJK_FONTS_APT_CONF_FILE": str(self.apt_conf),
            "CJK_FONTS_APT_MIRRORS_FILE": str(self.apt_mirrors),
            "CJK_FONTS_APT_SOURCES_FILE": str(self.apt_sources),
            "CJK_FONTS_APT_LEGACY_SOURCES_FILE": str(self.apt_legacy_sources),
            "CJK_FONTS_FALLBACK_MIRROR": FALLBACK_MIRROR,
            "CJK_FONTS_TOTAL_TIMEOUT": "10",
            "CJK_FONTS_DPKG_TIMEOUT": "10",
            "FAKE_CALL_LOG": str(self.call_log),
            "FAKE_DPKG_READY_FILE": str(ready_file),
            "FAKE_DPKG_SLEEP": "30",
        }
        proc = subprocess.Popen(
            ["bash", str(SCRIPT)],
            env=env,
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            text=True,
            start_new_session=True,
        )
        try:
            wait_until = time.monotonic() + 5.0
            while not ready_file.exists() and time.monotonic() < wait_until:
                time.sleep(0.02)
            self.assertTrue(ready_file.exists(), "fake dpkg never started")
            proc.send_signal(signal.SIGTERM)
            stdout, stderr = proc.communicate(timeout=5)
        finally:
            if proc.poll() is None:
                proc.kill()
                proc.wait(timeout=5)

        self.assertEqual(proc.returncode, 143, stdout + stderr)
        self.assertEqual(
            list(sigterm_tmp.iterdir()),
            [],
            f"entry SIGTERM left files/workdirs behind: {list(sigterm_tmp.iterdir())}",
        )

    def test_overall_timeout_stops_before_exceeding_budget(self) -> None:
        done, elapsed = self._run_script(
            {
                "CJK_FONTS_TOTAL_TIMEOUT": "2",
                "CJK_FONTS_UPDATE_TIMEOUT": "2",
                "CJK_FONTS_DOWNLOAD_TIMEOUT": "2",
                "CJK_FONTS_FALLBACK_DOWNLOAD_TIMEOUT": "2",
                "FAKE_PRIMARY_UPDATE": "sleep1_ok",
                "FAKE_PRIMARY_DOWNLOAD": "sleep1_fail100",
                "FAKE_FALLBACK_UPDATE": "ok",
                "FAKE_FALLBACK_DOWNLOAD": "ok",
            }
        )
        self.assertNotEqual(done.returncode, 0)
        self.assertLess(elapsed, 4.0, f"expected overall deadline cutoff, took {elapsed:.2f}s")
        self.assertIn("exceeded overall time limit", done.stdout)
        # Budget expired after primary update (1s) + primary download (1s), so fallback apt-get update is not launched.
        self.assertEqual(
            [c for c in self._calls() if c.startswith("apt-get ")],
            [
                f"apt-get update mirror={DEFAULT_MIRROR}",
                f"apt-get download mirror={DEFAULT_MIRROR}",
            ],
        )

    def test_ci_workflow_font_cache_and_step_timeout_configuration(self) -> None:
        workflow = yaml.safe_load(CI_YML.read_text(encoding="utf-8"))
        for job_name in ("frontend-ui-shard", "frontend-ui-extended"):
            steps = workflow["jobs"][job_name]["steps"]
            restore_step = next(s for s in steps if s.get("id") == "cjk-font-cache")
            install_step = next(s for s in steps if s.get("id") == "install-cjk-fonts")
            save_step = next(
                s for s in steps if s.get("name") == "Save Noto CJK font archive cache"
            )

            self.assertIn("actions/cache/restore@", restore_step["uses"])
            self.assertIn("restore-keys", restore_step["with"])
            self.assertLessEqual(install_step["timeout-minutes"], 6)
            self.assertIn("CJK_FONTS_MATCHED_CACHE_KEY", install_step["env"])
            self.assertIn("actions/cache/save@", save_step["uses"])
            self.assertIn("cache_save_needed == 'true'", save_step["if"])
            self.assertIn("cache_key_suffix", save_step["with"]["key"])


if __name__ == "__main__":
    unittest.main()
