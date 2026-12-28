# WebAssembly with a memory of 32 bits, as programs of Linux: musl, static, no threads.
DEFAULTTUNE ?= "wasm32"

TUNEVALID[wasm32] = "WebAssembly, 32 bits"
AVAILTUNES += "wasm32"
TUNE_FEATURES:tune-wasm32 = "wasm32"
PACKAGE_EXTRA_ARCHS:tune-wasm32 = "wasm32"
TUNE_ARCH = "wasm32"
TUNE_PKGARCH = "wasm32"

TCLIBC = "musl"
# gcc has no WebAssembly. OE-Core's clang has, once LLVM is built with it.
PREFERRED_TOOLCHAIN_TARGET = "clang"
LLVM_TARGETS_TO_BUILD = "X86;AArch64;WebAssembly"
INHERIT += "wasm32-arch"

# libseccomp is not ported, and there is no qemu-wasm32 to run a program of the target with.
DISTRO_FEATURES_OPTED_OUT:append = " seccomp"
MACHINE_FEATURES_OPTED_OUT:append = " qemu-usermode"
