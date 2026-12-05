#!/usr/bin/env bash
# Install the prebuilt wasm-pack release binary (x86_64 Linux) instead of
# compiling it with `cargo install`. Used by CI (.github/actions/setup) and by
# scripts/vercel-build.sh. Bump VERSION and SHA256 together.
#
#   scripts/install-wasm-pack.sh [bin-dir]     (default: ~/.local/bin)
set -euo pipefail

VERSION=0.14.0
SHA256=278a8d668085821f4d1a637bd864f1713f872b0ae3a118c77562a308c0abfe8d
NAME="wasm-pack-v${VERSION}-x86_64-unknown-linux-musl"
URL="https://github.com/wasm-bindgen/wasm-pack/releases/download/v${VERSION}/${NAME}.tar.gz"
BIN_DIR="${1:-$HOME/.local/bin}"

if command -v wasm-pack >/dev/null 2>&1 \
   && wasm-pack --version 2>/dev/null | grep -q "wasm-pack ${VERSION}$"; then
  echo "wasm-pack ${VERSION} already installed"
  exit 0
fi

tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
curl -fsSL "$URL" -o "$tmp/wasm-pack.tar.gz"
echo "${SHA256}  $tmp/wasm-pack.tar.gz" | sha256sum -c -
tar xzf "$tmp/wasm-pack.tar.gz" -C "$tmp"
mkdir -p "$BIN_DIR"
install -m 0755 "$tmp/${NAME}/wasm-pack" "$BIN_DIR/wasm-pack"
echo "installed wasm-pack ${VERSION} to $BIN_DIR"
