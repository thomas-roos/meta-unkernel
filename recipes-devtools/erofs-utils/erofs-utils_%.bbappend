# zstd for the machine's erofs root (the only compression unkernel's
# kernel reads: lz4 needs vmap, which its flat vmalloc has not).
PACKAGECONFIG[zstd] = "--with-libzstd,--without-libzstd,zstd"
PACKAGECONFIG:append:class-native = " zstd"
