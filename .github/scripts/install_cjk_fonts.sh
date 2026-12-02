#!/usr/bin/env bash
set -euo pipefail

# Install Noto CJK fonts for Playwright Chinese text/screenshot assertions,
# preferring a cached .deb archive to avoid recurring 10-20 minute Ubuntu EC2
# mirror stalls across parallel frontend-ui shards.

deb_dir="${CJK_FONTS_CACHE_DIR:-$HOME/.cache/ci-fonts-noto-cjk}"
mkdir -p "$deb_dir"

tmp_dir=""
cleanup() {
  if [ -n "$tmp_dir" ] && [ -d "$tmp_dir" ]; then
    rm -rf "$tmp_dir"
  fi
}
trap cleanup EXIT

configure_apt_network() {
  printf 'Acquire::http::Timeout "30";\nAcquire::https::Timeout "30";\nAcquire::Retries "3";\nAcquire::ForceIPv4 "true";\n' \
    | sudo tee /etc/apt/apt.conf.d/99ci-network >/dev/null
}

deb=""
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
  fi
  return 1
}

download_deb() {
  local downloaded
  tmp_dir="$(mktemp -d)"

  configure_apt_network
  sudo apt-get update || return 1

  # Bound a trickling AWS EC2 Ubuntu mirror (observed at ~60 kB/s for 61 MB);
  # if it stalls, switch to official archive.ubuntu.com and retry once.
  if ! (cd "$tmp_dir" && timeout 120 apt-get download fonts-noto-cjk); then
    rm -f "$tmp_dir"/fonts-noto-cjk_*.deb
    echo "::warning::Default apt mirror was slow or failed for fonts-noto-cjk; retrying with http://archive.ubuntu.com/ubuntu/"
    if [ -f /etc/apt/apt-mirrors.txt ]; then
      printf 'http://archive.ubuntu.com/ubuntu/\n' | sudo tee /etc/apt/apt-mirrors.txt >/dev/null
    fi
    sudo apt-get update || return 1
    (cd "$tmp_dir" && timeout 180 apt-get download fonts-noto-cjk) || return 1
  fi

  downloaded="$(find "$tmp_dir" -maxdepth 1 -type f -name 'fonts-noto-cjk_*.deb' -print -quit)"
  if [ -n "$downloaded" ] && dpkg-deb --info "$downloaded" >/dev/null 2>&1; then
    rm -f "$deb_dir"/fonts-noto-cjk_*.deb
    mv "$downloaded" "$deb_dir/"
    locate_valid_deb
    return 0
  fi
  return 1
}

installed=0
if locate_valid_deb; then
  echo "Installing fonts-noto-cjk from cached archive: $deb"
  if sudo dpkg -i "$deb"; then
    installed=1
  else
    echo "::warning::dpkg -i failed for cached $deb; falling back to apt-get install"
    rm -f "$deb"
  fi
fi

if [ "$installed" -eq 0 ]; then
  if download_deb; then
    echo "Installing downloaded fonts-noto-cjk archive: $deb"
    if sudo dpkg -i "$deb"; then
      installed=1
    else
      echo "::warning::dpkg -i failed for downloaded $deb; falling back to apt-get install"
      rm -f "$deb"
    fi
  fi
fi

if [ "$installed" -eq 0 ]; then
  configure_apt_network
  sudo apt-get update
  sudo apt-get install -f -y --no-install-recommends fonts-noto-cjk
fi

fc-cache -f
zh_fonts="$(fc-list :lang=zh)"
if [ -z "$zh_fonts" ]; then
  echo '::error::fc-list :lang=zh returned no fonts'
  exit 1
fi
printf '%s\n' "$zh_fonts"
