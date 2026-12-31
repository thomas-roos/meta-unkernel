# The programs of wasm32-packages-image, built by the multiconfig wasm32, in an aarch64
# image: the fragment wasm32-packages.

# Python and others find their files from where they are, so all of it can move here.
WASM32_DIR = "${prefix}/lib/wasm32"
WASM32_TAR = "${WASM32_TMPDIR}/deploy/images/unkernel-wasm32/wasm32-packages-image-unkernel-wasm32.rootfs.tar"

do_rootfs[mcdepends] += "mc::wasm32:wasm32-packages-image:do_image_complete"
ROOTFS_POSTPROCESS_COMMAND += "wasm32_packages"

wasm32_packages() {
    install -d ${IMAGE_ROOTFS}${WASM32_DIR} ${IMAGE_ROOTFS}${sysconfdir}/profile.d
    tar -xf ${WASM32_TAR} -C ${IMAGE_ROOTFS}${WASM32_DIR}
    echo 'PATH=${WASM32_DIR}/usr/sbin:${WASM32_DIR}/usr/bin:${WASM32_DIR}/sbin:${WASM32_DIR}/bin:$PATH' > ${IMAGE_ROOTFS}${sysconfdir}/profile.d/wasm32.sh
}
