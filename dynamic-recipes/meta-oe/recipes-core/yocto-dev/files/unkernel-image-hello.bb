SUMMARY = "BusyBox and Hello World: the smallest image to build in the guest"
LICENSE = "MIT"

inherit image

# As core-image-minimal, but without udev and without what is only recommended. hello is meta-skeleton's.
IMAGE_INSTALL = "base-files base-passwd busybox hello initscripts kw-distro sysvinit"
IMAGE_FEATURES = ""
IMAGE_LINGUAS = ""
NO_RECOMMENDATIONS = "1"
