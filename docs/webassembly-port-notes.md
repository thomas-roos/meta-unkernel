# WebAssembly port: notes on causes and traps

What cost time to find out, by topic, so that nobody has to find it out again.
The decisions and their reasons are in
[webassembly-decisions.md](webassembly-decisions.md). Found in December 2026;
versions move on, so check before relying on a detail.

## Toolchain and recipes

- Function addresses start at 1 in WebAssembly, so a program's first signal
  handler equals `SIG_IGN` and never runs. The compiler wrapper links with
  `--table-base=16`.
- lld turns a call with the wrong signature into a trap at run time: read its
  "function signature mismatch" warnings.
- lld drops data nobody refers to. ZDoom's class tables need `--no-gc-sections`.
- `clang` calls `__main_argc_argv`, so `main(void)` needs the C library's
  fallback, which has to come before other libraries in the link.
- An archive that stands for a shared library carries `WASM-NEEDED:-lfoo`, which
  the wrapper follows as a linker follows `DT_NEEDED`.
- `bulk-memory` implies `bulk-memory-opt` in LLVM. `-mno-bulk-memory-opt` turns
  off both, and the compiler then silently removes thread-local storage.
- A bbappend for perlcross also changes perl-native and with it LLVM and every
  native recipe. Settings for wasm32 go into `wasm32-arch.bbclass`.
- `RDEPENDS:remove:pn-x` acts at packaging only; write `RDEPENDS:x:remove`.
- Packages without files are dropped, but others still name them: `ALLOW_EMPTY`.
- BitBake's server can miss a change in a class: `bitbake -m`, then check with
  `bitbake-getvar -r <recipe> --value do_install`.
- Never copy over files in `tmp/sysroots-components`: they are links to BitBake's
  own files.
- Do not change a patch of the layer while a build runs that has not fetched it:
  the wrong content would go into the shared state under the old hash.

## C library: fork(), setjmp(), memory

- "Maximum call stack size exceeded" with a repeating stack is not recursion. A
  function on the stack is missing in the list for Asyncify, so everything is
  rewound to its first call.
- `setjmp()` cannot be found by the buffer's address: bash copies the buffer. The
  state has an id inside it.
- `__wasm_loop()` must have no stack of its own. When clang inlined helpers into
  it, a child of a child overwrote its parent's variables.
- The heap must not grow over a page that `mmap()` put right behind it. This
  damaged the heap of any program, and showed up as a failing OpenSSL test.
- `select()` writes as many bits as asked for, not a whole `fd_set`: perl's sets
  are shorter, and its heap was damaged.
- A signal can cut any call short, also the pipe that carries a fork's memory.
- Exceptions and Asyncify exclude each other: C++ programs use `posix_spawn()`.
- One `fork()` or `setjmp()` in a large program with calls through pointers takes nearly all of its
  functions: 65985 in GZDoom, for the crash handler's `fork()` and libvpx's `setjmp()`, 65 MB
  instead of 35. With `-mno-fork` among the linker's flags nothing is prepared: `fork()` fails
  with ENOSYS, `setjmp()` returns 0 and `longjmp()` ends the program. `popen()` and `system()`
  work. Tests: `nofork-test`.
- One transfer goes at most as far as the window between program and kernel. The
  C library does 128 KiB at a time; code that ignores short writes then loses data.
- Open: `dmesg` asks for the whole log at once. With 24 CPUs in a kernel built for
  32 it failed with "klogctl: Argument list too long", with 16 it worked. Likely the
  log is larger than the window then; the C library has to shorten that call too.
- A signal that would interrupt a call may only do so for a call that would wait:
  BusyBox's `read` starts over and loses what it has read.
- Structures have the kernel's layout for arm64: `struct input_event` has 24
  bytes, although musl would choose the short one.
- Python guesses its stack from `pthread_getattr_np()`; a wrong size made it put
  off freeing objects.

## Threads

- musl turns its locks off when the last thread but one ends, and that thread
  still gives back memory afterwards. The lock of `mmap()` is one of its own.
- V8 checks `memory.copy` and `memory.fill` against a size that a thread may not
  have heard of when another one just grew the memory: rare "memory access out of
  bounds". The memory is grown once before the first extra thread, by 512 MiB more
  than is in use.
- Not to 4 GiB: Chrome limits each tab to 32 GiB of writable memory, also of
  memory nobody touched. With seven such programs the tab was gone.
- `setuid()` and the like must reach all threads: the changes are in a list that
  each thread works off before its next call.
- A C program may give `pthread_create()` a function that returns nothing, which
  is a trap in WebAssembly. `__clone()` looks at its type.
- A thread's last call has to bring its carrier back from the kernel, or after
  some 150 threads no new one starts.
- Threads in a test must start at one barrier, or they hardly overlap and a
  program without a lock counts right too.

## Kernel and host

- A page has 1 TiB of address space for all memories (V8's sandbox). Each takes
  8 GiB of it, whatever its size: 128 fit. Chrome from Flathub runs with
  `--disable-features=WebAssemblyTrapHandler`, there it is 4 GiB. **So test in a
  Chrome with that feature on**, as visitors have it: a build of an image that
  worked in the one from Flathub failed 343 times to start a program.
  - The memory of a program that ended stays until V8 collects the garbage of the
    worker that ran it. With so small a heap that hardly ever happens. An
    ArrayBuffer of 256 MiB only starts a collection, which goes on when the thread
    waits for messages; one of 8 GiB, which V8 cannot give, does it at once.
    Doing that after each program made starts 5 times slower.
  - Now (patch 0016) all programs' gates are in one memory, idle workers forget
    theirs when there is no room, and with 16 programs or more each does when its
    program ends.
  - Only idle workers can be told. So get the memory first, and take the worker for
    the new program after that. In v0.3.0+git-6656134 it was the other way round:
    with 2 CPUs 19 of 6000 starts failed ("Segmentation fault"), each after 1.5 s,
    as one worker ran all programs and had all their memories. With 24 CPUs it did
    not show, so **test with 2 CPUs too**. Corrected: 0 of 12000, with 2 and 4 CPUs.
  - BitBake runs at most 8 tasks (`guest.conf`), which is as fast as 24.
  - To look: count the areas without access in `/proc/<pid>/maps` of the tab.

- A program's window needs a block of 256 KiB. With a full file cache 3 of 4
  starts failed; a pool of 16 such blocks solved it.
- Many large programs sent to the host at the same time gave "Out of memory",
  which was the host's limit for programs on their way: they are sent one by one.
- `execve()` and a killed program must not cost the worker. A new one takes 25 ms.
- The end of a program is a real trap and no JavaScript exception, which a C++
  `catch (...)` would catch.
- A program that computes used no CPU time, as its task sleeps: the kernel adds
  it. perl's Benchmark never ended without this.
- A program that computes hears a signal at its next call only. `SIGKILL` works
  at once.
- Which signals are blocked is known in the program only. The exception are those of a
  `signalfd()`: the kernel blocks them too, as only a pending signal can be read there.
  Weston ended without any message when `signalfd()` failed.

## Tried and dropped

- Memory of a `fork()` through shared memory instead of a pipe: the parent is back
  sooner, the child later, nothing gained in a shell. The pages cross two cores
  either way.
- Helper processes kept ready: a start of the helper is only 60 us of about 2 ms.
- C++ from Zig's libraries, own recipes for SDL2 and libc++: OE-Core's recipes
  build for the architecture.
- SQLite's WAL needs shared memory: it is built without, as BitBake's hash server
  died of it and only 11 % of the shared state matched.

## Shared memory between programs

`mmap()` with `MAP_SHARED` works in programs that are linked with `-mshared-mmap`
(`LDFLAGS:append:wasm32 = " -mshared-mmap"`), and in all programs with a library that is. In others it fails for a file, and shared
anonymous memory is private after a `fork()`.

- The program gets the guest's memory as a second one. Binaryen's new pass `map-memory`
  sends each access from 2 GiB there, through a table with a word for each page. The own
  memory ends at 2 GiB then.
- The kernel (kwprog) finds the pages with an `mmap()` of its own, keeps a reference to
  each and gives the mapping itself back. So shared memory, files and buffers of a device
  are all the same to it, and `fork()` only takes more references.
- Price: Python 1.2 to 1.65 times slower, busybox about 1.5 times, and programs 1.8 times
  as large (1.25 times with gzip). So only programs that need it get it.
- Speed of shared memory: `memcpy()` and `memset()` as fast as in the own memory (64 MiB
  in 4 ms), int by int 29 ms instead of 4. 2000 turns with semaphores between two
  processes: 2.2 ms.
- `read()` and `write()` with such an address go by a copy; other calls that get one fail
  with `EFAULT`.
- Decided on 2026-12-31: such a program can reach all of the guest's memory, though that
  weakens the separation between programs and the kernel. Weston needs it.
- A killed program's thread goes on for a moment, and no browser tells when it is gone.
  The kernel keeps its pages for one more second.
- Tests: `shared-test` in `musl-wasm-tests`. The pass was checked with 1,000,000 random
  accesses of 59 kinds against the same program with one large memory.

## Addresses inside structures

- A call's arguments are copied for the kernel, and what they point to. An address inside
  such a structure is one of the program's own memory, where the kernel cannot read: the
  call fails with `EFAULT`, or the program says something unrelated (Weston: "no drm device
  found"). Known ones: nearly all `ioctl()`s of graphics devices, `SO_ATTACH_FILTER`
  (libudev's monitor, so libinput), `FS_IOC_FIEMAP`.
- `src/mman/wasm32/indirect.c` has a table of the graphics ones: where the address is, where
  the length, how large an element. The arrays go through a buffer that is both mapped in
  the process and shared with the program. So it works only with `-mshared-mmap`.
- A new driver's own `ioctl()`s need lines in that table. It has those of virtio-gpu.
- Three have a `size_t` or a `long` in them (`VERSION`, `GET_UNIQUE`, `WAIT_VBLANK`): the
  kernel's structure is larger, and so the number of the call is another one.

## Weston

- To find out why it stops: `--log=FILE`, and its standard error for failed assertions.
  A missing system call often ends it without a message.
- A static program needs no package of a library, so the library's data is missing in the
  image: libinput's quirks and fontconfig's configuration are named in our bbappend.
- OE-Core makes the links in `/etc/rc5.d` only with the distro feature `sysvinit`, which is
  not there with `INIT_MANAGER = "mdev-busybox"`. The scripts are installed, but never run.
- sysfs prints the bits of an input device in words of a `long`. udev read them with its
  32-bit one: the mouse was a keyboard, and the keyboard nothing (kernel patch 0013).
- libevdev and libinput have copies of the kernel's `linux/input.h`. As musl said that its time
  has 64 bits (`__USE_TIME_BITS64`), they took the 16 bytes of an event on a 32-bit kernel and
  not the 24 of this one: reads fail with EINVAL, and libinput gives the mouse up without a
  message. musl no longer says it (musl patch 0006).
- The command line's `--gpu --display=WxH` is enough to test all but GL. A picture of the
  display: `--input "{4}COMMAND\n{20}{fb=FILE.ppm}"` (not together with `--run`).

## GZDoom

- Tested in Chrome on 2026-12-31: Freedoom's first map at 1280x720 with 28 frames per second,
  the same as the aarch64 build next to it. The game sleeps about twice for each frame: for
  the driver's tick of 60 Hz and for the page's GPU to finish the frame. One that takes a
  little more than 16.7 ms in all is shown with every second tick. That is in the driver and
  the page, not in the program. Not measured: how long the GPU itself takes.
- An object among variable arguments: WebAssembly passes its address where other ABIs pass a
  small one like its value. GZDoom gave `DrawTexture()` a colour that way, and the images of the
  status bar were missing. `-Wclass-varargs` finds such places.
- SDL2 loads libdrm and libgbm by name unless built with `SDL_KMSDRM_SHARED=OFF`; the message is
  only "KMSDRM not available".
- To test keys with an automated browser, hold them for some time: a key that goes down and up
  within one step of the game (1/35 s) does nothing.

## dlopen()

A program is static, so nothing can be loaded into it. What it loads by name can be linked
in: `-mdlopen=libNAME.so.1` among the linker's flags, once for each library. `dlopen()`
finds it by its file's name, whatever the path and the version, and `dlsym()` what it
exports. A library can be linked with it as well, for what it loads itself: the programs with
this library get it then. Two libraries that export the same name do not go together: the first one wins.
Tests: `dlopen-test` in `musl-wasm-tests`.

## Shared libraries

A `libNAME.so` is an archive with one object file, and each program has the parts of it that
it uses. What ELF does at run time has to be right in that file:

- Hidden symbols are made local to it (`wasm-localize.py`). Weston and Mesa both have a hidden
  `os_create_anonymous_file()` with other arguments: without this one of them got the other's.
  Symbols that only a version script hides stay visible.
- `wasm-ld -r` refuses a thread's variable of another library, as Mesa's `libEGL` has one of
  `libgallium`. The script gives such references another type for that link and changes it
  back. One line in lld would do instead (for upstream): in `scanRelocations()`, no "cannot be
  used against an undefined symbol" with `ctx.arg.relocatable`. We do not patch lld, as that
  builds all of LLVM again.
- What `DT_NEEDED` says is in a section of its own ("WASM-NEEDED"), with `-lc++` for a library
  in C++, as a C program can use it, and what the linker has to do for the programs with it.

- `wasm-ld` counts functions that have a debug name but no symbol, and does not write their names
  (`numNamedFunctions()` in `lld/wasm/SyntheticSections.cpp`, for upstream). Binaryen then says
  "unexpected end of input". `wasm-localize.py --names` corrects the number. Seen with GZDoom and
  its library ZMusic.
- alsa-lib: the assembler takes `.set alias,function` and makes no symbol of it.

## Calls by a pointer of another type

GObject calls functions by pointers of another type than they have, which works elsewhere
and stops a program in WebAssembly ("null function or function signature mismatch"). With
`-mcall-casts` among the linker's flags Binaryen's `fpcast-emu` gives all functions that are
called by a pointer the same type. That costs time for each such call and makes a program
with `fork()` larger, as Asyncify can no longer tell from the type what is called. A
library linked with it passes it on to all programs with this library. Tests: `cast-test`.

## Tests

- What cannot pass: `LD_PRELOAD`, a `dlopen()` of what was not linked in (acl, nettle,
  expect), a shared `mmap()` in a program without `-mshared-mmap` (util-linux' dmesg,
  about 24 failures), System V IPC.
- Before a failure counts as a fault, look at the load of the disk
  (`/proc/pressure/io`): with three builds at once guests freeze for up to 20 s.
- A program can hang only with an older kernel: test with the newest one.
- A wrong version of the helper makes the guest fall back to an aarch64 rescue
  shell, which looks very fast. Check that the program starts with `\0asm`.
- `mkfs`, `useradd --prefix` and others read the build host's `/etc`: an image's
  home directory came from there.

## A Yocto build in the guest, and its page

- BitBake's parse: 37 s with Python in WebAssembly, 512 s with the aarch64 one.
  It needs stand-ins for semaphores, shared values and `ctypes`.
- pseudo works by `LD_PRELOAD`, which a static program ignores, so tasks under it
  use aarch64 tools.
- GitHub Pages sometimes answers a request for a part with the whole file: the SDK
  asks again, then cuts the part out.
- "Start from an empty disk" deletes the old disk first. That takes 50 s for 2 GB,
  and longer on a busy disk.
- An image without `/sbin/init` silently leaves unkernel in its own base system.
- A build that is stopped while the compiler wrapper links leaves a program without
  the Asyncify pass, and `make` takes it for finished: "it imports
  asyncify.stop_rewind". It even gets into the shared state. Then `-c cleansstate`,
  for the recipe **and the image**: the recipe's signature is the same as before, so
  BitBake takes the image with the broken program for up to date.
- With the greeting of merry-xmas-and-a-happy-new-year on `tiny`, about one of 1000
  frames takes 1.6 to 5 s. 6000 starts of `sleep 0` alone have no such stall, on
  `tiny` or with a full page. Cause open (2026-12-31).
