#!/bin/bash
# Publish the unkernel-web page and a built image to the gh-pages branch (GitHub Pages serves
# it with Range support, which the page needs to read the image lazily).
# Usage: scripts/publish-pages.sh <deploy dir> [image]
#   e.g. scripts/publish-pages.sh build/tmp/deploy/images/unkernel core-image-minimal
set -euo pipefail
layer=$(cd "$(dirname "$0")/.." && pwd)
deploy=$1 img=${2:-core-image-minimal}-unkernel.rootfs.erofs
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
cp -r "$deploy/unkernel-web/." "$tmp/"
cp -L "$deploy/$img" "$tmp/core-image-minimal-unkernel.rootfs.erofs"
touch "$tmp/.nojekyll"
# ponytail: one orphan commit, force-pushed; the image is never kept in history.
git -C "$tmp" init -q -b gh-pages
git -C "$tmp" add -A
git -C "$tmp" commit -q -m "Publish $img"
git -C "$tmp" push -f "$(git -C "$layer" remote get-url origin)" gh-pages
