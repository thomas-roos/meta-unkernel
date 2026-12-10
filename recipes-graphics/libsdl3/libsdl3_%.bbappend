# SDL's KMS backend on unkernel's virtio-gpu, whose primary plane takes only
# XRGB8888 (GZDoom in the gzdoom fragment).
FILESEXTRAPATHS:prepend := "${THISDIR}/files:"
SRC_URI += "file://0001-kmsdrm-skip-surface-formats-the-display-plane-can-t-scan-out.patch"
