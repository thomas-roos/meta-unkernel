#!/usr/bin/env node
import * as nodeModule from "node:module";
import { chmodSync, existsSync, readFileSync, renameSync, rmSync, statSync, truncateSync, writeFileSync } from "node:fs";
import { availableParallelism } from "node:os";
import path from "node:path";
import { fileURLToPath } from "node:url";
import { writeFile } from "node:fs/promises";
import { createServer } from "node:net";
nodeModule.enableCompileCache?.();
const { BTN_LEFT, BTN_MIDDLE, BTN_RIGHT, FakeGattCentral, FakeSerialBackend, FakeUsbBackend, KernelInstance, VirtualLeController, fakeDemoPeripheral, NetStack, bundledBoot, cliCamera, cliSound, cliSoundIn, createImageFromKwsparse, createKernelOn, decodeSnapshot, directBackend, distroFetcher, domCodeToLinux, encodeSnapshot, formatProfile, frameToPpm, isCheckout, moduleIsMemory64, nodeFs, nodePlatform, openDisk, prestartNodeWorker, serveWasiPrograms, smpKernelFromBundle, symbolizeProfile, tailscaleArgs, wispBackend } = await import("./_chunks/cli-imports.mjs");
const bundledKernelUrl = new URL("./unkernel.wasm", import.meta.url);
const fetchDistro = distroFetcher(new URL("..", String(import.meta.url)));
const USAGE = `Usage: unkernel [kernel.wasm | --kernel kernel.wasm] [--distro alpine|debian|none|FILE|URL]
       [--initrd none|NAME|file.cpio[.gz]] [--append "cmdline"] [--user NAME] [--aslr]
       [--mem MiB] [--zram[=MiB] | --zswap[=MiB]] [--code-cache MiB] [--timeout seconds] [--input "text"] [--input-delay seconds]
       [--size COLSxROWS] [--stats] [--profile FILE [--profile-hz N] [--profile-insns N] [--profile-root DIR]]
       [--disk image.ext4[:ro]|URL[:ro]]... [--snapshot]
       [--data FILE [--data-template FILE.kwsparse.gz] [--data-size GiB]]
       [--no-net | --net-wisp URL] [--net-mtu N] [--no-jit] [--display[=WxH[@DPI]]] [--gpu]
       [--tailscale] [--tailscale-authkey KEY] [--tailscale-state FILE] [--tailscale-login-server URL]
       [--tailscale-hostname NAME] [--tailscale-accept-routes] [--tailscale-rewrite]
       [--tailscale-exit-node NAME]
       [--sound | --sound-wav FILE] [--sound-in | --sound-in-wav FILE] [--camera[=h264]] [--no-vsock] [--shm] [--serial] [--bluetooth] [--usb] [--worker[=shared|messages]] [--cpus N]
       [--mount HOSTDIR:GUESTPATH[:ro]]... [--forward HOSTPORT:GUESTPORT]... [--wasi] [--no-wasm-programs]
       [--restore FILE] [--run "command" [--cwd GUESTDIR]]

With no arguments it boots Alpine on the bundled kernel, interactive on this
terminal; Ctrl-] quits. The bundled kernel (unkernel.wasm: vmlinux32.wasm with
a small base initramfs, its command line, the data disk template and the patch
to the SMP kernel in custom sections) mounts a distro image read-only under an
overlay root and runs its /sbin/init; the root's changes go to the data disk's
/data/distros/NAME/ with --data, else to memory. Without a distro it starts the
base shell (busybox and the kw tools).

--zram gives the guest swap on zram (/dev/zram0, compressed with lz4; the
base initramfs sets it up with kw.zram=): half of --mem, or --zram=MiB. It
takes memory only for what is swapped out, at about half its size.
--zswap instead gives it a swap file on the data disk (--data; /data/swapfile)
of --mem, or --zswap=MiB, behind zswap, which keeps swapped pages compressed
in memory and writes those it evicts to the file (zswap.enabled=1
kw.swapfile=).

--distro picks the distro image: alpine (the default) or debian, none (the
base shell), an image FILE, or an http(s) URL served with Range support. An
image is an erofs or ext4 file system labelled kwroot, attached read-only as
/dev/wda, before any --disk and --data, and never written. A NAME is, in a
source checkout, vendor/build/distro/NAME.erofs (or NAME.ext4 when there is no
.erofs or the kernel has no erofs; kernel/build.sh distro NAME builds them);
in an installed package it is downloaded on first use from the GitHub release
of the package's version (checked against its distros.json), kept in
~/.cache/unkernel ($XDG_CACHE_HOME/unkernel; a directory under the temporary
directory when that cannot be written; UNKERNEL_CACHE_DIR overrides it) and
used from there without the network (UNKERNEL_RELEASE_URL replaces the
release; its distros.json is read on each run). With --initrd, --append or
--disk there is no default distro (add --distro to have one), and --restore
uses the image the snapshot names.

The distro images' console and the SDK's sessions run as the user "user" (uid
1000, home /home/user), who has sudo without a password; --user NAME makes the
console NAME's (root: --user root), appending kw.user=NAME to the command line.
The base shell is root's.

Guest address-space layout randomisation (ASLR) is off: the bundled initramfs
sets kernel.randomize_va_space to 0, so a program gets the same addresses in
every run. --aslr turns it on (Linux's default, 2), appending kw.aslr=1 to the
command line.

--code-cache sets the most kwemu's caches of decoded and compiled guest code
may grow to in MiB per guest CPU, from 9 to 24 (the kernel's default, unless
--mem is small for the CPUs), appending kw.cache=MiB to the command line.
They start at 9, and a CPU that runs a compiler or another program with much
hot code takes the rest; the memory is part of --mem, and the guest uses it
until then. --code-cache 9 keeps them at 9.

--kernel (or a positional path) replaces the kernel: a bundle, or a plain build
(vendor/build/kernel/vmlinux32.wasm, or the wasm64 reference build
vendor/build/kernel/vmlinux), which boots the base initramfs from
vendor/build/initramfs/base.cpio of a source checkout unless --initrd is given;
the memory type is detected from the module. --initrd replaces the initramfs:
a file, none, or a NAME from vendor/build/initramfs/ (base, base-test); the
bundle's command line is then not used ("console=hvc0 rdinit=/init" unless
--append is given). The kernel tests (kwtest, abitest, kwbench) are in a source
checkout's bundle, and always in base-test.cpio:
--initrd base-test --append "console=hvc0 rdinit=/usr/bin/kwtest" (exit 0, or 1
on a failure).

--disk attaches a kwblk disk (/dev/wda, then wdb, ...; repeatable): a disk image
file (read and written in place), or an http(s) URL served with Range support
(writes kept in memory). A :ro suffix attaches it read-only (the guest's writes
fail). With a disk and no --distro, --initrd or --append, it boots
"root=/dev/wda rw" without an initramfs (an ext4 root file system of your own).
--snapshot keeps writes to file images in memory (discarded at exit).

--data FILE attaches the persistent data disk (the ext4 file system labelled
kwdata that the page keeps in IndexedDB; the base mounts it at /data) after the
--distro and --disk disks: wda without them. If FILE does not exist it is
created (sparse, 4 GiB) from the data disk template: --data-template, else the kernel's bundled
one (custom section unkernel.datadisk), else vendor/build/disk/kwdata.kwsparse.gz
(kernel/build.sh datadisk). --data-size GiB (a whole number from 4 to 1024, with
or without a G suffix) makes a new FILE that large instead; the guest grows /data
to fill it at boot. An existing FILE is used in place, like --disk (--snapshot
applies too), and keeps its size: grow it with truncate -s.

Networking (a user-mode NAT of TCP and UDP over host sockets) is on by
default: --no-net disables it, --net-mtu N sets the MTU handed out by DHCP.
The guest is 10.0.2.15, gateway 10.0.2.2 (= host 127.0.0.1), DNS 10.0.2.3.
--net-wisp URL sends the guest's TCP and UDP through a Wisp server instead.
--tailscale (or any --tailscale-* option) also joins a tailnet: the guest
reaches its peers' 100.x addresses through a Tailscale node relayed over
DERP, and they reach the guest, which gets the address on a tailscale0
interface (--tailscale-rewrite: not; 10.0.2.15 is mapped to it instead).
The key is --tailscale-authkey KEY, else TS_AUTHKEY from the environment
(read only when a --tailscale* option is given; it turns nothing on by
itself), else the saved state; without one the login is interactive (the
URL is printed). --tailscale-accept-routes adds the peers' subnet routes,
--tailscale-exit-node NAME sends all other IPv4 traffic and DNS through
that peer (its MagicDNS name, host name or 100.x address; it must offer
itself as an exit node), and none to the backend while it cannot,
--tailscale-login-server URL names the control server (headscale's
server_url; default Tailscale's), --tailscale-hostname NAME the node (default
unkernel), --tailscale-state FILE keeps its keys between runs (made 0600).

kwemu's JIT tier (hot guest code compiled to WebAssembly) is offered by default;
--no-jit runs the interpreter only (a kernel built without the JIT never
asks, and --stats then says "not in this kernel"). --stats prints the JIT counters at exit, and kwemu's own (exits, compiled share) from a
kernel built by kernel/build.sh stats.

--profile FILE samples where guest user time goes and writes a JSON histogram
to FILE at exit (time samples, instruction samples, the block that ran before
a time sample and the kwemu tier that saw it; by file and file offset over
all processes, per 4 KiB page of a file time against instructions, and per
command, process and user pc), with a short table on stderr. Time samples
(--profile-hz N per CPU, default 1000) need the SMP kernel's shared memory,
so --cpus 2 or more; without it there are instruction samples only (one
every --profile-insns N user instructions of a CPU, default 1000000; 0 turns
either off). --profile-root DIR names the code with ELF symbols, reading
the guest's files from a host copy of its root (for example
vendor/build/distro/debian-root).

--worker runs the kernel in a worker thread (createKernel({ worker: true })),
with the disks and the network built there from specs; the display, the input
tokens and the sound work with it too. Console and evdev input and frames go
through shared memory (read by the worker while the kernel runs);
--worker=messages sends them as messages instead (handled when the kernel
yields, up to 20 ms while the guest is busy), --worker=shared insists on
shared memory. PCM goes through shared memory too unless --worker=messages;
everything else is messages either way.

--cpus N gives an SMP kernel (one built with CONFIG_SMP: kw_smp.config)
N CPUs, each another instance of the kernel in its own thread on a shared
memory, each with its own JIT; it implies --worker, and --stats prints the
JIT counters per CPU. A UP kernel runs on one CPU (a log line says so). An SMP kernel has every device
(their host side and their I/O stay with CPU 0) and snapshots. More CPUs than
the host has threads (os.availableParallelism()) boot with a warning: the CPUs
take turns, and waits for another CPU (IPIs, TLB shootdowns) get slow.

--display gives the guest a display: /dev/fb0 (kwfb, 32 bpp XRGB8888), whose
memory exists while a program has it open; 640x480, or --display=WxH (the
kernel caps it at 1M pixels by dividing both sides by an integer; a program
may set its own size). --display=WxH@DPI also tells the guest the pixel
density, which it sees as the picture's physical size. Without it there is no
/dev/fb0. {fb=FILE} in --input saves the current frame. It also gives the guest
a keyboard, a mouse and an absolute pointer (a tablet; evdev: /dev/input/event0,
event1, event2), fed by these --input tokens, which reach the guest only while a
program has the device open:
{key=K} = press and release key K, {key=K:1} = press, {key=K:0} = release
(K: a Linux key code, or a DOM KeyboardEvent.code such as KeyA or ArrowUp),
{rel=DX,DY} = mouse motion, {btn=B:1} / {btn=B:0} = press / release button B
(left, right, middle, or a code), {wheel=N} = wheel clicks (positive = up);
for the tablet {abs=X,Y} = move to pixel X,Y of the current mode (or X%,Y% of
the picture), {abtn=B:1|0} and {awheel=N} as above.

--gpu gives the guest a virtio-gpu device (kwvirtio): /dev/dri/card0, driver
virtio_gpu, KMS with dumb buffers (2D, no 3D). While a KMS client has a
framebuffer on its scanout the display shows that instead of /dev/fb0's
pixels; its size is --display's (implied, 640x480 by default).

--sound-wav FILE gives the guest a sound card (kwsnd: ALSA hw:0,0, i.e.
/dev/snd/pcmC0D0p, and OSS /dev/dsp) and writes what it plays to FILE as a
WAV, in the format of the first stream (later ones are converted; gaps are
not recorded). --sound gives the card and drops the output. Without either
there is no sound card. Try glimmer --test (with --display: a 3 s test
signal) or the game, glimmer, in the guest.

--sound-in-wav FILE gives the card a capture source (hw:0,0 capture, i.e.
/dev/snd/pcmC0D0c, and reads of /dev/dsp; implies the card): the guest
records FILE (a PCM WAV, 8 or 16 bit, mixed to mono, resampled to the
program's rate), once from the first capture on, then silence. --sound-in
records a 440 Hz tone instead. Try arecord -d 2 -f S16_LE -r 48000 x.wav
(alsa-utils), or dd if=/dev/dsp bs=8000 count=1 (8 kHz U8 mono).

--camera gives the guest a camera (kwcam: V4L2 /dev/video0, YUYV and NV12,
320x240, 640x480 and 1280x720 at 5 to 30 frames a second) that shows a test
pattern: colour bars scrolling 4 pixels a frame and the frame number. Try
v4l2-ctl --list-formats-ext and v4l2-ctl --stream-mmap --stream-count=30
--stream-to=f.raw (v4l-utils), or ffmpeg -f v4l2 -i /dev/video0 -frames 30
f.mkv. --camera=h264 also offers H.264, as a camera that encodes: a
synthetic stream (grey, the frame number and a moving block, a key frame a
second or as the GOP size control says) that the guest copies, e.g. ffmpeg
-f v4l2 -input_format h264 -video_size 1280x720 -i /dev/video0 -c:v copy
out.mkv. Without it there is no /dev/video0.

The guest has a vsock device (kwvsock: AF_VSOCK, guest CID 3, host CID 2)
with nothing listening on the host, so guest connections to CID 2 are
refused; the SDK's vm.vsock listens and connects. --no-vsock leaves it out:
the guest has no vsock transport (connect() fails with ENODEV).

--mount HOSTDIR:GUESTPATH mounts a host directory in the guest (repeatable):
the SDK serves it over 9p on vsock and the guest's kw9p mounts it once kwtty
answers (it needs vsock). :ro makes it read-only. Each guest write(2) reaches
the host as it happens; host changes show in the guest within 1 s. Files show
as uid and gid 1000's (the distro images' user); symlinks stay symlinks and are
never followed on the host.

--forward HOSTPORT:GUESTPORT listens on the host's 127.0.0.1:HOSTPORT and
connects each connection to the guest's 127.0.0.1:GUESTPORT (repeatable), e.g.
--forward 8000:80 for a web server in the guest: through kwtty over vsock (the
SDK's vm.connect()), not the network, so it works with --no-net too, and it
needs vsock. Half-closes pass through; a refused guest port resets the host
connection.

WASI programs (wasm32-wasi .wasm files, preview 1 or 0, executable, run by
path) run on this host's wasm engine, each in a worker thread, and the guest's
kernel does their system calls as their processes' (/dev/kwprog); at most 64
at a time. --no-wasm-programs turns that off.

--wasi (prototype) runs the others: those that cannot run so (wasi-threads,
the modules posix_proc_v0 and unkernel_linux_v0), those with KWWASI_RUN=vsock
in their environment, or with --no-wasm-programs all of them, each in a worker thread
of its own (one per wasm thread): the guest's binfmt_misc hands them to kwwasi (/usr/lib/kw/kwwasi, a link to
kwbox), which talks to the host over vsock port 1021 and does the program's
file and socket I/O in the guest, as that process; killing kwwasi ends the
program. It needs vsock, and kwwasi registered in
the guest (the kw layer's /usr/lib/kw/rc does it at boot, also in the base
shell).

--shm gives the guest kwshm (/dev/kwshm: guest programs export shmem files to
the host, which reads and writes their pages in place; the SDK's vm.shm). The
CLI itself opens nothing; it is there for kwtest's checks. Without it there is
no /dev/kwshm.

--serial gives the guest serial ports (kwserial: /dev/ttyACM0 to ttyACM3) with a
loopback on /dev/ttyACM0 (what the guest writes there it reads back; the input
signals are all low) and nothing on the others (an open fails with ENODEV).
There is no real serial port on Node; the page attaches Web Serial ports.

--bluetooth gives the guest a Bluetooth adapter (kwbt: hci0, an emulated LE
controller, VirtualLeController) whose only device is a fake BLE peripheral,
"unkernel fake" (battery level, a heart rate that ticks while subscribed, and
a loopback characteristic that notifies what is written to it). BlueZ in the
guest (apt install bluez; bluetoothctl) scans, connects and uses it. There is
no real Bluetooth on Node; the page attaches the browser's Web Bluetooth.
--usb gives the guest a USB host controller (kwusb: a root hub with 4 ports)
with the SDK's test device on port 1 (FakeUsbBackend: a vendor-class bulk
loopback, an interrupt IN endpoint and an isochronous one, and a HID interface
that is hidden as WebUSB would make it; lsusb shows 1209:0001). Node has no
real USB device; the page attaches WebUSB devices.

Interactive when stdin is a TTY (raw mode; Ctrl-] quits). With --input, the text
is typed into the console after boot (\\n = Enter, ^C = Ctrl-C, {N} = pause N
seconds, {sync} = ask the guest to sync, as the page does before the tab goes
away: it writes back all file systems and flushes its disks, and the time to
the next block flush is logged; {fb=FILE} = write the display's frame to FILE
as a PPM, with --display); handy for tests. Otherwise a piped stdin is
the console input.

--run "command" runs the command with /bin/sh -c in the guest once it has
booted (through kwtty over vsock, as the console's user or --user's), then
powers the machine off and exits with the command's status (128 + N when
signal N ended it, 125 when it could not be started or the guest powered off
before it ended; when the guest never answered, its console output is printed
on stderr). Its output is all that
reaches stdout: the console is not shown, and stdin goes to the command.
When stdin and stdout are both terminals the command gets a pty (Ctrl-]
quits, exit 130); otherwise it gets pipes, with its stdout and stderr on this
process's stdout and stderr (closing one, as "| head" does, sends the
command SIGPIPE: 141). SIGINT or SIGTERM to this process powers the guest
off first (exit 130 or 143); a second one quits at once. It needs vsock and
cannot be combined with --input. It starts in the user's home, or in --cwd GUESTDIR (an absolute
guest path; one that cannot be entered is a failed start, 125), e.g.
--mount .:/work --cwd /work --run "make test".

Snapshots: {save=FILE} in --input saves the running machine to FILE and lets
it run on, {suspend=FILE} saves it and stops it (exit 0, no clean shutdown;
when FILE cannot be written, the machine runs on and FILE stays as it was),
and --restore FILE resumes one instead of booting, with the same kernel (the
snapshot carries the memory size; --mem, --initrd and --append do not apply)
and the same devices (--no-net, --no-vsock, --display, --sound, --sound-in, --camera and --shm as
when it was saved), with or without --worker, and on as many CPUs (--cpus
defaults to the snapshot's; another count is refused). --mount directories survive
(without --worker), with the guest's open files on them: pass the same
--mount options again (a file deleted meanwhile gives "Stale file handle").
Other vsock sessions (--forward connections) and the guest's TCP connections
do not survive a restore: the guest's ends are reset. Disks are not copied: pass the
same --disk and --data images, unchanged; the distro image is the one the
snapshot names unless --distro is given (it is identified by its content, and a
file also by its size and mtime). A restore
refuses a disk that was written after the snapshot (by the guest running on after {save}, a
later boot, or another program), and the first write after a restore makes the
snapshot unrestorable. A writable image FILE gets a FILE.kwsnap with its write
generation when a snapshot first includes it.

The guest console (hvc0) gets the window size of stdout when it is a TTY, and
follows its resizes; --size COLSxROWS sets a fixed size instead.

Exit codes: 0 power off, 1 halt (kwtest on failure) or boot failure, 2 restart,
124 --timeout, 253 kernel panic, 254 wasm trap, 255 host runtime error; with
--run, the command's status, or 125 when it could not be started or the guest
powered off before it ended.`;
const here = path.dirname(fileURLToPath(import.meta.url));
const root = path.resolve(here, "..");
const args = process.argv.slice(2);
if (args.includes("--help") || args.includes("-h")) {
	process.stdout.write(`${USAGE}\n`);
	process.exit(0);
}
const VALUE_OPTIONS = /* @__PURE__ */ new Set([
	"kernel",
	"distro",
	"initrd",
	"append",
	"user",
	"mem",
	"timeout",
	"input",
	"input-delay",
	"size",
	"code-cache",
	"profile",
	"profile-hz",
	"profile-insns",
	"profile-root",
	"disk",
	"data",
	"data-template",
	"net-wisp",
	"net-mtu",
	"tailscale-authkey",
	"tailscale-state",
	"tailscale-login-server",
	"tailscale-hostname",
	"tailscale-exit-node",
	"sound-wav",
	"sound-in-wav",
	"cpus",
	"mount",
	"forward",
	"restore"
]);
const FLAG_OPTIONS = /* @__PURE__ */ new Set([
	"aslr",
	"stats",
	"snapshot",
	"no-net",
	"no-jit",
	"gpu",
	"tailscale",
	"tailscale-accept-routes",
	"tailscale-rewrite",
	"sound",
	"sound-in",
	"no-vsock",
	"shm",
	"serial",
	"bluetooth",
	"usb",
	"wasi",
	"no-wasm-programs"
]);
const EQ_OPTIONS = /* @__PURE__ */ new Set([
	"display",
	"camera",
	"worker",
	"zram",
	"zswap"
]);
const CHECKED_OPTIONS = /* @__PURE__ */ new Set([
	"run",
	"cwd",
	"data-size"
]);
for (let i = positionalAt(args) ? 1 : 0; i < args.length; i++) {
	const a = args[i];
	const name = a.startsWith("--") ? a.slice(2) : void 0;
	if (name !== void 0 && CHECKED_OPTIONS.has(name)) i++;
	else if (name !== void 0 && VALUE_OPTIONS.has(name)) {
		if (i + 1 >= args.length) {
			process.stderr.write(`[host] ${a} needs a value (unkernel --help)\n`);
			process.exit(1);
		}
		i++;
	} else if (name === void 0 || !(FLAG_OPTIONS.has(name) || EQ_OPTIONS.has(name.replace(/=.*/s, "")))) {
		process.stderr.write(`[host] unknown ${name === void 0 ? "argument" : "option"} ${JSON.stringify(a)} (unkernel --help)\n`);
		process.exit(1);
	}
}
function positionalAt(a) {
	return !!a[0] && !a[0].startsWith("--");
}
const opt = (name, def) => {
	const i = args.indexOf(`--${name}`);
	return i >= 0 ? args[i + 1] : def;
};
const flag = (name) => args.includes(`--${name}`);
const positional = args[0] && !args[0].startsWith("--") ? args[0] : void 0;
const diskSpecs = args.flatMap((a, i) => a === "--disk" ? [args[i + 1]] : []);
const initrdArg = opt("initrd");
const appendArg = opt("append");
const restorePath = opt("restore");
let restore;
if (restorePath) try {
	restore = decodeSnapshot(new Uint8Array(readFileSync(restorePath)));
} catch (e) {
	process.stderr.write(`[host] cannot load the snapshot ${path.relative(process.cwd(), restorePath) || restorePath}: ${e.message}\n`);
	process.exit(1);
}
const distroArg = opt("distro");
const snapDistro = restore?.disks[0]?.identity.startsWith("distro ") ? restore.disks[0].name : void 0;
const distroOpt = distroArg === "none" ? void 0 : distroArg ?? (restore ? snapDistro : initrdArg !== void 0 || appendArg !== void 0 || diskSpecs.length ? void 0 : "alpine");
const diskBoot = diskSpecs.length > 0 && !distroOpt;
const initrdOpt = initrdArg ?? (diskBoot ? "none" : "bundled");
const kernelOpt = positional ?? opt("kernel");
const kernelPath = kernelOpt ?? fileURLToPath(bundledKernelUrl);
const memoryMiB = Number(opt("mem", "2048"));
const timeout = Number(opt("timeout", "0"));
const scripted = opt("input");
const rel = (p) => path.relative(process.cwd(), p) || p;
const workerArg = args.find((a) => a === "--worker" || a.startsWith("--worker="));
const profileFile = opt("profile");
const profileRoot = opt("profile-root");
const profile = profileFile === void 0 ? void 0 : {
	hz: Number(opt("profile-hz", "1000")),
	insns: Number(opt("profile-insns", "1000000"))
};
if (profile && (!profileFile || profileFile.startsWith("--") || !(profile.hz >= 0) || !(profile.insns >= 0) || profileRoot?.startsWith("--") || args.includes("--profile-root") && !profileRoot)) {
	process.stderr.write("[host] --profile FILE [--profile-hz N] [--profile-insns N] [--profile-root DIR]\n");
	process.exit(1);
}
const smpCpus = Number(opt("cpus", String(restore?.cpus ?? 1)));
if (!Number.isInteger(smpCpus) || smpCpus < 1 || smpCpus > 32) {
	process.stderr.write("[host] --cpus N: 1 to 32 CPUs\n");
	process.exit(1);
}
const hostThreads = availableParallelism();
if (smpCpus > hostThreads) process.stderr.write(`[host] warning: ${smpCpus} CPUs on ${hostThreads} host CPU thread${hostThreads === 1 ? "" : "s"} (os.availableParallelism()): the CPUs take turns, and waits for another CPU (IPIs, TLB shootdowns) get slow\n`);
const worker = !!workerArg || smpCpus > 1;
const workerTransport = workerArg?.slice(9);
if (workerTransport && workerTransport !== "shared" && workerTransport !== "messages") {
	process.stderr.write("[host] --worker=shared|messages\n");
	process.exit(1);
}
const runCmd = opt("run");
if (args.includes("--run")) {
	const why = !runCmd || runCmd.startsWith("--") ? "--run \"command\": a command for /bin/sh -c" : flag("no-vsock") ? "--run needs vsock (kwtty runs the command); drop --no-vsock" : scripted !== void 0 ? "--run and --input both want the input; use one" : void 0;
	if (why) {
		process.stderr.write(`[host] ${why}\n`);
		process.exit(1);
	}
}
const runCwd = opt("cwd");
if (args.includes("--cwd") && (!runCwd?.startsWith("/") || !runCmd)) {
	process.stderr.write(`[host] ${!runCmd ? "--cwd needs --run (the console's shell is the guest init's)" : "--cwd GUESTDIR: an absolute path in the guest"}\n`);
	process.exit(1);
}
const t0 = performance.now();
const cliPlatform = nodePlatform(bundledKernelUrl);
const prestarted = worker && existsSync(kernelPath) ? prestartNodeWorker() : void 0;
let module;
let kernelHasErofs = false;
try {
	let bytes = readFileSync(kernelPath);
	if (smpCpus > 1) {
		const tp = performance.now();
		const smp = await smpKernelFromBundle(bytes);
		if (smp) {
			bytes = smp;
			process.stderr.write(`[host] SMP kernel from the bundle's patch (${(performance.now() - tp).toFixed(0)} ms)\n`);
		}
	}
	module = await WebAssembly.compile(bytes);
	kernelHasErofs = Buffer.from(bytes.buffer, bytes.byteOffset, bytes.byteLength).includes("cannot find valid erofs superblock");
} catch (e) {
	const err = e;
	const hint = err.code === "ENOENT" && !kernelOpt ? " (build it with kernel/build.sh base, or pass --kernel)" : "";
	process.stderr.write(`[host] cannot load the kernel ${rel(kernelPath)}: ${err.message}${hint}\n`);
	process.exit(1);
}
const tCompile = performance.now() - t0;
const bundled = bundledBoot(module);
const useBundle = initrdOpt === "bundled" && !!bundled.initrd;
if (initrdOpt === "bundled" && !useBundle && !existsSync(path.join(root, "vendor/build/initramfs/base.cpio"))) {
	process.stderr.write(`[host] the kernel ${rel(kernelPath)} has no bundled initramfs: pass --initrd FILE (or none)\n`);
	process.exit(1);
}
const initrdName = initrdOpt === "bundled" ? "base" : initrdOpt;
const initrdPath = useBundle ? "bundled" : initrdName === "none" || /[/.]/.test(initrdName) ? initrdName : path.join(root, "vendor/build/initramfs", `${initrdName}.cpio`);
const userArg = opt("user");
const cmdline = (appendArg ?? (useBundle && bundled.cmdline ? bundled.cmdline : (diskSpecs.length || distroOpt) && initrdPath === "none" ? `console=hvc0 root=/dev/wda ${distroOpt ? "ro" : "rw"}` : "console=hvc0 rdinit=/init")) + (userArg ? ` kw.user=${userArg}` : "");
const sizeFlag = (name) => {
	const a = args.find((x) => x === `--${name}` || x.startsWith(`--${name}=`));
	const v = a === void 0 ? void 0 : a === `--${name}` ? true : Number(a.slice(name.length + 3));
	if (v !== void 0 && v !== true && !(v >= 1)) {
		process.stderr.write(`[host] ${a}: --${name} or --${name}=MiB\n`);
		process.exit(1);
	}
	return v;
};
const zram = sizeFlag("zram");
const zswap = sizeFlag("zswap");
const codeCacheArg = opt("code-cache");
if (flag("code-cache") && (!/^\d+$/.test(codeCacheArg ?? "") || Number(codeCacheArg) < 9 || Number(codeCacheArg) > 24)) {
	process.stderr.write("[host] --code-cache MiB: a whole number from 9 to 24\n");
	process.exit(1);
}
if (zram && zswap) {
	process.stderr.write("[host] --zram and --zswap: choose one\n");
	process.exit(1);
}
let initrd;
try {
	initrd = useBundle ? void 0 : initrdPath === "none" ? null : new Uint8Array(readFileSync(initrdPath));
} catch (e) {
	const hint = /[/.]/.test(initrdName) ? "" : isCheckout(root) ? ` (kernel/build.sh base builds base.cpio and base-test.cpio)` : ` (a NAME is a file of a source checkout's vendor/build/initramfs/; pass a path)`;
	process.stderr.write(`[host] cannot load the initrd ${rel(initrdPath)}: ${e.message}${hint}\n`);
	process.exit(1);
}
let progressOpen = false;
let distro;
if (distroOpt) {
	const how = distroArg === void 0 ? "the default distro, alpine" : `--distro ${distroOpt}`;
	if (/^https?:\/\//.test(distroOpt)) distro = distroOpt;
	else if (/^[a-z0-9]+$/.test(distroOpt) && !existsSync(distroOpt)) {
		const at = (ext) => path.join(root, "vendor/build/distro", `${distroOpt}.${ext}`);
		const found = (kernelHasErofs ? ["erofs", "ext4"] : ["ext4", "erofs"]).map(at).filter((f) => existsSync(f));
		const none = `; --distro FILE boots an image file${distroArg === void 0 ? ", --distro none the base shell without a distro" : ""}`;
		if (found.length) {
			distro = found[0];
			if (!kernelHasErofs && distro.endsWith(".erofs")) process.stderr.write(`[host] ${how}: the kernel ${rel(kernelPath)} seems to have no erofs, and there is no ${rel(at("ext4"))}\n`);
		} else if (isCheckout(root)) {
			process.stderr.write(`[host] ${how}: no image ${rel(at("erofs"))}: build it with kernel/build.sh distro ${distroOpt}, or pass an image file or URL${none}\n`);
			process.exit(1);
		} else try {
			distro = await fetchDistro(distroOpt, { onProgress: downloadProgress() });
		} catch (e) {
			process.stderr.write(`${progressOpen ? "\n" : ""}[host] ${how}: ${e.message}${none}\n`);
			process.exit(1);
		}
	} else if (!existsSync(distroOpt)) {
		process.stderr.write(`[host] --distro: no file ${distroOpt}\n`);
		process.exit(1);
	} else distro = distroOpt;
}
function downloadProgress() {
	const tty = process.stderr.isTTY;
	let shown = -1, started = false;
	return (p) => {
		if (p.stage === "download" && p.total) {
			const pct = Math.floor(100 * (p.loaded ?? 0) / p.total);
			if (!started) {
				started = true;
				process.stderr.write(`[host] downloading ${p.file} (${(p.total / 1048576).toFixed(1)} MiB) from ${p.url} to ${p.path}\n`);
			}
			if (tty && pct !== shown) {
				shown = pct;
				progressOpen = true;
				process.stderr.write(`\r\x1b[K[host] ${p.file}: ${pct}%`);
			}
		} else if (p.stage === "done" && started) {
			process.stderr.write(`${tty ? "\r\x1B[K" : ""}[host] ${p.file}: downloaded and verified\n`);
			progressOpen = false;
		}
	};
}
process.stderr.write(`[host] kernel ${rel(kernelPath)}, initrd ${useBundle ? "bundled" : initrdPath === "none" ? "none" : rel(initrdPath)}${distro ? `, distro ${/^https?:/.test(distro) ? distro : rel(distro)}` : ""}\n`);
const disks = [];
const diskSpecsOut = [];
const addDisk = async (arg) => {
	const ro = arg.endsWith(":ro") && !existsSync(arg);
	const spec = ro ? arg.slice(0, -3) : arg;
	if (!worker) disks.push(await openDisk(spec, {
		snapshot: flag("snapshot"),
		readOnly: ro
	}));
	else diskSpecsOut.push(/^https?:\/\//.test(spec) ? {
		kind: "http",
		url: spec,
		readOnly: ro
	} : {
		kind: "file",
		path: spec,
		snapshot: flag("snapshot"),
		readOnly: ro
	});
};
const diskCount = () => (distro ? 1 : 0) + disks.length + diskSpecsOut.length;
for (const spec of diskSpecs) await addDisk(spec);
const dataPath = opt("data");
const dataSizeArg = flag("data-size") ? opt("data-size") ?? "" : void 0;
const dataGiB = dataSizeArg === void 0 ? void 0 : Number(/^(\d+)(?:G|GiB)?$/i.exec(dataSizeArg)?.[1] ?? NaN);
if (dataGiB !== void 0 && !(dataGiB >= 4 && dataGiB <= 1024)) {
	process.stderr.write(`[host] --data-size: ${dataSizeArg || "(none)"} is not a whole number of GiB from 4 to 1024\n`);
	process.exit(1);
}
if (dataGiB !== void 0 && !dataPath) {
	process.stderr.write("[host] --data-size needs --data FILE\n");
	process.exit(1);
}
if (dataPath) {
	if (!existsSync(dataPath)) {
		const tplPath = opt("data-template") ?? (bundled.datadisk ? void 0 : path.join(root, "vendor/build/disk/kwdata.kwsparse.gz"));
		if (tplPath && !existsSync(tplPath)) {
			process.stderr.write(`[host] --data: no ${dataPath} and no template ${rel(tplPath)} (kernel/build.sh datadisk)\n`);
			process.exit(1);
		}
		const r = await createImageFromKwsparse(dataPath, tplPath ? readFileSync(tplPath) : bundled.datadisk);
		const size = dataGiB !== void 0 ? Math.max(r.size, dataGiB * 2 ** 30) : r.size;
		if (size > r.size) truncateSync(dataPath, size);
		process.stderr.write(`[host] data disk: created ${dataPath} (${size / 1048576} MiB) from ${tplPath ? rel(tplPath) : "the bundled template"}\n`);
	} else if (dataGiB !== void 0) process.stderr.write(`[host] --data-size: ${dataPath} exists and keeps its size (${statSync(dataPath).size / 1048576} MiB); grow it with truncate -s\n`);
	await addDisk(dataPath);
	process.stderr.write(`[host] data disk: ${dataPath} is /dev/wd${String.fromCharCode(96 + diskCount())}\n`);
}
const log = (m) => process.stderr.write(m + "\n");
const wisp = opt("net-wisp");
const mtu = opt("net-mtu");
const useNet = !flag("no-net");
const tsStatePath = opt("tailscale-state");
if (tsStatePath && existsSync(tsStatePath)) chmodSync(tsStatePath, 384);
const tsArgs = useNet ? tailscaleArgs(args, process.env) : void 0;
const tailscale = tsArgs && {
	...tsArgs,
	state: tsStatePath && existsSync(tsStatePath) ? JSON.parse(readFileSync(tsStatePath, "utf8")) : void 0
};
const onTailscale = (e) => {
	if (e.type === "authurl") log(`[tailscale] to log in, visit ${e.url}`);
	else if (e.type === "state" && tsStatePath) {
		writeFileSync(tsStatePath, JSON.stringify(e.state, null, 2) + "\n", { mode: 384 });
		chmodSync(tsStatePath, 384);
	}
};
const netSpec = useNet && (worker || tailscale) ? {
	kind: "net",
	backend: wisp ? {
		kind: "wisp",
		servers: wisp
	} : { kind: "direct" },
	hostLoopback: !wisp,
	mtu: mtu ? Number(mtu) : void 0,
	tailscale
} : void 0;
const net = !useNet || netSpec ? void 0 : new NetStack({
	backend: wisp ? wispBackend(wisp, { log }) : directBackend(),
	hostLoopback: !wisp,
	mtu: mtu ? Number(mtu) : void 0,
	log
});
if (restorePath && restore) process.stderr.write(`[host] restoring ${rel(restorePath)} (${restore.memory.byteLength / 1048576} MiB${(restore.cpus ?? 1) > 1 ? `, ${restore.cpus} CPUs` : ""})\n`);
const sizeOpt = opt("size")?.match(/^(\d+)x(\d+)$/);
const consoleSize = sizeOpt ? {
	cols: Number(sizeOpt[1]),
	rows: Number(sizeOpt[2])
} : process.stdout.isTTY ? {
	cols: process.stdout.columns,
	rows: process.stdout.rows
} : void 0;
const displayArg = args.find((a) => a.startsWith("--display="))?.slice(10).match(/^(\d+)x(\d+)(?:@(\d+))?$/);
if (args.some((a) => a.startsWith("--display=")) && !displayArg) {
	process.stderr.write("[host] --display=WxH[@DPI]: expected a size such as 1280x720 or 1280x720@96\n");
	process.exit(1);
}
const displaySize = displayArg ? {
	width: Number(displayArg[1]),
	height: Number(displayArg[2]),
	dpi: displayArg[3] ? Number(displayArg[3]) : void 0
} : void 0;
const sound = cliSound(opt("sound-wav"), flag("sound"), log);
let soundIn;
try {
	soundIn = cliSoundIn(opt("sound-in-wav"), flag("sound-in"), log);
} catch (e) {
	process.stderr.write(`[host] --sound-in-wav: ${e?.message ?? e}\n`);
	process.exit(1);
}
const cameraArg = args.find((a) => a === "--camera" || a.startsWith("--camera="));
if (cameraArg && cameraArg !== "--camera" && cameraArg !== "--camera=h264") {
	process.stderr.write(`[host] ${cameraArg}: --camera or --camera=h264\n`);
	process.exit(1);
}
const camera = cliCamera(cameraArg === "--camera=h264" ? "h264" : !!cameraArg, log);
const mounts = {};
for (const [i, a] of args.entries()) {
	if (a !== "--mount") continue;
	const m = /^(.+?):(\/[^:]*)(?::(ro|rw))?$/.exec(args[i + 1] ?? "");
	if (!m) {
		process.stderr.write(`[host] --mount HOSTDIR:GUESTPATH[:ro], not ${JSON.stringify(args[i + 1] ?? "")}\n`);
		process.exit(1);
	}
	const dir = path.resolve(m[1]);
	if (!existsSync(dir) || !statSync(dir).isDirectory()) {
		process.stderr.write(`[host] --mount: ${rel(dir)} is not a directory\n`);
		process.exit(1);
	}
	mounts[m[2]] = {
		fs: nodeFs(dir),
		readOnly: m[3] === "ro"
	};
}
if (Object.keys(mounts).length && flag("no-vsock")) {
	process.stderr.write("[host] --mount needs vsock (the 9p server and kwtty run over it); drop --no-vsock\n");
	process.exit(1);
}
const forwards = [];
for (const [i, a] of args.entries()) {
	if (a !== "--forward") continue;
	const m = /^(\d+):(\d+)$/.exec(args[i + 1] ?? "");
	const host = Number(m?.[1]), guest = Number(m?.[2]);
	if (!m || host < 1 || host > 65535 || guest < 1 || guest > 65535) {
		process.stderr.write(`[host] --forward HOSTPORT:GUESTPORT (ports 1 to 65535), not ${JSON.stringify(args[i + 1] ?? "")}\n`);
		process.exit(1);
	}
	forwards.push({
		host,
		guest
	});
}
if (flag("wasi") && flag("no-vsock")) {
	process.stderr.write("[host] --wasi needs vsock (kwwasi connects over it); drop --no-vsock\n");
	process.exit(1);
}
if (forwards.length && flag("no-vsock")) {
	process.stderr.write("[host] --forward needs vsock (kwtty connects in the guest); drop --no-vsock\n");
	process.exit(1);
}
const runPty = !!runCmd && !!process.stdin.isTTY && !!process.stdout.isTTY;
let consoleTail = Buffer.alloc(0);
const CONSOLE_TAIL_BYTES = 65536;
const RUN_START_TIMEOUT_MS = 12e4;
const RUN_POWEROFF_TIMEOUT_MS = 3e4;
let runStatus;
let runReason = "";
let kernelExited = false;
const interactive = process.stdin.isTTY && !scripted && !runCmd;
let vm;
let vmReady;
const booted = new Promise((r) => vmReady = r);
const servers = [];
for (const f of forwards) {
	const server = createServer({
		allowHalfOpen: true,
		pauseOnConnect: true
	}, (sock) => void forward(sock, f.guest));
	try {
		await new Promise((resolve, reject) => {
			server.once("error", reject);
			server.listen(f.host, "127.0.0.1", () => resolve());
		});
	} catch (e) {
		process.stderr.write(`[host] --forward ${f.host}:${f.guest}: ${e.message}\n`);
		process.exit(1);
	}
	server.on("error", (e) => log(`[host] forward ${f.host}: ${e.message}`));
	server.unref();
	servers.push(server);
	log(`[host] forwarding 127.0.0.1:${f.host} to the guest's 127.0.0.1:${f.guest}`);
}
async function forward(sock, guestPort) {
	sock.on("error", () => {});
	let gs;
	try {
		gs = await (await booted).connect(guestPort);
	} catch (e) {
		log(`[host] forward to guest port ${guestPort}: ${e.message}`);
		sock.resetAndDestroy();
		return;
	}
	const writer = gs.writable.getWriter();
	const reader = gs.readable.getReader();
	sock.on("close", (hadError) => {
		if (hadError) writer.abort().catch(() => {});
		else gs.close().catch(() => {});
	});
	sock.on("data", (chunk) => {
		sock.pause();
		writer.write(new Uint8Array(chunk)).then(() => sock.resume(), () => sock.destroy());
	});
	sock.on("end", () => void writer.close().catch(() => {}));
	sock.resume();
	try {
		for (;;) {
			const r = await reader.read();
			if (r.done) break;
			if (!sock.write(r.value)) await new Promise((resolve) => sock.once("drain", resolve).once("close", resolve));
		}
		sock.end();
	} catch {
		sock.resetAndDestroy();
	}
}
try {
	const common = {
		kernel: module,
		initrd,
		cmdline,
		memoryMiB,
		zram,
		zswap,
		consoleSize,
		log,
		jit: !flag("no-jit"),
		aslr: flag("aslr"),
		codeCacheMiB: codeCacheArg === void 0 ? void 0 : Number(codeCacheArg),
		cpus: smpCpus,
		onOutput: runCmd ? (bytes) => {
			consoleTail = Buffer.concat([consoleTail, bytes]);
			if (consoleTail.length > CONSOLE_TAIL_BYTES) consoleTail = consoleTail.subarray(-65536);
		} : (bytes) => process.stdout.write(bytes),
		display: displaySize ?? (flag("display") || flag("gpu")),
		gpu: flag("gpu"),
		onDisplay: (m) => log(m ? `[host] display: ${m.width}x${m.height}, stride ${m.stride}` : "[host] display: closed"),
		onInput: (s) => log(`[host] evdev: keyboard ${s.keyboard ? "open" : "closed"}, mouse ${s.mouse ? "open" : "closed"}, tablet ${s.tablet ? "open" : "closed"}`),
		sound: sound.option,
		soundIn: soundIn.option,
		camera: camera.option,
		vsock: !flag("no-vsock"),
		shm: flag("shm") || flag("wasi"),
		wasmPrograms: flag("no-wasm-programs") ? false : { spinUs: 20 },
		serial: flag("serial") ? { attach: [new FakeSerialBackend()] } : void 0,
		bluetooth: flag("bluetooth") ? { attach: new VirtualLeController({
			central: new FakeGattCentral([fakeDemoPeripheral()]),
			address: "02:6B:77:62:74:01",
			label: "Fake Bluetooth"
		}) } : void 0,
		usb: flag("usb") ? { attach: [new FakeUsbBackend()] } : void 0,
		mounts,
		restore,
		distro,
		profile,
		onTailscale
	};
	vm = worker ? await createKernelOn(prestarted ? {
		...cliPlatform,
		spawnWorker: () => prestarted
	} : cliPlatform, {
		...common,
		worker: true,
		disks: diskSpecsOut,
		net: netSpec,
		shared: workerTransport === "messages" ? false : workerTransport === "shared" ? true : void 0,
		transferRestore: true
	}) : await createKernelOn(cliPlatform, {
		...common,
		disks,
		net: net ?? netSpec
	});
	if (worker) log(`[host] kernel worker: input and frames by ${vm.transport === "shared" ? "shared memory" : "messages"}`);
	if (vm.distro) log(`[host] distro: ${/^https?:/.test(vm.distro.name) ? vm.distro.name : rel(vm.distro.name)} is /dev/wda (${vm.distro.fs}, label ${vm.distro.label}, ${(vm.distro.size / 1048576).toFixed(1)} MiB, read-only)`);
	if (flag("wasi")) serveWasiPrograms(vm.vsock, {
		log,
		shm: vm.shm
	});
	vmReady(vm);
} catch (e) {
	process.stderr.write(`[host] boot failed: ${e.stack ?? e}\n`);
	process.exit(1);
}
const local = vm instanceof KernelInstance ? vm : void 0;
if (!sizeOpt && process.stdout.isTTY) process.stdout.on("resize", () => vm.resize(process.stdout.columns, process.stdout.rows));
if (runCmd) runProgram(runCmd);
else if (interactive) {
	process.stdin.setRawMode(true);
	process.stdin.on("data", (d) => {
		if (d.includes(29)) {
			process.stderr.write("\n[host] Ctrl-] pressed, exiting\n");
			finish({
				code: 0,
				reason: "user quit",
				kind: "stopped"
			});
		}
		vm.write(new Uint8Array(d));
	});
} else if (scripted) {
	const parts = scripted.replace(/\\n/g, "\n").replace(/\^C/g, "").split(/\{([\d.]+|sync|(?:fb|save|suspend|key|rel|btn|wheel|abs|abtn|awheel)=[^}]+)\}/);
	let at = Number(opt("input-delay", "0")) * 1e3;
	parts.forEach((p, i) => {
		if (i % 2 && p === "sync") setTimeout(requestSync, at);
		else if (i % 2 && p.startsWith("fb=")) setTimeout(() => void dumpFrame(p.slice(3)), at);
		else if (i % 2 && p.startsWith("save=")) setTimeout(() => void saveSnapshot(p.slice(5), false), at);
		else if (i % 2 && p.startsWith("suspend=")) setTimeout(() => void saveSnapshot(p.slice(8), true), at);
		else if (i % 2 && /^(key|rel|btn|wheel|abs|abtn|awheel)=/.test(p)) setTimeout(() => injectInput(p), at);
		else if (i % 2) at += Number(p) * 1e3;
		else if (p) setTimeout(() => vm.write(p), at);
	});
} else if (!process.stdin.isTTY) process.stdin.on("data", (d) => vm.write(new Uint8Array(d)));
async function runProgram(cmd) {
	const opts = {
		user: userArg,
		cwd: runCwd,
		timeout: RUN_START_TIMEOUT_MS
	};
	let signalled = false;
	for (const [sig, code] of [["SIGINT", 130], ["SIGTERM", 143]]) process.on(sig, () => {
		if (signalled) return finish({
			code,
			reason: `${sig} again`,
			kind: "stopped"
		});
		signalled = true;
		process.stderr.write(`[host] ${sig}: powering the guest off; again to quit at once\n`);
		powerOff(code, `--run: ${sig}`, false);
	});
	let end;
	try {
		if (runPty) {
			const pty = await vm.spawn("/bin/sh", ["-c", cmd], {
				...opts,
				cols: consoleSize?.cols || void 0,
				rows: consoleSize?.rows || void 0
			});
			process.stdin.setRawMode(true);
			process.stdin.on("data", (d) => {
				if (d.includes(29)) {
					process.stderr.write("\n[host] Ctrl-] pressed, exiting\n");
					finish({
						code: 130,
						reason: "user quit",
						kind: "stopped"
					});
				}
				pty.write(new Uint8Array(d)).catch(() => {});
			});
			if (!sizeOpt) process.stdout.on("resize", () => pty.resize(process.stdout.columns, process.stdout.rows));
			const out = copyTo(pty.output, process.stdout);
			end = await pty.ended;
			await out;
		} else {
			const p = await vm.spawn("/bin/sh", ["-c", cmd], {
				...opts,
				pty: false
			});
			const stdin = p.stdin.getWriter();
			process.stdin.on("data", (d) => {
				process.stdin.pause();
				stdin.write(new Uint8Array(d)).then(() => process.stdin.resume(), () => {});
			});
			process.stdin.on("end", () => void stdin.close().catch(() => {}));
			const broken = () => p.kill("SIGPIPE");
			const outs = [copyTo(p.stdout, process.stdout, broken), copyTo(p.stderr, process.stderr, broken)];
			end = await p.ended;
			await Promise.all(outs);
		}
	} catch (e) {
		if (kernelExited || runStatus !== void 0) return;
		const tail = e.code === "ETIMEDOUT" ? consoleTail.toString("utf8") : "";
		process.stderr.write(`[host] --run: ${e.message}\n` + (tail ? `[host] the guest's console:\n${tail}${tail.endsWith("\n") ? "" : "\n"}` : ""));
		return powerOff(125, "--run: the command could not be started");
	}
	if (kernelExited) return;
	if (end.type === "exit") return powerOff(end.code, `--run: the command exited with ${end.code}`);
	if (end.type === "signal") return powerOff(128 + end.signal, `--run: signal ${end.signal} ended the command`);
	await Promise.race([vm.exited, new Promise((r) => setTimeout(r, 5e3))]);
	if (!kernelExited) return powerOff(125, "--run: the connection to the command was lost");
}
async function copyTo(rs, out, broken) {
	const r = rs.getReader();
	let failed = false;
	out.on("error", () => failed = true);
	try {
		for (let c = await r.read(); !c.done && !failed; c = await r.read()) {
			if (out.write(c.value)) continue;
			await new Promise((resolve) => {
				const done = () => {
					out.off("drain", done);
					out.off("error", done);
					resolve();
				};
				out.on("drain", done);
				out.on("error", done);
			});
		}
	} catch {}
	if (failed) {
		broken?.();
		await r.cancel().catch(() => {});
	}
}
async function powerOff(status, reason, flush = true) {
	if (runStatus !== void 0) return;
	runStatus = status;
	runReason = reason;
	if (flush) await Promise.all([process.stdout, process.stderr].map((s) => new Promise((r) => s.write("", r))));
	vm.exec("poweroff", [], {
		user: "root",
		timeout: 1e4
	}).catch(() => {});
	setTimeout(() => {
		log(`[host] --run: no power off within ${RUN_POWEROFF_TIMEOUT_MS / 1e3} s; syncing and stopping the guest`);
		vm.sync({ timeout: 5e3 }).finally(() => void vm.stop({
			code: status,
			reason
		}));
	}, RUN_POWEROFF_TIMEOUT_MS).unref();
}
let snapshotWrite = null;
function saveSnapshot(file, stop) {
	const p = (snapshotWrite ?? Promise.resolve()).then(() => writeSnapshot(file, stop));
	snapshotWrite = p;
	return p;
}
async function writeSnapshot(file, stop) {
	const t = performance.now();
	const persist = async (snap, signal) => {
		const tSnap = performance.now() - t;
		const bytes = encodeSnapshot(snap);
		const tmp = `${file}.${process.pid}.tmp`;
		try {
			await writeFile(tmp, bytes, {
				flush: true,
				signal
			});
			signal?.throwIfAborted();
			renameSync(tmp, file);
		} catch (e) {
			rmSync(tmp, { force: true });
			throw e;
		}
		process.stderr.write(`\n[host] snapshot: ${file}, ${(bytes.length / 1048576).toFixed(1)} MiB of ${snap.memory.byteLength / 1048576} MiB (${((snap.freeBytes ?? 0) / 1048576).toFixed(0)} MiB free left out, parked and copied in ${tSnap.toFixed(0)} ms, written in ${(performance.now() - t - tSnap).toFixed(0)} ms)\n`);
	};
	try {
		if (stop) await vm.snapshot({
			commit: persist,
			commitTimeoutMs: 6e5
		});
		else await persist(await vm.snapshot());
	} catch (e) {
		process.stderr.write(`\n[host] snapshot failed: ${e.message}\n`);
	}
}
function requestSync() {
	const t = performance.now();
	process.stderr.write("\n[host] sync requested\n");
	vm.sync({ timeout: 1e4 }).then((ok) => process.stderr.write(ok ? `[host] sync: block flush after ${(performance.now() - t).toFixed(0)} ms\n` : "[host] sync: no block flush within 10 s\n"));
}
function injectInput(token) {
	const ev = vm.evdev;
	const [what, arg = ""] = token.split("=", 2);
	const note = (msg, ok) => void process.stderr.write(`[host] evdev: ${msg}${ok ? "" : " (dropped: not open)"}\n`);
	if (!ev) return note(`${token} without --display`, false);
	const [a, state] = arg.split(":");
	if (what === "key") {
		const code = /^\d+$/.test(a) ? Number(a) : domCodeToLinux(a);
		if (code === void 0) return void process.stderr.write(`[host] evdev: unknown key ${a}\n`);
		const downs = state === void 0 ? [true, false] : [state === "1"];
		for (const d of downs) note(`key ${code} ${d ? "down" : "up"}`, ev.key(code, d));
	} else if (what === "btn" || what === "abtn") {
		const code = a === "left" ? BTN_LEFT : a === "right" ? BTN_RIGHT : a === "middle" ? BTN_MIDDLE : Number(a);
		const downs = state === void 0 ? [true, false] : [state === "1"];
		const tablet = what === "abtn";
		for (const d of downs) note(`${tablet ? "tablet " : ""}button ${code} ${d ? "down" : "up"}`, tablet ? ev.tabletButton(code, d) : ev.button(code, d));
	} else if (what === "abs") {
		const m = vm.display?.mode ?? displaySize ?? {
			width: 640,
			height: 480
		};
		const [x, y] = arg.split(",").map((v, i) => v.endsWith("%") ? Number(v.slice(0, -1)) / 100 : (Number(v) + .5) / ((i ? m?.height : m?.width) ?? 1));
		note(`tablet to ${arg} (${x.toFixed(5)}, ${y.toFixed(5)})`, ev.moveTo(x, y));
	} else if (what === "awheel") note(`tablet wheel ${Number(arg)}`, ev.tabletWheel(Number(arg)));
	else if (what === "rel") {
		const [dx = 0, dy = 0] = arg.split(",").map(Number);
		note(`motion ${dx},${dy}`, ev.move(dx, dy));
	} else if (what === "wheel") note(`wheel ${Number(arg)}`, ev.wheel(Number(arg)));
}
async function dumpFrame(file) {
	const f = local ? local.frame() : await vm.readFrame();
	if (!f) {
		process.stderr.write(`\n[host] fb: no frame for ${file} (${vm.display ? "no program has /dev/fb0 open" : "no --display"})\n`);
		return;
	}
	writeFileSync(file, frameToPpm(f));
	process.stderr.write(`\n[host] fb: wrote ${file} (${f.width}x${f.height})\n`);
}
function printKwemuStats(k) {
	const base = 437, ic = Math.max(k.icount, 1);
	const w = (i) => k.words[i] ?? 0, jx = (i) => w(base + i);
	process.stderr.write(`[kwemu] instret=${k.icount} compiled insns=${(w(203) * 100 / ic).toFixed(2)}% handbacks=${w(204)}\n`);
	process.stderr.write(`[kwemu-exits] entries=${jx(0)} handbacks=${jx(1)} side=${jx(2)} (region ${jx(25)}) direct=${jx(3)} jalr=${jx(4)} stop=${jx(24)}\n`);
	process.stderr.write(`[kwemu-jx] ${k.words.slice(base, 501).join(" ")}\n`);
	process.stderr.write(`[kwemu-free] grow=${jx(59)} exit_grow=${jx(60)} clock=${jx(61)} ring=${jx(62)} other=${jx(63)}\n`);
	process.stderr.write(`[kwemu-stats] lookups_slow=${w(0)} revalidated=${w(1)} decoded=${w(2)} resets=${w(3)} blocks=${w(4)} insns/block=${(w(5) / Math.max(w(4), 1)).toFixed(2)} single_steps=${w(6)} walks r/w/x=${w(7)}/${w(8)}/${w(9)} generic=${w(10)}\n`);
}
let finishing = false;
function finish(res) {
	if (!profileFile) return finishNow(res);
	if (finishing) return;
	finishing = true;
	Promise.race([vm.profile(), new Promise((r) => setTimeout(r, 5e3))]).then(async (report) => {
		if (report && profileRoot) {
			const top = path.resolve(profileRoot);
			await symbolizeProfile(report, (p) => {
				const f = path.resolve(top, `.${p}`);
				return f.startsWith(top + path.sep) && existsSync(f) && statSync(f).isFile() ? readFileSync(f) : void 0;
			});
		}
		if (!report) process.stderr.write("[host] profile: no report\n");
		else {
			writeFileSync(profileFile, `${JSON.stringify(report, null, 1)}\n`);
			process.stderr.write(`${formatProfile(report)}\n[host] profile: ${profileFile} (${report.rows.length} rows)\n`);
		}
		finishNow(res);
	}, (e) => {
		process.stderr.write(`[host] profile: ${e?.message ?? e}\n`);
		finishNow(res);
	});
}
function finishNow(res) {
	if (interactive || runPty) process.stdin.setRawMode(false);
	sound.close(flag("stats") ? vm.stats().sound : void 0);
	soundIn.close(flag("stats") ? vm.stats().soundIn : void 0);
	camera.close(flag("stats") ? vm.stats().camera : void 0);
	if (flag("stats")) {
		const s = vm.stats();
		process.stderr.write(`[host] ${path.basename(kernelPath)} (${moduleIsMemory64(module) ? "memory64" : "32-bit memory"}), compile ${tCompile.toFixed(0)} ms, ran ${(s.uptimeMs / 1e3).toFixed(2)} s, switches ${s.switches}, idles ${s.idles}, yields ${s.yields}\n`);
		if (s.display) process.stderr.write(`[host] display: ${s.display.attaches} attaches (opens and mode changes), ${s.display.detaches} closes\n`);
		if (s.gpu) process.stderr.write(`[host] gpu: ${s.gpu.commands} commands (${s.gpu.errors} errors), ${s.gpu.transfers} transfers (${(s.gpu.transferBytes / 1048576).toFixed(1)} MiB copied), ${s.gpu.flushes} flushes, ${s.gpu.cursor} cursor\n`);
		if (s.evdev) process.stderr.write(`[host] evdev: ${s.evdev.delivered} events delivered, ${s.evdev.dropped} dropped\n`);
		const jitLine = (who, j) => process.stderr.write(!j.requested ? `[host] ${who}: not in this kernel\n` : !j.enabled ? `[host] ${who}: off\n` : `[host] ${who}: ${j.compiled} compiled, ${j.live} live (max ${j.maxLive}), ${j.freed} freed, ${j.failed} failed, ${j.compileMs.toFixed(0)} ms compiling ${(j.bytes / 1024).toFixed(0)} KiB (longest ${j.maxCompileMs.toFixed(2)} ms); ` + (j.collected < 0 ? "collection not tracked\n" : `${j.collected} collected, ${j.retained} freed but uncollected (max ${j.maxRetained}), ${j.gcNudges} GC nudges, ${j.refused} refused\n`));
		jitLine("jit", s.jit);
		s.jitCpus?.forEach((j, i) => jitLine(`jit cpu${i}`, j));
		if (s.kwemuCpus) s.kwemuCpus.forEach((k, i) => {
			if (!k) return;
			process.stderr.write(`[kwemu] cpu${i}:\n`);
			printKwemuStats(k);
		});
		else if (s.kwemu) printKwemuStats(s.kwemu);
		if (diskCount()) {
			const b = s.block;
			process.stderr.write(`[host] block: ${b.reads} reads (${(b.bytesRead / 1048576).toFixed(1)} MiB), ${b.writes} writes (${(b.bytesWritten / 1048576).toFixed(1)} MiB), ${b.flushes} flushes, ${b.discards} discards, ${b.async} async\n`);
		}
	}
	process.stderr.write(`[host] kernel exited: ${res.reason} (code ${res.code})\n`);
	process.exit(res.code);
}
if (timeout > 0) setTimeout(() => finish({
	code: 124,
	reason: `timeout after ${timeout}s`,
	kind: "stopped"
}), timeout * 1e3);
vm.exited.then(async (res) => {
	kernelExited = true;
	await snapshotWrite;
	if (runCmd && runStatus === void 0 && res.code === 0) return finish({
		...res,
		code: 125,
		reason: `${res.reason}; --run: the guest powered off before the command ended`
	});
	finish(runStatus !== void 0 && (res.code === 0 || res.code === runStatus) ? {
		...res,
		code: runStatus,
		reason: `${res.reason}; ${runReason}`
	} : res);
});
export {};
