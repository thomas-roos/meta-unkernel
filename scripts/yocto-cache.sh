#!/bin/bash
# Make the disk with which unkernel-image-yocto-dev builds an image without a network: the layers
# and the finished parts of the target, with their signatures. This PC builds them first.
# Usage: in the build environment of the configuration yocto-dev:
#   scripts/yocto-cache.sh <work directory> [target]
#   writes <work directory>/yocto-cache.erofs. The target is unkernel-image-hello, or another one
#   that the layers have, e.g. hello, a package with one C file.
set -euo pipefail
: "${BUILDDIR:?run this in the build environment (init-build-env)}"
layer=$(cd "$(dirname "$0")/.." && pwd)
mkdir -p "$1"
work=$(cd "$1" && pwd) target=${2:-unkernel-image-hello}
disk=$work/disk
hello=$layer/dynamic-recipes/meta-oe/recipes-core/yocto-dev/files/meta-hello
rm -rf "$disk"
mkdir -p "$disk/layers" "$disk/conf"

# What differs from the configuration here: no other images' packages, no test packages.
cat > "$disk/conf/disk.conf" <<'CONF'
DISTRO_FEATURES:remove = "ptest"
CONF
{
	cat "$disk/conf/disk.conf"
	echo "BBFILES += \"$hello/recipes-*/*/*.bb\""
	echo 'EXTRA_IMAGEDEPENDS:remove = "unkernel-web:do_deploy unkernel-web-vscode:do_deploy"'
	echo 'IMAGE_FSTYPES:forcevariable = "erofs"'
} > "$work/pc.conf"
cd "$BUILDDIR"
bitbake -R "$work/pc.conf" "$target" erofs-utils-native:do_addto_recipe_sysroot
bitbake -R "$work/pc.conf" -S lockedsigs "$target"
bitbake -R "$work/pc.conf" -g "$target"
python3 "$layer/scripts/yocto-cache.py" "$(bitbake-getvar --value SSTATE_DIR | tail -n 1)" "$disk" "$target"

oecore=$(bitbake-getvar --value COREBASE | tail -n 1)
cp -R "$oecore" "$disk/layers/openembedded-core"
cp -R "$(dirname "$(dirname "$(command -v bitbake)")")" "$disk/layers/bitbake"
# Only its recipes for OE-Core: the others need more layers.
mkdir "$disk/layers/meta-unkernel"
cp -R "$layer"/{classes,conf,recipes-*,site} "$disk/layers/meta-unkernel/"
rm -rf "$disk"/layers/*/.git
for name in bitbake openembedded-core; do
	for patch in "$layer/scripts/yocto-cache-patches/$name"-*.patch; do
		patch -d "$disk/layers/$name" -p1 --no-backup-if-mismatch < "$patch"
	done
done
echo "$target" > "$disk/target"
oe-run-native erofs-utils-native mkfs.erofs -L yocto-cache "$work/yocto-cache.erofs" "$disk" > /dev/null
rm -rf "$disk"
ls -l "$work/yocto-cache.erofs"
