SUMMARY = "core-image-minimal that can build Yocto images itself, in the browser"
DESCRIPTION = "The host tools that OE-Core asks for, and yocto-build, which builds \
               core-image-minimal of the LTS release, nearly all of it from the Yocto Project's \
               sstate mirror. User space is aarch64: that mirror has native tools only for \
               aarch64 and x86_64 build hosts."
LICENSE = "MIT"

require recipes-core/images/core-image-minimal.bb

IMAGE_INSTALL += "yocto-dev"
# BitBake runs only with the locale en_US.UTF-8.
IMAGE_LINGUAS = "en-us"
