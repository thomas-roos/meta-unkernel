SUMMARY = "Packages in WebAssembly for an aarch64 image"
DESCRIPTION = "WASM32_PACKAGES and what they need, as an archive that wasm32-packages.bbclass \
               unpacks in an image for machine unkernel. No system of its own."
LICENSE = "MIT"

inherit image

COMPATIBLE_MACHINE = "^unkernel-wasm32$"

WASM32_PACKAGES ?= ""
IMAGE_INSTALL = "${WASM32_PACKAGES}"
IMAGE_FEATURES = ""
IMAGE_FSTYPES = "tar"
# No user and no kernel.
IMAGE_CLASSES:remove = "unkernel-image"
EXTRA_IMAGEDEPENDS = ""

# Only programs, as the rest is there. BusyBox comes with packages that need a shell, and
# would take the place of all commands. Links to /usr have to lead to this directory's.
wasm32_programs_only() {
    find ${IMAGE_ROOTFS} -lname '*busybox*' -delete
    find ${IMAGE_ROOTFS} -name 'busybox*' ! -type d -delete
    find ${IMAGE_ROOTFS} -mindepth 1 -maxdepth 1 ! -name usr ! -name bin ! -name sbin ! -name lib -exec rm -rf {} +
    sysroot-relativelinks.py ${IMAGE_ROOTFS}
    # By this directory Python knows that it has moved. Its modules are in the program.
    for dir in ${IMAGE_ROOTFS}${libdir}/python3.*; do
        [ ! -d $dir ] || mkdir -p $dir/lib-dynload
    done
}
# After those of ROOTFS_POSTPROCESS_COMMAND, which write to /etc.
IMAGE_PREPROCESS_COMMAND:append = " wasm32_programs_only"
