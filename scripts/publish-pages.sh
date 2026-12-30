#!/bin/bash
# Publish the unkernel-web page and a built image to the gh-pages branch (GitHub Pages serves
# it with Range support, which the page needs to read the image lazily).
# Usage: scripts/publish-pages.sh <deploy dir> [image] [<deploy dir> <image> <name>]...
#   e.g. scripts/publish-pages.sh build/tmp/deploy/images/unkernel unkernel-image-demo
# Each further image gets a page of its own in the directory <name>, which the first one links to.
# PAGES_DISK: a disk for the last of them, as scripts/yocto-cache.sh makes one.
# PAGES_LINKS: HTML for the end of the first page's header, for examples that are elsewhere.
# PAGES_REMOTE: the repository to push to (default: this layer's origin).
set -euo pipefail
layer=$(cd "$(dirname "$0")/.." && pwd)
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT

# page <deploy dir> <image> <directory>
page() {
    # A deploy directory is named after its MACHINE.
    local img=$2-$(basename "$1").rootfs.erofs name d
    mkdir -p "$3"
    cp -r "$1/unkernel-web/." "$3/"
    # The kernel and the SDK (about 19 MB) once for all pages: GitHub Pages takes 1 GB.
    for d in unkernel xterm; do
        if [ "$3" != "$tmp" ] && diff -rq "$tmp/$d" "$3/$d" > /dev/null; then
            rm -r "${3:?}/$d"
            sed -i "s|\"\(\./\)\?$d/|\"../$d/|" "$3/index.html"
        fi
    done
    # Under a name with its content hash, which image.txt gives the page: the
    # page names its data disk after it and trusts its ranges by size alone.
    name=${img%.erofs}-$(sha256sum -b "$1/$img" | cut -c1-12).erofs
    put "$1/$img" "$3" "$name" image.txt
}

# put <file> <directory> <name> <list>: the file, or its parts, and a list of them
put() {
    if [ "$(stat -Lc %s "$1")" -le $((64 << 20)) ]; then
        cp -L "$1" "$2/$3"
    else
        # GitHub takes no file over 100 MB. The size is PART in the page.
        split -b 64M -d -a 2 "$1" "$2/$3."
    fi
    (cd "$2" && ls "$3"*) > "$2/$4"
}

first=${2:-unkernel-image-demo}
page "$1" "$first" "$tmp"
shift $(($# < 2 ? $# : 2))
last=$tmp
while [ $# -ge 3 ]; do
    page "$1" "$2" "$tmp/$3"
    last=$tmp/$3
    sed -i "s|^</header>|  Another example: <a href=\"$3/\">$3</a>.\n&|" "$tmp/index.html"
    shift 3
done
if [ -n "${PAGES_LINKS:-}" ]; then
    awk '/^<\/header>/ { print "  " ENVIRON["PAGES_LINKS"] } 1' "$tmp/index.html" > "$tmp/new"
    mv "$tmp/new" "$tmp/index.html"
fi
if [ -n "${PAGES_DISK:-}" ]; then
    put "$PAGES_DISK" "$last" "disk-$(sha256sum -b "$PAGES_DISK" | cut -c1-12).erofs" disk.txt
fi
touch "$tmp/.nojekyll"
# ponytail: one orphan commit, force-pushed; the image is never kept in history.
git -C "$tmp" init -q -b gh-pages
git -C "$tmp" add -A
git -C "$tmp" commit -q -m "Publish $first"
git -C "$tmp" push -f "${PAGES_REMOTE:-$(git -C "$layer" remote get-url origin)}" gh-pages
