SUMMARY = "core-image-minimal with glimmer (display demo) and wasi-hello (WebAssembly)"
require recipes-core/images/core-image-minimal.bb

IMAGE_INSTALL += "glimmer wasi-hello"
