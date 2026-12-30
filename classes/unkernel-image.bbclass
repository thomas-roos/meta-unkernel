# Added to every image for MACHINE = "unkernel" (IMAGE_CLASSES in the machine
# config), so core-image-minimal and friends boot under unkernel unchanged.

# unkernel's SDK and its console login run programs as "user", with
# passwordless sudo (kw-distro installs the sudoers drop-in), in the groups
# unkernel's kw layer gives the display, input and sound devices to.
inherit extrausers
# extrausers does not ask for useradd itself, and not every image has a package that does.
do_rootfs[depends] += "shadow-native:do_populate_sysroot"
# With --prefix useradd would take the build host's /etc/skel, hence -k.
EXTRA_USERS_PARAMS:append = " useradd -m -k ${IMAGE_ROOTFS}${sysconfdir}/skel -U -s /bin/sh -G video,input,audio user; usermod -p '' user;"

# /usr/lib/kw-image: an id that changes with every image, so unkernel knows
# when to reset a saved overlay.
ROOTFS_POSTPROCESS_COMMAND += "unkernel_image_id"
unkernel_image_id() {
	echo "${IMAGE_NAME}" > ${IMAGE_ROOTFS}${libdir}/kw-image
}
