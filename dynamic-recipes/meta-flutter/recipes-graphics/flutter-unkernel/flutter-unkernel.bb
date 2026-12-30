SUMMARY = "Starts the Flutter gallery on unkernel's Weston"
DESCRIPTION = "flutter-gallery runs flutter-client with the gallery's bundle. The \
bundle has its own copy of the Flutter engine, which is not on the library path."
LICENSE = "MIT"
LIC_FILES_CHKSUM = "file://${COMMON_LICENSE_DIR}/MIT;md5=0835ade698e0bcf8506ecda2f7b4f302"

inherit allarch features_check
REQUIRED_DISTRO_FEATURES = "wayland"

GALLERY = "flutter-sdk-dev-integration-tests-flutter-gallery"

do_install() {
    install -d ${D}${bindir} ${D}${sysconfdir}/profile.d
    cat > ${D}${bindir}/flutter-gallery <<'SCRIPT'
#!/bin/sh
for b in ${datadir}/flutter/${GALLERY}/*/release; do
    LD_LIBRARY_PATH=$b/lib exec flutter-client --bundle="$b" "$@"
done
SCRIPT
    chmod 0755 ${D}${bindir}/flutter-gallery
    echo '[ ! -e /dev/dri/card0 ] || echo "Run flutter-gallery to start the Flutter gallery."' \
        > ${D}${sysconfdir}/profile.d/zz-flutter-unkernel.sh
}

RDEPENDS:${PN} = "${GALLERY} flutter-wayland-client weston-unkernel"
