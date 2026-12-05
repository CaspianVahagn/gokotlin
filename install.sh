#!/bin/sh
# Installs the native `gokt` launcher from a GitHub release of gokotlin (P-86).
#
#   curl -fsSL https://raw.githubusercontent.com/CaspianVahagn/gokotlin/master/install.sh | sh
#   curl -fsSL https://raw.githubusercontent.com/CaspianVahagn/gokotlin/master/install.sh | sh -s -- v0.2.0-alpha.4
#
# Without a version argument (or GOKT_VERSION) it takes the newest release, a pre-release included.
# The binary is checked against the release's SHA256SUMS before it is installed.
# Target directory: GOKT_INSTALL_DIR, default ~/.local/bin. Linux and macOS, amd64 and arm64.
# On Windows download gokt-<version>-windows-amd64.exe from the release, or run `go install github.com/CaspianVahagn/gokotlin/gokt@latest`.
# gokt needs Go 1.26 or newer on PATH; it downloads JDK 25 and the compiler on the first build.
set -eu

repo=CaspianVahagn/gokotlin
version=${1:-${GOKT_VERSION:-}}
dir=${GOKT_INSTALL_DIR:-$HOME/.local/bin}

say() { printf 'gokt-install: %s\n' "$*"; }
die() { printf 'gokt-install: %s\n' "$*" >&2; exit 1; }
need() { command -v "$1" >/dev/null 2>&1 || die "$1 is needed"; }
need curl
need uname

case $(uname -s) in
  Linux) os=linux ;;
  Darwin) os=darwin ;;
  *) die "unsupported OS $(uname -s): download the binary from https://github.com/$repo/releases or run: go install github.com/$repo/gokt@latest" ;;
esac
case $(uname -m) in
  x86_64 | amd64) arch=amd64 ;;
  aarch64 | arm64) arch=arm64 ;;
  *) die "unsupported architecture $(uname -m): run go install github.com/$repo/gokt@latest" ;;
esac

if [ -z "$version" ]; then
  # /releases/latest skips pre-releases; the list is newest first and includes them
  version=$(curl -fsSL "https://api.github.com/repos/$repo/releases?per_page=1" | sed -n 's/.*"tag_name": *"\([^"]*\)".*/\1/p' | head -n 1)
  [ -n "$version" ] || die "cannot find the newest release of $repo (GitHub API rate limit?); pass a version: sh -s -- vX.Y.Z"
fi
case $version in v*) ;; *) version=v$version ;; esac

asset=gokt-$version-$os-$arch
base=https://github.com/$repo/releases/download/$version
tmp=$(mktemp -d 2>/dev/null || mktemp -d -t gokt-install)
trap 'rm -rf "$tmp"' EXIT INT TERM

say "downloading $asset"
curl -fsSL -o "$tmp/$asset" "$base/$asset" || die "cannot download $base/$asset (is $version a release with a $os/$arch binary?)"
curl -fsSL -o "$tmp/SHA256SUMS" "$base/SHA256SUMS" || die "cannot download $base/SHA256SUMS"

want=$(awk -v f="$asset" '$2 == f || $2 == "*" f { print $1 }' "$tmp/SHA256SUMS")
[ -n "$want" ] || die "SHA256SUMS of $version has no entry for $asset"
if command -v sha256sum >/dev/null 2>&1; then
  got=$(sha256sum "$tmp/$asset" | awk '{ print $1 }')
elif command -v shasum >/dev/null 2>&1; then
  got=$(shasum -a 256 "$tmp/$asset" | awk '{ print $1 }')
else
  die "sha256sum or shasum is needed to verify the download"
fi
[ "$got" = "$want" ] || die "checksum mismatch for $asset: expected $want, got $got"

mkdir -p "$dir"
chmod 0755 "$tmp/$asset"
mv -f "$tmp/$asset" "$dir/gokt"
say "installed $("$dir/gokt" --version) to $dir/gokt"

case ":$PATH:" in
  *":$dir:"*) ;;
  *) say "$dir is not on PATH; add it, e.g.: echo 'export PATH=\"$dir:\$PATH\"' >> ~/.profile" ;;
esac
if command -v go >/dev/null 2>&1; then
  say "found $(go version | awk '{ print $3 }')"
else
  say "Go is not on PATH: gokt needs Go 1.26 or newer (https://go.dev/dl/)"
fi
say "next: gokt init demo && cd demo && gokt run"
