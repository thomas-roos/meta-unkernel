#!/bin/bash
# Publish the unkernel-web page and a built image to the gh-pages branch (GitHub Pages serves
# it with Range support, which the page needs to read the image lazily).
# Usage: scripts/publish-pages.sh <deploy dir> [image]
#   e.g. scripts/publish-pages.sh build/tmp/deploy/images/unkernel unkernel-image-demo
# PAGES_REMOTE: the repository to push to (default: this layer's origin).
set -euo pipefail
layer=$(cd "$(dirname "$0")/.." && pwd)
deploy=$1 img=${2:-unkernel-image-demo}-unkernel.rootfs.erofs
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
cp -r "$deploy/unkernel-web/." "$tmp/"
# Under a name with its content hash, which image.txt gives the page: the
# page names its data disk after it and trusts its ranges by size alone.
name=${img%.erofs}-$(sha256sum -b "$deploy/$img" | cut -c1-12).erofs
cp -L "$deploy/$img" "$tmp/$name"
echo "$name" > "$tmp/image.txt"
touch "$tmp/.nojekyll"
# ponytail: one orphan commit, force-pushed; the image is never kept in history.
git -C "$tmp" init -q -b gh-pages
git -C "$tmp" add -A
git -C "$tmp" commit -q -m "Publish $img"
git -C "$tmp" push -f "${PAGES_REMOTE:-$(git -C "$layer" remote get-url origin)}" gh-pages
