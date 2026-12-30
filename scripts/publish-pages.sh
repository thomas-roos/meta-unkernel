#!/bin/bash
# Publish the unkernel-web page and a built image to the gh-pages branch (GitHub Pages serves
# it with Range support, which the page needs to read the image lazily).
# Usage: scripts/publish-pages.sh <deploy dir> [image] [<deploy dir> <image> <name>]...
#   e.g. scripts/publish-pages.sh build/tmp/deploy/images/unkernel unkernel-image-demo
# Each further image gets a page of its own in the directory <name>, which the first one links to.
# PAGES_REMOTE: the repository to push to (default: this layer's origin).
set -euo pipefail
layer=$(cd "$(dirname "$0")/.." && pwd)
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT

# page <deploy dir> <image> <directory>
page() {
    local img=$2-unkernel.rootfs.erofs name
    mkdir -p "$3"
    cp -r "$1/unkernel-web/." "$3/"
    # Under a name with its content hash, which image.txt gives the page: the
    # page names its data disk after it and trusts its ranges by size alone.
    name=${img%.erofs}-$(sha256sum -b "$1/$img" | cut -c1-12).erofs
    if [ "$(stat -Lc %s "$1/$img")" -le $((64 << 20)) ]; then
        cp -L "$1/$img" "$3/$name"
    else
        # GitHub takes no file over 100 MB. The size is PART in the page.
        split -b 64M -d -a 2 "$1/$img" "$3/$name."
    fi
    (cd "$3" && ls "$name"*) > "$3/image.txt"
}

first=${2:-unkernel-image-demo}
page "$1" "$first" "$tmp"
shift $(($# < 2 ? $# : 2))
while [ $# -ge 3 ]; do
    page "$1" "$2" "$tmp/$3"
    sed -i "s|^</header>|  Another example: <a href=\"$3/\">$3</a>.\n&|" "$tmp/index.html"
    shift 3
done
touch "$tmp/.nojekyll"
# ponytail: one orphan commit, force-pushed; the image is never kept in history.
git -C "$tmp" init -q -b gh-pages
git -C "$tmp" add -A
git -C "$tmp" commit -q -m "Publish $first"
git -C "$tmp" push -f "${PAGES_REMOTE:-$(git -C "$layer" remote get-url origin)}" gh-pages
