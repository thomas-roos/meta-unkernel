# zstd for the machine's erofs root (the only compression unkernel's
# kernel reads: lz4 needs vmap, which its flat vmalloc has not).
PACKAGECONFIG[zstd] = "--with-libzstd,--without-libzstd,zstd"
PACKAGECONFIG:append = " zstd"

FILESEXTRAPATHS:prepend := "${THISDIR}/files:"
SRC_URI:append = " file://0001-erofs-utils-lib-zstd-no-overflow-on-32-bit-machines.patch"
