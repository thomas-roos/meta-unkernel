#!/bin/bash
# Make the disk with which unkernel-image-yocto-dev builds core-image-minimal without a network:
# the layers of the LTS release, the finished parts that the build takes from the Yocto Project's
# sstate mirror, the hash equivalence database, and the uninative archive. About 2 GB.
# Usage: scripts/yocto-cache.sh <work directory> [target]
#   writes <work directory>/yocto-cache.erofs. SSTATE_DIR=<directory>: look there first.
# It needs what a Yocto build needs, and mkfs.erofs.
set -euo pipefail
layer=$(cd "$(dirname "$0")/.." && pwd)
mkdir -p "$1"
work=$(cd "$1" && pwd) target=${2:-core-image-minimal}
disk=$work/disk
mkdir -p "$disk/layers" "$work/build/conf"
get() { # DIR BRANCH URI
	[ -d "$disk/layers/$1" ] || git clone --depth 1 -b "$2" "$3" "$disk/layers/$1"
}
get bitbake 2.18 https://git.openembedded.org/bitbake
get openembedded-core wrynose https://git.openembedded.org/openembedded-core
get meta-yocto wrynose https://git.yoctoproject.org/meta-yocto

# The same pieces of this layer as in the image (recipe yocto-dev).
mkdir -p "$work/unkernel/recipes-core"
cp -R "$layer/conf" "$layer/classes" "$work/unkernel/"
cp -R "$layer/recipes-core/kw-distro" "$work/unkernel/recipes-core/"
cat > "$work/build/conf/bblayers.conf" <<CONF
LCONF_VERSION = "7"
BBPATH = "\${TOPDIR}:$work/unkernel"
BBFILES = "$work/unkernel/recipes-core/*/*.bb"
BBLAYERS = "$disk/layers/openembedded-core/meta $disk/layers/meta-yocto/meta-poky"
CONF
# As the build in the guest (yocto-build), but it only fetches: this host acts as an aarch64 one,
# whose programs it cannot run.
cat > "$work/build/conf/local.conf" <<CONF
MACHINE = "unkernel"
DISTRO = "poky"
CONF_VERSION = "2"
BB_SIGNATURE_HANDLER = "OEEquivHash"
BB_HASHSERVE = "auto"
BB_HASHSERVE_UPSTREAM = "wss://hashserv.yoctoproject.org/ws"
SSTATE_DIR = "$disk/sstate"
SSTATE_MIRRORS = "${SSTATE_DIR:+file://.* file://$SSTATE_DIR/PATH }file://.* http://sstate.yoctoproject.org/all/PATH;downloadfilename=PATH"
EXTRA_IMAGEDEPENDS:remove = "unkernel-web:do_deploy"
INHERIT += "rm_work"
INHERIT:remove = "uninative"
NATIVELSBSTRING = "universal"
BUILD_ARCH = "aarch64"
FAKEROOTCMD = "/usr/bin/env"
CONF
rm -rf "$disk/sstate" "$work/build/tmp"
(
	export BITBAKEDIR="$disk/layers/bitbake"
	cd "$disk/layers/openembedded-core"
	set +u
	. ./oe-init-build-env "$work/build" > /dev/null
	bitbake --setscene-only "$target"
	bitbake -m
)
python3 - "$work/build/cache/hashserv.db" "$disk/hashserv.db" <<'P'
import os, sqlite3, sys
if os.path.exists(sys.argv[2]):
    os.remove(sys.argv[2])
sqlite3.connect(sys.argv[1]).execute("VACUUM INTO ?", (sys.argv[2],))
P
# uninative of the release, for aarch64.
inc=$disk/layers/openembedded-core/meta/conf/distro/include/yocto-uninative.inc
version=$(sed -n 's/^UNINATIVE_VERSION = "\(.*\)"/\1/p' "$inc")
sum=$(sed -n 's/^UNINATIVE_CHECKSUM\[aarch64\] ?= "\(.*\)"/\1/p' "$inc")
file=aarch64-nativesdk-libc-$version.tar.xz
mkdir -p "$disk/downloads"
[ -e "$disk/downloads/$file" ] || curl -fL -o "$disk/downloads/$file" "https://downloads.yoctoproject.org/releases/uninative/$version/$file"
echo "$sum  $disk/downloads/$file" | sha256sum -c
# The links into SSTATE_DIR become files. Its content is compressed already.
rm -rf "$work/copy"
mkdir "$work/copy"
cp -a --reflink=auto "$disk/layers" "$disk/downloads" "$disk/hashserv.db" "$work/copy/"
cp -RL --reflink=auto "$disk/sstate" "$work/copy/"
rm -rf "$work"/copy/layers/*/.git
mkfs.erofs -L yocto-cache "$work/yocto-cache.erofs" "$work/copy" > /dev/null
rm -rf "$work/copy"
ls -l "$work/yocto-cache.erofs"
