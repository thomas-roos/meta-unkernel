# meta-unkernel

A Yocto Project layer that builds root images for
[unkernel](https://unkernel.dev). unkernel runs Linux compiled to WebAssembly,
in a browser or in Node.js. Its user space is plain aarch64, run by a JIT, or
with `MACHINE = "unkernel-wasm32"` WebAssembly as well, which the browser runs itself.

With `MACHINE = "unkernel"`, any image works as it is, `core-image-minimal`
included. The layer also builds unkernel's kernel itself (`linux-unkernel`)
and a web page that boots the image in the browser.

Try it: <https://thomas-roos.github.io/meta-unkernel/>.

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

The configuration `doom-demo` (`... bitbake-setup.conf.json doom-demo`) puts
Doom into the WebAssembly image below: GZDoom (GPL) from
[meta-doom](https://github.com/thomas-roos/meta-doom), with Freedoom Phase 1 as
its game data (BSD; no commercial WAD). It renders with GLES through Mesa's
virgl driver on unkernel's virtio-gpu, whose renderer runs on the page's WebGL2,
at the display's resolution (fragment `unkernel/gzdoom-wasm`). Boot
`core-image-minimal` with the page's GL option and run `gzdoom`. The image has
32 MB. For an aarch64 image there is the fragment `unkernel/gzdoom`, which the
GitHub Pages image had until now (65 MB).

GZDoom's authors support 64-bit builds only and ask not to build others. The one
in WebAssembly has 32-bit addresses: never report a fault of it to them, but here.

The configuration `wasm` builds `core-image-minimal` with its whole user space
in WebAssembly. See [User space in WebAssembly](#user-space-in-webassembly).

The configuration `yocto-dev` is an example of what fits in: an image that
builds `core-image-minimal` itself, in the browser, with VS Code in the page, all
in WebAssembly. No other configuration needs or contains any of it. See
[A Yocto build in the browser](#a-yocto-build-in-the-browser).

The configuration `tiny` (`... bitbake-setup.conf.json tiny`)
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

- **CPUs**: all host threads by default (up to the kernel's `NR_CPUS`: 16, and 32
  with `wasm-programs.config`).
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
`?boot=1` boots at once. `?wasmcalls=0` lets the helper `kwwasi` do the system
calls of WebAssembly programs, instead of the kernel.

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
repository, default the layer's `origin`). More examples follow as
`<deploy dir> <image> <name>`, each in a directory of that name that the first
page links to; they share the first page's kernel and SDK where those are the
same. An image over 64 MB is split, as GitHub takes no file over 100 MB. The
image gets its content hash
in its name and `image.txt` names it; the page reads that, and checks the
image's ranges by size only (GitHub Pages' edge nodes serve one file with
ETags a second apart, unkernel#239).

## User space in WebAssembly

User space is aarch64 code on unkernel's JIT, but the guest also runs
WebAssembly programs, directly on the engine of the browser or Node.js. To the
guest they are ordinary processes. The smallest one is `wasi-hello` (in
`unkernel-image-demo`), built with Zig's clang and wasi-libc:

```sh
wasi-hello        # Hello from WebAssembly, on ID=...
```

The web page serves these programs; the CLI needs `--wasi`, without which they
exit with 126. See [unkernel's docs](https://unkernel.dev/sdk/wasi).

Why it is built the way it is, what was measured and what was dropped:
[docs/webassembly-decisions.md](docs/webassembly-decisions.md).

With `DISTRO = "unkernel-wasm"` (configuration `wasm`: `...
bitbake-setup.conf.json wasm machine/unkernel-wasm32`) `core-image-minimal` has no
aarch64 program at all: init, mdev, the shell and all commands are busybox as
WebAssembly, and so are unkernel's own base (kwbox) and its initramfs.

```sh
bitbake core-image-minimal
cd tmp/deploy/images/unkernel-wasm32
node unkernel-web/unkernel/cli.mjs unkernel-kernel/unkernel.wasm --wasi --cpus 2 \
  --distro core-image-minimal-unkernel-wasm32.rootfs.erofs
```

The CLI is the one built here: that of the 0.3.0 release is too old for it.
Root is `su` (empty password), as there is no sudo.

How it works:

- busybox and musl are oe-core's. musl has a wasm32 port, whose system calls go
  to the guest's kernel through unkernel's import modules.
- `fork()` and `setjmp()`: Binaryen's Asyncify unwinds the stack into memory;
  the child is a new instance of the program that gets the parent's memory
  through a pipe. Asyncify makes code two to three times slower, so only the
  functions that can be below a `fork()` or `setjmp()` go through it
  (`wasm-asyncify-list.py`). busybox's shell starts commands with
  `posix_spawn()` in scripts.
- The kernel does a program's system calls itself: this is unkernel's draft
  "kwprog" (<https://github.com/pithings/unkernel/pull/470>, by Pooya Parsa),
  extended to all of Linux's calls. Short calls run in the program's own thread,
  which gets a CPU of the kernel lent for that. It needs 2 CPUs or more.

Limits:

- `fork()` loads the program's file again. Replace busybox while it runs, and
  the shells and the init that are running can start nothing any more: reboot.
- `mmap()` of a file is a private copy (`MAP_PRIVATE`); `MAP_SHARED`
  fails with `ENODEV`, and shared anonymous memory is not shared after a
  `fork()`. `long` has 32 bits, and ioctls whose structures hold pointers are
  not converted.
- A signal handler runs at the end of a system call or in a `setjmp()`. It
  cannot call `fork()` or `setjmp()`. A callback of `qsort()`'s or `bsearch()`'s
  can; those of other functions of the C library cannot.

Speed, measured with `scripts/bench.py` on one PC with nothing else running
(2026-12-31, Ryzen 9 9900X, Node.js 24; median of 10 rounds, the systems in turn).
**wasm** and **aarch64** are `core-image-minimal` with `unkernel-bench` for the
machines `unkernel-wasm32` and `unkernel`, **native** is the same work built for
the PC. All have the same sources and optimisation. In milliseconds:

| | native | wasm | aarch64 | wasm against native | wasm against aarch64 |
|---|---|---|---|---|---|
| Whole numbers, C | 83 | 84 | 238 | the same | 2.8 times as fast |
| Floating point, C | 38 | 65 | 3081 | 1.7 times as long | 47 times as fast |
| `gzip` | 142 | 167 | 764 | 1.2 times as long | 4.6 times as fast |
| `sort` | 21 | 66 | 297 | 3.2 times as long | 4.5 times as fast |
| `gawk` | 52 | 194 | 1608 | 3.7 times as long | 8.3 times as fast |
| Python | 50 | 157 | 1586 | 3.1 times as long | 10 times as fast |
| Start of programs | 81 | 119 | 233 | 1.5 times as long | 2.0 times as fast |
| Pipe | 93 | 92 | 142 | the same | 1.5 times as fast |
| Two processes in turns | 49 | 44 | 104 | the same | 2.4 times as fast |
| Small system calls | 14 | 24 | 17 | 1.7 times as long | 1.4 times as slow |
| Files | 18 | 37 | 24 | 2.1 times as long | 1.5 times as slow |
| `fork()` | 36 | 156 | 25 | 4.3 times as long | 6.2 times as slow |
| Threads | 8 | 115 | 11 | 15 times as long | 10 times as slow |
| Boot until the first program | | 521 | 4057 | | 7.8 times as fast |

The aarch64 system boots with systemd, the one in WebAssembly with BusyBox's init.

### Some packages in WebAssembly, the rest aarch64

The kernel runs both kinds in one image. The fragment `unkernel/wasm32-packages` builds
the packages you name for WebAssembly too, and puts them first in `PATH` of an image for
`MACHINE = "unkernel"`:

```sh
bitbake-config-build enable-fragment unkernel/wasm32-packages
echo 'WASM32_PACKAGES = "gawk gzip python3"' >> conf/local.conf   # the default
bitbake core-image-minimal
```

There `awk` is about 20 times and `gzip` 5 times as fast as the aarch64 one. Limits:
[docs/webassembly-decisions.md](docs/webassembly-decisions.md).

### WebAssembly as an architecture

With `MACHINE = "unkernel-wasm32"` (and `DISTRO = "unkernel-wasm"`) `wasm32` is
an architecture like any other: recipes are built unchanged, by OE-Core's own
clang, compiler-rt, libc++ and musl, with `TARGET_ARCH = "wasm32"`. The machine
`unkernel` with its aarch64 user space is not touched by this.

- `conf/machine/include/wasm/tune-wasm32.inc` is the tune file.
- `classes/wasm32-arch.bbclass` holds what is different for all recipes, and the
  few settings that single ones need (`:pn-<recipe>:wasm32`), so that no recipe
  has to know the architecture. `site/` has the answers for configure scripts.
- `clang-cross` gets a wrapper, `wasm-clang`: it adds the C library's start and
  runs Asyncify when a program is linked.
- Binaryen is built from source (`binaryen-native`).

There is no dynamic linker. A shared library is a static one with a list of what
it needs, so `-lfoo` works as usual, but not `dlopen()`: no loadable modules.

Limits that the ptests of other packages show, besides those above:

- Threads need a kernel with at least two CPUs; with one, `pthread_create()`
  fails. Programs and threads together are limited to 256 at a time, about 20 MB
  of the host's memory each; after that `pthread_create()` returns `EAGAIN`.
- With threads, the handler of a signal to the whole process runs in the first
  thread only. A blocked signal without a handler does its default at once.
- A program that only computes hears a signal at its next system call. Only a
  signal that ends it, as `SIGKILL`, works at once.
- Very deep recursion ends a program without an error it could handle: the
  engine has a stack of its own, whose size the program does not see.
- No `rt_sigqueueinfo()`, no System V IPC, and `ulimit -n` cannot be changed.

### Doom

The configuration `doom-wasm` (fragment `unkernel/doom-wasm`, layer meta-doom)
adds Doom to that image: `doom` starts LZDoom with Freedoom, both the engine and
SDL2 compiled to WebAssembly. With the CLI add `--display=640x400`; the page
shows the display above the terminal.

- LZDoom draws in software, so it needs no GL. The configuration `doom-demo` has
  GZDoom with GL.
- SDL2 is OE-Core's recipe with one patch: its evdev driver writes the picture
  to `/dev/fb0`.
- libc++ uses WebAssembly's own exceptions. These and Asyncify exclude each
  other, so a C++ program has no `fork()`, but `posix_spawn()` works.
- The engine uses threads, so the kernel needs at least two CPUs. No sound.
- WASD moves. In the page click the picture to capture the mouse, Esc frees it.

In Chrome it draws 1280x720 at a steady 200 frames per second, its own default
limit (2026-12-30, Ryzen 9 9900X, first map, standing still). The image has
18 MB, with the tests of LZDoom and musl-wasm.

### Weston

The configuration `weston-wasm` (fragment `unkernel/weston-wasm`) adds the Weston
desktop to that image. The compositor, its clients, Mesa and udev are all compiled to
WebAssembly. Weston starts at boot: with the page's GL option it draws in GL on the
page's WebGL2 (`weston-simple-egl`: 60 frames per second at 1280x720, the display's
limit), else in software, also with the CLI (`--gpu --display=1024x768`). The icon in
the panel opens a terminal. The image has 88 MB (erofs), as
each of the GL examples has all of Mesa linked in.

## Weston and Flutter

The configuration `flutter-demo` (fragments `unkernel/weston` and
`unkernel/flutter`, layer meta-flutter) adds the Weston compositor and Flutter's
gallery app, for aarch64. Both draw in GL on the page's WebGL2. The first build
compiles the Flutter engine; the image is 94 MB (erofs).

Weston starts at boot. In the page's terminal:

```sh
weston-simple-egl   # 60 frames per second at 1280x720, the display's limit
flutter-gallery
```

`unkernel/weston` works without the other. It needs the page's GL option: the
CLI has no GL. `weston-unkernel` adapts Weston's services to a kernel without
virtual terminals; without its `SEATD_VTBOUND=0` for seatd, Weston ends with
"no drm device found".

## A Yocto build in the browser

The example configuration `yocto-dev` builds `unkernel-image-yocto-dev`: an image
that builds a Yocto image itself, in the browser. All of it is WebAssembly:
BitBake's Python, clang, the shells and the tools for packages and images.

```sh
bitbake unkernel-image-yocto-dev
meta-unkernel/scripts/yocto-cache.sh ~/yocto-cache       # once, on this PC: the cache disk
ln -s ~/yocto-cache/yocto-cache.erofs tmp/deploy/images/unkernel-wasm32/
python3 meta-unkernel/scripts/serve.py tmp/deploy/images/unkernel-wasm32
# http://127.0.0.1:8080/unkernel-web/?image=../unkernel-image-yocto-dev-unkernel-wasm32.rootfs.erofs
#   &mem=4095&disk=8&more=../yocto-cache.erofs&net=0
```

In the guest's terminal:

```sh
yocto-build           # unkernel-image-hello; or: yocto-build TARGET, yocto-build -c cleansstate TARGET
tmux                  # and in a second pane: htop
```

Or in VS Code (the button **VS Code**): it opens `hello.c` from `~/meta-hello`, a
small layer with Hello World, its recipe and the image. Change it, and press
**yocto-build** in the status bar (Ctrl+Shift+B): that saves all files and runs
the build in VS Code's terminal. The page's button **Boot the image** then boots
the result, where `helloworld` runs.

- **The image** `unkernel-image-hello` is `core-image-minimal` with Hello World,
  for the machine `unkernel-wasm32`, the one that it is built on.
- **The cache disk** (0.4 GB) holds the layers and the finished parts of the
  target, so the build needs no network. The script builds them on the PC first.
  `yocto-cache.sh ~/small-cache hello` makes a disk for the package only.
  `PAGES_DISK=<the disk> scripts/publish-pages.sh ...` publishes it along with
  the example's page, which attaches it by itself.
- **No native parts**: nobody has finished ones for a build machine of
  WebAssembly. BitBake takes the image's own tools for them (`ASSUME_PROVIDED`),
  and the signatures of the target's parts are given, as in the extensible SDK
  (`conf/guest.conf` in the recipe `yocto-dev`). A target that needs another
  native tool does not build.
- **root builds**, without pseudo, which needs a dynamic linker. `yocto-build`
  changes to root itself.
- BitBake and OE-Core on the disk have one patch each (`scripts/yocto-cache-patches`).
- **VS Code**: the button opens the workbench of code-server in a new tab. It
  runs in the browser, not in the guest, and reaches the guest's files and
  terminals through the page, which has to stay open. Changes made elsewhere
  show after a refresh, there is no search across files, and extensions that
  need Node.js do not work.
- **Boot the image** reads the built image out of the guest and boots it in
  another tab.
- `?mem=` is in MiB, at most 4095. `?disk=` is in GiB, in the browser's private
  file system; Reset deletes it. `?more=` is another disk, read-only.

Measured in Chrome on a Ryzen 9 9900X, with 24 CPUs and without a network
(2026-12-31). In a Chrome without `WebAssemblyTrapHandler`, such as the one from
Flathub, it was about 1 min 15 s:

| | WebAssembly | before, with aarch64 tools |
|---|---|---|
| `unkernel-image-hello` from an empty disk | about 2 min 5 s | 7 min 24 s |

## Tiny

`DISTRO = "unkernel-tiny"` boots to a shell from about 1.2 MB of compressed
downloads. Its programs are WebAssembly:

| | gzipped |
|---|---|
| `unkernel-web/unkernel.wasm` | 716 kB |
| `unkernel-image-tiny-unkernel-wasm32.rootfs.cpio.gz` | 332 kB |
| `unkernel-web/unkernel.mjs` | 117 kB |
| xterm.js | 67 kB |

- The image is an initramfs: one static busybox (musl) and
  `unkernel-tiny-init` (inittab, profile, the root user). No disk, overlay,
  `user`, sudo or kwbox, so the SDK's `exec()`, `spawn()` and mounts do not
  work in it.
- The kernel starts from `allnoconfig` plus `files/config/tiny.config`: no
  network, block devices, disk file systems, graphics or sound. Programs in
  WebAssembly need its support for several CPUs, and that the page is
  cross-origin isolated, which `coi-serviceworker.min.js` does. No base initramfs is bundled
  (`UNKERNEL_BASE = "0"`).
- `unkernel-web-tiny` replaces `unkernel-web`: the part of the SDK that a
  terminal needs, and a page that boots the image. Any static server will do:

  ```sh
  cd tmp/deploy/images/unkernel-wasm32 && python3 -m http.server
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

## Credits

What this layer has from others, besides unkernel itself:

- **kwprog**, by which the kernel runs programs in WebAssembly: Pooya Parsa's (pi0x) pull request
  [470](https://github.com/pithings/unkernel/pull/470) to unkernel. We extended it to all of Linux's
  system calls and moved the start of programs into the kernel.
- **System calls in the program's own thread**: the idea of a direct call is from the same author's
  pull requests [446](https://github.com/pithings/unkernel/pull/446),
  [454](https://github.com/pithings/unkernel/pull/454), [455](https://github.com/pithings/unkernel/pull/455)
  and [460](https://github.com/pithings/unkernel/pull/460). That a CPU changes to another thread when a
  program waits is as in [tombl/linux](https://github.com/tombl/linux) by Tom. The code is ours.
- **A child starts on an idle CPU**: quake's pull request
  [495](https://github.com/pithings/unkernel/pull/495), and looking for work before a CPU sleeps is as in
  [501](https://github.com/pithings/unkernel/pull/501).
- **musl**, **Binaryen** (Asyncify and the base of our pass for shared memory) and **LLVM**.

What we tried, took or left, and why: [docs/webassembly-decisions.md](docs/webassembly-decisions.md).

## License

MIT
