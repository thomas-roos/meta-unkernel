SUMMARY = "musl for wasm32 programs in an unkernel guest"
DESCRIPTION = "The C library that Linux programs are compiled to WebAssembly \
with (wasm-linux.bbclass): musl with a wasm32 port, whose system calls go to \
the guest's kernel through unkernel's import modules. A static library and \
headers, for the build only."

# The same source and patches as the target's musl.
FILESEXTRAPATHS:prepend := "${THISDIR}/files:${COREBASE}/meta/recipes-core/musl/musl:"
require recipes-core/musl/musl_git.bb
SRC_URI += "file://0001-Add-a-wasm32-port-for-Linux-guests-of-unkernel.patch \
            file://wasm-asyncify-list.py \
"

PROVIDES = "${PN}"
PACKAGES = "${PN}"
DEPENDS = "linux-libc-headers zig-bin-native"

inherit nopackages

export ZIG_GLOBAL_CACHE_DIR = "${WORKDIR}/zig-cache"
export ZIG_LOCAL_CACHE_DIR = "${WORKDIR}/zig-cache"

do_configure() {
    unset CFLAGS CPPFLAGS CXXFLAGS LDFLAGS CROSS_COMPILE
    CC="zig cc -target wasm32-freestanding" AR="zig ar" RANLIB="zig ranlib" \
        CFLAGS="-O2 -mbulk-memory -Wno-everything" \
        ${S}/configure --target=wasm32 --disable-shared --with-malloc=oldmalloc \
        --prefix=${libdir}/musl-wasm
}

do_compile() {
    unset CFLAGS CPPFLAGS CXXFLAGS LDFLAGS CROSS_COMPILE
    oe_runmake
}

do_install() {
    unset CFLAGS CPPFLAGS CXXFLAGS LDFLAGS CROSS_COMPILE
    oe_runmake install-headers install-libs DESTDIR=${D}
    install -m 0644 ${UNPACKDIR}/wasm-asyncify-list.py ${D}${libdir}/musl-wasm/
    # The guest's kernel has arm64's ABI; only a long is shorter here.
    inc=${D}${libdir}/musl-wasm/include
    for d in asm asm-generic linux misc mtd rdma scsi sound video; do
        cp -R --no-preserve=ownership ${STAGING_INCDIR}/$d $inc/
    done
    # musl's 64 bit time would select the kernel's short struct input_event.
    sed -i 's/^#if (__BITS_PER_LONG != 32 || !defined(__USE_TIME_BITS64)) && !defined(__KERNEL__)$/#if 1/' $inc/linux/input.h
    grep -q '^#if 1$' $inc/linux/input.h || bbfatal "linux/input.h changed: check struct input_event"
    printf '%s\n' '#define __BITS_PER_LONG 32' '#include <asm-generic/bitsperlong.h>' > $inc/asm/bitsperlong.h
}
