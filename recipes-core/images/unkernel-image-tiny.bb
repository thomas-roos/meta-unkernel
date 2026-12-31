SUMMARY = "The smallest unkernel image: a static busybox in an initramfs"
DESCRIPTION = "For DISTRO = \"unkernel-tiny\": boots as the initramfs of its \
kernel, with no disk."
LICENSE = "MIT"

inherit image

IMAGE_INSTALL = "busybox unkernel-tiny-init"
IMAGE_FSTYPES = "cpio.gz"
IMAGE_FEATURES = ""
IMAGE_LINGUAS = ""
NO_RECOMMENDATIONS = "1"

# What only the package manager needed: update-alternatives and its records,
# with the flock (and through it the shared musl) it depends on.
ROOTFS_POSTUNINSTALL_COMMAND += "tiny_strip_rootfs"
tiny_strip_rootfs() {
	cd ${IMAGE_ROOTFS} || exit 1
	rm -rf usr/lib/opkg var run usr/bin/update-alternatives usr/bin/flock usr/bin/flock.util-linux \
		etc/busybox.links etc/init.d etc/default etc/timestamp etc/version
	# A static busybox, as every WebAssembly program is one, leaves nothing that needs the C library.
	if ! readelf -l bin/busybox 2>/dev/null | grep -q INTERP; then
		rm -f usr/lib/libc.so lib/ld-musl-* etc/ld-musl-*
	fi
}

python () {
    if d.getVar('DISTRO') != 'unkernel-tiny':
        raise bb.parse.SkipRecipe('needs DISTRO = "unkernel-tiny"')
}
