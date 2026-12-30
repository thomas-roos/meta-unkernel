SUMMARY = "VS Code in the page of unkernel-web, for the guest's files and terminals"
DESCRIPTION = "The web workbench of VS Code runs in the browser itself, not in the guest: only \
               static files, taken from code-server's release (the open source build of VS Code with \
               everything for the web). The extension in files/guest gives it the guest's files and terminals, \
               through the page of unkernel-web. Deployed to ${DEPLOY_DIR_IMAGE}/unkernel-web/vscode, where \
               that page finds it."
HOMEPAGE = "https://github.com/coder/code-server"
LICENSE = "MIT"
LIC_FILES_CHKSUM = "file://LICENSE;md5=bc4191f569fa729883297d2e7c9f8973"

# The parts used are the same in the archives of all architectures.
SRC_URI = "${GITHUB_BASE_URI}/download/v${PV}/code-server-${PV}-linux-amd64.tar.gz \
           file://guest \
           file://index.html \
           "
SRC_URI[sha256sum] = "91df6a8166151ff511b353a9e6b55eb07ac510c72f22d1ec2b6283e97a3bdd1a"
GITHUB_BASE_URI = "https://github.com/coder/code-server/releases"

S = "${UNPACKDIR}/code-server-${PV}-linux-amd64"

inherit deploy github-releases nopackages
# Only files for the browser: nothing here is for the build host or the machine.
INHIBIT_DEFAULT_DEPS = True

do_configure[noexec] = True

# code-server's workbench always wants its server, for the extensions and the user's settings.
# Without these two places it is VS Code for the web again: extensions run in the browser, and
# the settings are in the browser's storage.
do_compile() {
    sed -e 's/remoteAuthority:location\.host/remoteAuthority:void 0/' \
        -e 's/L\.file(this\.userDataPath)\.with({scheme:se\.vscodeRemote}),"User"/L.file("\/").with({scheme:"vscode-userdata"}),"User"/' \
        ${S}/lib/vscode/out/vs/code/browser/workbench/workbench.js > ${B}/workbench.js
    if grep -q 'remoteAuthority:location\.host' ${B}/workbench.js || ! grep -q '"vscode-userdata"}),"User"' ${B}/workbench.js; then
        bbfatal "The workbench has changed: see the two places in do_compile"
    fi
}

# What of node_modules the workbench loads. Without jschardet (LGPL) it does not guess encodings.
VSCODE_MODULES = "@vscode/iconv-lite-umd @vscode/tree-sitter-wasm @xterm katex vscode-oniguruma vscode-textmate"

do_deploy() {
    d=${DEPLOYDIR}/unkernel-web/vscode
    v=${S}/lib/vscode
    install -d $d/out/vs/code/browser $d/extensions
    cp -R ${UNPACKDIR}/index.html ${UNPACKDIR}/guest $d/
    install -m 0644 ${S}/LICENSE ${S}/ThirdPartyNotices.txt $d/
    cp -R $v/out/nls.messages.js $v/out/media $d/out/
    for m in base editor platform workbench; do
        cp -R $v/out/vs/$m $d/out/vs/
    done
    cp -R $v/out/vs/code/browser/workbench $d/out/vs/code/browser/
    rm $d/out/vs/code/browser/workbench/workbench.html
    install -m 0644 ${B}/workbench.js $d/out/vs/code/browser/workbench/
    for m in ${VSCODE_MODULES}; do
        install -d "$d/node_modules/$(dirname $m)"
        cp -RL $v/node_modules/$m $d/node_modules/$m
    done
    # Languages and themes. The extensions with a program are built for Node only (dist/).
    for e in $v/extensions/*/; do
        e=$(basename $e)
        case $e in
        copilot|microsoft-authentication|ms-vscode.*|node_modules) ;;
        *) cp -R $v/extensions/$e $d/extensions/; rm -rf $d/extensions/$e/dist $d/extensions/$e/node_modules ;;
        esac
    done
    find $d -name '*.map' -delete
}
addtask deploy after do_compile before do_build
