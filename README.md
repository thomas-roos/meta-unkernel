# meta-unkernel

A Yocto Project layer that builds root images for
[unkernel](https://unkernel.dev). unkernel runs Linux compiled to WebAssembly,
in a browser or in Node.js. Its user space is plain aarch64, run by a JIT.

With `MACHINE = "unkernel"`, any image works as it is, `core-image-minimal`
included. The layer also builds unkernel's kernel itself (`linux-unkernel`)
and a web page that boots the image in the browser.

Try it: <https://thomas-roos.github.io/meta-unkernel/> (`unkernel-image-demo`
with GZDoom, 65 MB): run `gzdoom`.

![The page booting unkernel-image-demo to a shell in 8 s, then GZDoom at 1280x720](docs/images/boot.gif)

## Build

Everything is declared in `bitbake-setup.conf.json`: layers pinned by SHA
(Yocto master), fragments, no wrapper scripts, no containers.

```sh
# one-time: bitbake-setup from the pinned bitbake branch
git clone -q --depth 1 -b master https://git.openembedded.org/bitbake ~/git/bitbake

# create the build directory (fetches the pinned layers)
~/git/bitbake/bin/bitbake-setup --setting default top-dir-prefix ~/git/meta-unkernel-build \
  init --non-interactive --setup-dir-name unkernel bitbake-setup.conf.json unkernel machine/unkernel

cd ~/git/meta-unkernel-build/bitbake-builds/unkernel/build
. ./init-build-env
bitbake core-image-minimal          # root disk, kernel and web page
                                    # (long the first time: builds LLVM)
```

`unkernel-image-demo` is `core-image-minimal` plus `glimmer`, unkernel's
small game on the display (fbdev, evdev, ALSA): log in and run `glimmer`
(the login says so when there is a display).

The configuration `doom-demo` (`... bitbake-setup.conf.json doom-demo
machine/unkernel`) also puts Doom in every image: GZDoom (GPL) from
[meta-doom](https://github.com/thomas-roos/meta-doom) (with meta-oe), with
Freedoom Phase 1 as its game data (BSD; no commercial WAD). It renders with
GLES through Mesa's virgl driver on unkernel's virtio-gpu, whose renderer runs
on the page's WebGL2, at the display's resolution (fragment `unkernel/gzdoom`:
Mesa with virgl only, no LLVM; GZDoom's SDL2 through sdl2-compat on SDL3, on
KMS, with a patch that makes SDL scan out in a format the display plane
takes). Boot with the page's GL option and run `gzdoom`. The GitHub Pages
image is `unkernel-image-demo` from this configuration (65 MB).

The configuration `tiny` (`... bitbake-setup.conf.json tiny machine/unkernel`)
is the other end: `bitbake unkernel-image-tiny` with `DISTRO =
"unkernel-tiny"`. See [Tiny](#tiny).

Results in `tmp/deploy/images/unkernel/`:

- `<image>-unkernel.rootfs.erofs`: the root disk (erofs with zstd), also as
  `.ext4`;
- `unkernel-kernel/unkernel.wasm`: the kernel, bundled with unkernel's base
  initramfs, built from the same tree (also `vmlinux.wasm`,
  `vmlinux32.wasm`, `.config`);
- `unkernel-web/`: the browser page (see below).

The configuration enables the fragments `machine/unkernel` (`MACHINE`),
`distro/poky-altcfg` (`DISTRO`, systemd), `oe-core/yocto/sstate-mirror-cdn`,
and `oe-core/yocto/root-login-with-empty-password` (development images only).
Change them with `bitbake-config-build` in the build directory, e.g.
`bitbake-config-build disable-fragment ...`.

## Boot

```sh
npx unkernel tmp/deploy/images/unkernel/unkernel-kernel/unkernel.wasm --cpus $(nproc) \
  --distro tmp/deploy/images/unkernel/core-image-minimal-unkernel.rootfs.erofs
```

It needs Node.js 24 or newer (JSPI); the build has one in
`tmp/sysroots-components/x86_64/nodejs-bin-native/usr/bin`. `--cpus N`
(capped at 16) runs the SMP build of the kernel, which `unkernel.wasm` carries as
a patch (`UNKERNEL_SMP = "0"` in the recipe leaves it out); without it, one
CPU. Without the kernel argument, unkernel uses its released kernel. You
get unkernel's console login (`kwbox tty login`) as `user`, with passwordless
sudo (`sudo -i` for root). `root` with an empty password works for other
logins (e.g. ssh).

### Keeping changes

The image itself is never written: unkernel mounts it read-only and puts an
overlay on top as `/`. Without a data disk, changes live in memory and are
gone at exit. With one, the overlay's upper directory is
`/data/distros/yocto` on the data disk (an ext4 file system labelled
`kwdata`, mounted at `/data`), so changes survive reboots:

```sh
npx unkernel ... --data unkernel-data.img   # created sparse (4 GiB) on first use
```

The data disk belongs to the image it was used with. After a rebuild, the
old upper directory still shadows any files it changed, so delete the file
(or `/data/distros/yocto` in the guest) to start clean. `--snapshot` keeps the
data disk's writes in memory.

### In the browser

![GZDoom with Freedoom at 1280x720, in GL on the page's WebGL2, above the terminal](docs/images/gzdoom.png)

Every image build also deploys `unkernel-web`: unkernel's browser SDK (built
from unkernel's tree at `UNKERNEL_SRCREV`; its build tools come from
`files/npm-shrinkwrap.json`, its GL renderer and Vulkan translator from the
0.3.0 npm release) with this layer's kernel, xterm.js and a page that boots
the image.
Serve the deploy directory with HTTP Range support and open the page:

```sh
scripts/serve.py tmp/deploy/images/unkernel   # Python 3 with Range support; python's http.server has none
# http://127.0.0.1:8080/unkernel-web/?image=../core-image-minimal-unkernel.rootfs.erofs
```

`--public` also puts it on a public https URL through
[tunnelmole](https://tunnelmole.com) (needs `npx`), behind a password (user
`unkernel`; `--password`, else a random one it prints). The free URL
changes on every start and contains your public IP address, and booting is
slower: every read of the image is a round trip through the tunnel (about
80 s to a shell, against 8 s locally).

Before it boots, the page asks for:

- **CPUs**: all host threads by default (up to 16, the kernel's `NR_CPUS`).
  More than one needs a cross-origin isolated page: `coi-serviceworker`,
  deployed with it, provides that on any static server (the page reloads
  once); without it, one CPU.
- **Keep changes in this browser** (on by default): the data disk lives in
  the browser's IndexedDB, so changes to `/` survive a reload. Only one tab
  owns it; other tabs get a memory copy. The disk belongs to the page and the
  image's URL: a newly published image (its file name has its hash) starts
  from an empty disk, and the old one is deleted. Served from the deploy
  directory, the image keeps its name across builds: tick the next box after
  a rebuild.
- **Start from an empty disk**: forget the saved changes.
- **Display**: the screen a program gets when it opens `/dev/fb0` (with the
  keyboard and a pointer as evdev devices): 1280x720, 640x480, the window's
  size, or none. It shows above the terminal while a program has it open;
  the program may set its own size. `unkernel-image-demo` (below) has one.
- **GL** (on by default): a virtio-gpu (`/dev/dri/card0`) with 3D, rendered
  on the page's WebGL2 (`virgl.wasm` loads on the guest's first GL use). A
  KMS client's frames (GZDoom, kmscube) show on the display.
- **Share a folder...**: mount a folder of your machine in the guest, at
  `/mnt/host` unless you change the path. See below.
- **Network**: the Wisp server that carries the guest's TCP (no UDP, no
  ICMP); empty for none. See below.

**Boot** starts the machine. Then **Reboot** boots it again with the form's
options, keeping the disk, and **Reset** does so from an empty disk.

URL parameters preset the form: `?cpus=N`, `?persist=0`, `?reset=1`,
`?display=WxH|window|0`, `?gpu=0`, `?wisp=<url>` (`?net=0` for none);
`?boot=1` boots at once.

#### Network

The guest's TCP connections go over a WebSocket to a
[Wisp](https://github.com/MercuryWorkshop/wisp-protocol) server, which opens
them from its own machine (no UDP, no ICMP). The Network field takes its URL:

- `wss://wisp.pi0.io:6680/` (the default): unkernel's public server. It
  serves pages on localhost and unkernel.dev only; on other sites, such as
  GitHub Pages, the page says the server refused it. `UNKERNEL_WEB_WISP` in
  `local.conf` sets another default (your Worker, below), or none with "".
- `ws://127.0.0.1:6001/`: `scripts/wisp-server.py` on your machine (Python 3,
  nothing to install). The guest's traffic leaves from your machine, and it
  cannot reach private, LAN or loopback addresses. Allow the page's origin:

  ```sh
  scripts/wisp-server.py --origin https://<user>.github.io
  ```

  Chrome asks once to let the site reach your local network.
- `wss://<worker>.<account>.workers.dev/`: `scripts/wisp-worker.js` as a
  Cloudflare Worker, for a browser on any device and no machine of yours.
  In Cloudflare's dashboard, create a Worker, replace its code with the file
  and deploy, then set a variable `ORIGINS` to the page's origin (e.g.
  `https://<user>.github.io`). Workers cannot connect to sites hosted on
  Cloudflare (the guest sees a reset), and the free plan has a daily request
  limit.

#### Sharing a folder

The folder picker is the File System Access API, so this works in Chrome
and Edge only (the button is hidden elsewhere); the browser asks you to
allow access. The page serves the folder to the guest over unkernel's 9p
mounts: guest reads and writes reach the folder directly, nothing is
uploaded anywhere.

- Tick **read-only** before picking the folder: it also decides whether the
  browser is asked for write access.
- Files show as owned by `user` (uid 1000). The API has no symlinks or
  permission bits.
- Renames work on files only; `mv` of a directory copies it.
- Each write makes the browser copy the file, so big files write slowly.
  Configs and logs are fine.

With the CLI, `--mount HOSTDIR:GUESTPATH[:ro]` does the same (repeatable,
no such limits).

`scripts/publish-pages.sh tmp/deploy/images/unkernel` puts the page and the
image on the `gh-pages` branch for GitHub Pages (`PAGES_REMOTE` sets the
repository, default the layer's `origin`). The image gets its content hash
in its name and `image.txt` names it; the page reads that, and checks the
image's ranges by size only (GitHub Pages' edge nodes serve one file with
ETags a second apart, unkernel#239).

## User space in WebAssembly

User space is aarch64 code on unkernel's JIT, but the guest also runs
`wasm32-wasi` programs, directly on the engine of the browser or Node.js. To
the guest they are ordinary processes. `wasi-hello` (in `unkernel-image-demo`)
is the first one built here, with Zig's clang and wasi-libc:

```sh
wasi-hello        # Hello from WebAssembly, on ID=...
```

The web page serves these programs; the CLI needs `--wasi`, without which they
exit with 126. WASI has no `fork()`, `exec()`, file `mmap()` or signal
handlers, and each file call is a round trip to the host. So it suits programs
that compute; init, shells and daemons stay aarch64. See
[unkernel's docs](https://unkernel.dev/sdk/wasi).

## Tiny

`DISTRO = "unkernel-tiny"` boots to a shell from about 1.3 MB of compressed
downloads:

| | gzipped |
|---|---|
| `unkernel-web/unkernel.wasm` | 758 kB |
| `unkernel-image-tiny-unkernel.rootfs.cpio.gz` | 379 kB |
| `unkernel-web/unkernel.mjs` | 101 kB |
| xterm.js | 70 kB |

- The image is an initramfs: one static busybox (musl) and
  `unkernel-tiny-init` (inittab, profile, the root user). No disk, overlay,
  `user`, sudo or kwbox, so the SDK's `exec()`, `spawn()` and mounts do not
  work in it.
- The kernel starts from `allnoconfig` plus `files/config/tiny.config`: no
  network, block devices, disk file systems, graphics or sound; one CPU, so the
  page needs no cross-origin isolation. No base initramfs is bundled
  (`UNKERNEL_BASE = "0"`).
- `unkernel-web-tiny` replaces `unkernel-web`: the part of the SDK that a
  terminal needs, and a page that boots the image. Any static server will do:

  ```sh
  cd tmp/deploy/images/unkernel && python3 -m http.server
  # http://127.0.0.1:8000/unkernel-web/
  ```

For an image of your own, `require recipes-core/images/unkernel-image-tiny.bb`
and add packages to `IMAGE_INSTALL`; a dynamically linked program brings the
shared musl with it. Scripts in `/etc/profile.d` run at the login.

## What the machine does

- Tune: cortexa57 (armv8-a with CRC). unkernel's JIT has no SVE, PAC, BTI or
  MTE. This tune shares its package architecture, and so its sstate, with
  qemuarm64.
- `virtual/kernel` is `linux-dummy`: the kernel is not in the image and has
  no modules. `linux-unkernel` builds it separately.
- Image: erofs (zstd) and ext4, labelled `kwroot`, the label unkernel looks
  for. No `udev-hwdb`: there is no hardware.
- `kw-distro`, pulled in for every image, adds:
  - the boot glue that starts unkernel's services (`/usr/lib/kw/rc`) and its
    console (`kwbox tty login` on hvc0): systemd units with systemd,
    inittab lines with sysvinit;
  - `/usr/lib/kw-distro`;
  - the sudoers entry for `user`.
- `EXTRA_IMAGEDEPENDS` deploys `unkernel-web` next to the image.
- The class `unkernel-image`, added to every image, creates `user` and writes
  `/usr/lib/kw-image`, an id that changes with every build.

The image must not contain kwbox or `/usr/lib/kw`; unkernel overlays its own.

## The kernel (`linux-unkernel`)

Linux 7.4 from kernel.org with unkernel's arch/wasm series, from its git
tree at `UNKERNEL_SRCREV` (`unkernel-src.inc`, a commit on unkernel's main;
`unkernel-web` builds the SDK from the same commit, since the kernel and the
SDK must match), configured with upstream's `kw_defconfig`.
`UNKERNEL_SMP = "1"` (the default) also builds the SMP kernel
(`kw_smp.config`, kwemu with atomics). The recipe builds unkernel's base
initramfs and data disk template from the same tree and bundles them with the
kernel, and the SMP kernel as the UP-to-SMP patch (upstream's `bundle.mjs`).

For a bbappend: patches in `SRC_URI` apply on top of unkernel's series,
`UNKERNEL_DEFCONFIG` is the config to start from (`kw_defconfig`),
`UNKERNEL_KERNEL_FRAGMENTS` names config fragments (`files/config/<name>.config`)
merged after it (an option the merge drops fails `do_configure`),
and `UNKERNEL_MAKE_ARGS` passes extra make arguments.

The toolchain is built too: `unkernel-llvm-native` (LLVM 22.1.8's clang and
wasm-ld with unkernel's `kernel/patches/llvm`, pinned on their own so a kernel
bump does not rebuild LLVM, plus an `--emit-relocs` fix), and prebuilt Zig,
Binaryen and Node.js.

## Not done yet

- Building the GL renderer (emscripten) and the Vulkan translator (cargo,
  wasm32) of the SDK: taken from the 0.3.0 npm release.

## License

MIT
