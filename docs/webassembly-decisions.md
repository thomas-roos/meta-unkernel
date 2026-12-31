# WebAssembly user space: what we did and why

A record of the decisions behind the WebAssembly images, with the measurements
they rest on and with what was tried and dropped. How to use the images is in
the [README](../README.md), causes and traps by topic are in
[webassembly-port-notes.md](webassembly-port-notes.md). Newest entries of each part are at its end.

All numbers: Ryzen 9 9900X, Node.js 24 unless Chrome is named, December 2026.
Those from different days and different tests are not comparable with each other.

State on 2026-12-30: everything up to "Many starts at once" is on master or in
pull request 27. "The kernel starts the programs itself" and "System calls" are
on the local branch `kernel-loads-wasm`, not released.

## The goal

Speed close to native Linux. unkernel runs aarch64 programs by translating them
to WebAssembly while they run. Programs compiled to WebAssembly from the start
skip that: computing is 3 to 10 times as fast as on aarch64, and 1.1 to 2 times
as slow as natively.

| Decision | Why |
|---|---|
| The configuration `unkernel` stays aarch64, as the only one in the end | It is close to upstream, and systemd, Weston, Flutter and distributions need aarch64 |
| All other images become WebAssembly, step by step | Speed |
| Everything that removes aarch64 is an option, off by default | The two have to live side by side |
| Keep unkernel as the kernel | Mainline Linux has no `arch/wasm`. The other port we looked at (linux-wasm) has, by its own documentation, one CPU and no protection between programs |
| wasm32, not wasm64 | OE-Core has no wasm64, Safari has it only in its Technology Preview, the engine has to check every address in code, and unkernel refuses such programs. To look at again later |
| No build of all of OE-Core for wasm32 | Real images show what is missing sooner: core-image-minimal, a larger console image, then a small Weston image |
| The guest uses all CPUs of the host by default | Wish of the project; see "All CPUs" below for what stood in the way |

## An architecture like any other

wasm32 is a tune, a machine and a class. Recipes are built unchanged with
OE-Core's own clang, musl and libc++. Two earlier ways were dropped: BusyBox on
wasi-libc (its `cp` lost file modes) and a compiler from Zig next to OE-Core's.

- `fork()` and `setjmp()` need Asyncify, which rewrites functions so that the
  stack can be saved. For all functions this cost a factor of two to three, so a
  script finds those that can be below a `fork()`: `awk` 1.95 -> 0.86 s.
- Threads share one memory. Shared memory itself costs nothing for computing
  (0.994 to 1.002), atomics do: `awk` was 1.27 times slower, so the C library
  uses plain operations until the first thread starts.

## Who does a program's system calls

1. The aarch64 helper `kwwasi`, over a socket: 25 us for a call.
2. The same over shared memory: about 2 us.
3. The kernel itself, in the program's name (unkernel's draft "kwprog", pull
   request 470, extended by us to all of Linux's calls). The helper is left with
   starting programs and signals.

A program runs in a thread of the host of its own. The kernel's CPU is another
thread, and a call is handed from one to the other and back.

## Many starts at once

A whole Yocto build in the guest took 26 % longer with its everyday tools in
WebAssembly, although each tool alone was as fast or faster. Causes: only 4 idle
workers were kept, and only 16 compiled programs. With one worker for each CPU
and 128 programs, 16 starts at a time went from 0.65 to 0.2 ms each. The build is
still about 15 % slower that way, so its tools stay aarch64 for now.

**Short pipelines.** One worker for each CPU is too few with few CPUs. Each command of
a pipeline is forked and then replaced by `execve()`, so a pipeline of four needs
more than four workers, and a new one takes 25 ms. Found because `true | true` took
4 to 6 ms with 4 CPUs and 2 ms with 16, while the placement on CPUs made no
difference. Now at least 16 are kept (patch 0005). Milliseconds, 4 CPUs in the guest,
medians:

| spare workers | 4 | 8 | 16 | 32 |
|---|---|---|---|---|
| `echo` into `cat` | 3.35 | 1.65 | 1.20 | 1.15 |
| `true` into `true` | 5.30 | 3.60 | 1.90 | 1.70 |
| `echo` into three `cat` | 12.25 | 5.20 | 2.55 | 2.45 |
| start of one program | 0.35 | 0.35 | 0.45 | 0.40 |

Price: about 290 MB more memory of the host after such a burst.

## The kernel starts the programs itself

With `kwprog.binfmt=1` the kernel loads a WebAssembly file itself and does what
the helper did: `execve()`, `fork()`, threads, signals, descriptors in messages.
unkernel's own boot tools (kwbox, BusyBox) are built as WebAssembly too. Then no
aarch64 program is left, and the kernel is built without the translator
(`UNKERNEL_KWEMU = "0"`).

- Why: size and simplicity. Expected and measured to do little for a start.
- A `fork()` 0.70 -> 0.45 ms, a shell 2 MB -> 0.4 MB, unkernel's boot disk 795 ->
  500 kB. Booting to the shell takes 0.47 to 0.51 s instead of 0.41 to 0.45 s, as
  the boot scripts are slower in WebAssembly; not looked into yet.
- Checked: all 107 tests of the C library, and the package tests give no new
  failure against the helper.
- It needs the kernel for several CPUs, also where only one is online: the
  program's thread waits on the kernel's memory, which is shared only there.
- `tiny` therefore has that kernel now. Its download went from 1.40 to 1.18 MB
  gzipped, without xterm.js (kernel 904 -> 707 kB, image 379 -> 331 kB,
  JavaScript 116 -> 142 kB).
- A kernel without the translator still gave each CPU the translator's cache, 9
  to 24 MB. `tiny` has 64 MB and ran out of memory with 16 CPUs. Now it is one
  page for each CPU.

Missing: programs under a seccomp filter cannot start others.

`uname -m` says wasm32 to a WebAssembly program and aarch64 to an aarch64 one, each its
own machine.

## System calls

A first benchmark said that a small call takes 56 times as long as natively. For
a system of many small programs that would make everything else pointless, so
this came before Weston and larger images.

**Cause: sleeping.** After each call both threads went to sleep and had to be
woken. With `spinUs` they look for each other's next step for 20 us first:

| 4 CPUs in the guest | sleep at once | look for 20 us |
|---|---|---|
| small system call | 2.7 us | 0.33 us |
| 200 MB through a pipe | 0.51 to 0.54 s | 0.08 to 0.11 s |
| 100,000 writes of 64 bytes into a pipe | 0.92 to 1.00 s | 0.08 to 0.13 s |
| 2,000 small files | 0.12 s | 0.04 s |
| 300 times `$(...)` | 0.18 to 0.20 s | 0.14 to 0.17 s |
| 300 starts of a program | 0.12 to 0.13 s | the same |

100 us instead of 20 changes nothing. The price is a second busy core while a
program makes calls. The web page had this setting all along, the command line
did not, and the benchmarks ran on the command line. The tables in the README
from 2026-12-30 are from the command line too, so without it.

**All CPUs.** The SDK only did this for a program that started while the host had
more cores than the guest's CPUs, all living programs and one more together. With
all CPUs in the guest that is never so on a host with up to 17 threads: a usual
laptop would have stayed at 2.7 us. Both sides already look less often while it is
in vain, so the rule was removed (patch 0005). Seconds, old -> new:

| host and guest with | 2 CPUs | 4 CPUs | 8 CPUs |
|---|---|---|---|
| one program, 200,000 calls | 0.58 -> 0.09 | 0.56 -> 0.07 | 0.58 -> 0.07 |
| 8 of them (half the calls each) | 2.46 -> 0.60 | 2.05 -> 0.31 | 2.14 -> 0.19 |
| 4 of those and 4 that compute | 1.85 -> 1.05 | 1.31 -> 0.54 | 0.99 -> 0.39 |
| 8 that compute | 1.25 -> 1.23 | 0.68 -> 0.66 | 0.51 -> 0.49 |

The limit of 16 CPUs was a constant in the SDK and our configuration. The kernel's
own limit is 32, which `wasm-programs.config` now uses. The kernel of the default
`unkernel` keeps 16.

**What is left: 0.30 to 0.33 us.** The kernel's own work for a small read or write
is only about 0.02 us. Tried without a measurable gain, and dropped:

- reading the clock less often in the kernel (it looked like the cause in a
  profile, but the clock is read while the other side works anyway);
- no `Atomics.pause()` in the waiting loop, or a later one;
- fewer temporary objects in JavaScript, and one passage of the gate per call
  instead of two (these change a path that `read` and `write` do not take, so for
  other calls the gain is not known);
- keeping all threads on one half of the processor. A bare round trip between two
  threads takes 0.09 us within one half and 0.39 to 0.44 us across both.

**The program in the kernel's own thread** would need no handing over. unkernel
built this before kwprog and dropped it (pull requests 446, 448, 454, 455, 460):

- a program that computes can only be interrupted if checks are put into its
  loops, which made interpreters 15 to 29 % slower;
- such a program takes the guest's CPU from all others;
- snapshots of the machine were refused.

A `stat` took 0.3 us there, against about 1.1 us in our first version of kwprog.
So it gains on calls and loses on computing, which is what WebAssembly is good at
here. It should not be built again without an answer to these three points. Not
tried in unkernel: the program keeps its own thread, and that thread
runs the kernel's code. The next section is the plan for that.

### Plan: the program's thread borrows the CPU (prototype, 2026-12-30)

Everything that makes a thread "CPU n" are four globals of its instance of the kernel
(`current`, `__stack_pointer`, the interrupt flag, the address of the CPU's pending
word); all else is in the shared memory. So another thread with an instance of its own
can be that CPU, as long as only one of them is at any time.

1. A task that serves a program and has nothing else to do lends its CPU to the
   program's thread and sleeps, instead of looking for the next call. To Linux the
   task is in user mode, which is true.
2. For a call the program's thread takes the CPU with one compare-and-swap (LENT ->
   IN), sets the globals, runs the system call on the task's kernel stack, and gives
   it back (IN -> LENT). Nobody else is asked or woken.
3. An interrupt or the timer wakes the CPU's own thread. It takes the CPU back (LENT
   -> OWN), at once if the program computes, else after its call. Then all is as
   today, other tasks included. A call that finds the CPU taken goes the way of today.
4. A call that has to wait ends in `__switch_to()`. The program's thread cannot switch
   stacks of the CPU's thread, so it hands over which task is next and waits. The
   CPU's thread switches for it, from the place where it serves the program. When the
   task runs again, that place lends the CPU back and the call goes on.

It differs from what unkernel dropped: the program is not in the kernel's thread, so
it needs no checks in its loops and cannot keep the CPU from others. It would also
end the price of `spinUs`, a second busy core. Expected are calls near the 0.06 us of
the translator instead of 0.23; that is an estimate.

**Prototype, measured.** Only `write()` to `/dev/null`, 3 million calls, switched off
and on in turns in one system with 8 CPUs, quiet PC: 0.20 us today, **0.13 us** in the
program's own thread (5 runs, 0.123 to 0.130), with nearly all calls done there. So it is a
third faster, not the 0.06 us hoped for. It is not the clock (12 reads in 12 million
calls), see the profile below. Not lent on CPU 0, whose thread
serves the host: there it stays at 0.20. An instance of the kernel costs a worker
0.44 ms and 0.4 MB, once.

Three traps: the end of a time slice has to be left to the CPU's thread; a
`schedule()` in the borrowed thread would stop the system with the run queue locked;
and `p->state` has to be set back when the CPU is taken back, or the task sleeps
through the next call.

**Where the 0.12 us go** (V8's profiler in the program's thread, 15 runs): 51 % is
JavaScript between the program and the kernel: `hop()` with its atomic accesses 32 %, the
gate (`enter()`, `leave()`) 16 %, the way from WebAssembly to JavaScript 3 %. The kernel is
some 38 %, the rest is the program and its C library. The kernel and the program are both
WebAssembly, so the way between them can be too, in the shim (`prog-shim.wat`): the
atomic accesses there and a direct call of `kw_prog_borrow()`. If all of the JavaScript
went, 0.06 us would be left.

**Without JavaScript: 0.065 us** (17 of 18 runs 0.060 to 0.065, one on CPU 0 at 0.205; by
JavaScript in the same test 0.115, today 0.20 to 0.215). A module of 285 bytes between the
shim and the kernel opens and shuts the gate, takes the CPU and calls the kernel; for all
else it calls the functions of today. The gate had to become a `WebAssembly.Memory`, one
page for each program. On the way of today the module costs some 0.01 us.

**Dropped: wake the program only if it sleeps.** `kw_prog_reply()` wakes after every call.
With a word that says whether the worker sleeps: 0.21 instead of 0.20 us on the way of
today, 0.125 instead of 0.130 in the borrowed thread (9 runs each). Only worth it there,
where nobody can be asleep and no word is needed.

Another task that is due is left to the CPU's own thread (`kw_prog_no_resched()`): the
borrowed call ends, the owner sees it and takes the CPU back. No stop since. A call that
has to wait still stopped the system in this first prototype (`wasm_switch_to` in the
program's thread).

**Calls that wait work too** (second prototype, same evening). All calls but those that
make, replace or end the process may borrow the CPU. `__switch_to()` in the program's
thread asks the CPU's own thread to switch (a word in the channel), and sleeps until its
task has the CPU again. Signals, tracing and a task that is due go back to the owner on the
way out. An import that only the CPU's host serves is asked of the owner in the same way.

At first each wait cost two more wakeups of threads: the turns between two programs took
73 % longer, a pipe 35 to 44 %. Now a task in a program's thread looks for up to `spinUs`
whether it is woken before it sleeps (`kw_prog_before_sleep()`, called by `schedule()`),
less and less often while that is in vain. On its CPU still, waking it only sets its
state. Like unkernel's pull request 501 by quake, but in the task and not in the idle loop.

Medians of 7 in turns in one system, milliseconds, "before" is the way of today:

| | 8 CPUs: before | borrowed | 24 CPUs: before | borrowed | native |
|---|---|---|---|---|---|
| 1,000,000 small calls | 200 | 80 | 200 | 80 | 47 |
| 20,000 turns between two programs | 110 | 20 | 120 | 20 | 49 |
| pipe, 1000 MB | 170 | 100 | 160 | 80 | 92 |
| 200,000 blocks of 512 bytes through `dd` and `cat` | 190 | 120 | 190 | 120 | |
| 200 times `echo` into `cat` | 290 | 260 | 250 | 320 | |
| 500 starts, `fork()`, threads | 110, 120, 90 | 110, 120, 90 | 120, 130, 100 | 110, 120, 100 | 80, 37, 8 |

The clock of these has steps of 10 ms. `echo` into `cat` with 24 CPUs varies much and is
to be looked at. Not tested yet: snapshots.

It is on (`kwprog.lend=1`) for systems without the translator since 2026-12-31.

Why turns between two programs are faster than native: the program that waits looks for
the answer for up to 20 us and is never put to sleep, while native Linux puts it to sleep
and wakes it each time. A busy core is the price, and the CPU time of it is still to be
measured. So say "on par with native", not "faster".

The packages' tests (31 packages): 30 have the same results as on the way of today, perl,
python3 and coreutils among them. util-linux' tests sometimes do not end, on either way:
all have run, but a helper of `lsfd/option-summary` is left behind and keeps the pipe open
that the script reads. It is a race of the test: it takes a helper for ready as soon as
`ps` shows it as sleeping, which a program is while it is being started too. A SIGCONT that
comes before the helper waits for it is lost, and the helper stays. With the test's output
in a pipe, 9 of 52 runs did not end on the way of today and 2 of 52 with the lent CPU, and
all 11 did once the helper was killed. (That the first such run went on for 14 minutes,
though it had a limit of 500 s, was not seen again: later limits did end it.)

Killed within calls: with 2, 4 and 8 CPUs some 200 rounds each of `kill -9` for programs
that call, write to pipes and take turns, then 40 programs at once, 20 pairs, and files,
pipes, `fork()` and threads mixed: no stop, no process left, no warning of the kernel.
SIGTERM, SIGSTOP and SIGCONT work. (`work files` fails if several run in one folder:
they use the same names. It does so on the way of today as well.)


**What unkernel has of it.** Its pull requests 446, 454, 455 and 460 by pi0x called the
kernel from the program without JavaScript too: 0.09 us for a `write()` of one byte. But
there the program ran in the kernel's thread, so its loops needed checks (6 to 29 %
slower) and it held its CPU meanwhile. They were closed for 470, where the program has a
thread of its own and every call is handed over. A program with its own thread that
borrows the CPU is in none of its pull requests or notes (looked at on 2026-12-30). The
idea of a direct call is theirs, the CPU that changes threads is as in tombl/linux.

**Others do this already.** Found only after the prototype, by asking whether someone had
solved it. In [linux-wasm](https://github.com/joelseverin/linux-wasm) by Joel Severin
and [tombl/linux](https://github.com/tombl/linux) by Tom each task is a worker with
its own instance of the kernel, so a system call is a call of a function. Their
kernels are GPL-2.0 as Linux is. What we can learn, read on 2026-12-30, their numbers
not repeated by us:

| tombl/linux | what it does | for us |
|---|---|---|
| `__switch_to()` in `process.c` | a task that has to wait gives its CPU number to the next task's worker (`running_cpu`) and sleeps on that word | step 4 above, the part our prototype lacks |
| [142](https://github.com/tombl/linux/pull/142), open | kernel threads of a CPU on JSPI stacks in one worker, programs in their own | the same mix we would end up with |
| [169](https://github.com/tombl/linux/pull/169), open | another worker is the task while the program computes, takes the interrupts and can end it; says why no two ever have it | killing and interrupting a program, our open point |
| [144](https://github.com/tombl/linux/pull/144), [143](https://github.com/tombl/linux/pull/143), open | the kernel keeps compiled programs and starts them itself | compare with our loader |
| [173](https://github.com/tombl/linux/pull/173), open | an unlock wakes others only if one waits: `open()` and `close()` 7 % faster in Node, a third in Firefox | nothing for the locks: unkernel wakes only with `kw_lock_sleepers` set. But `kw_prog_reply()` wakes after every call, also when nobody sleeps |

Its `getppid()` takes 133 ns in Node on a Ryzen 7 7730U. So 0.13 us may be close to
what this way gives, and 0.06 needs more than that.

**Parts of it, not a switch.** By its own `docs/architecture.md` it has no `fork()`,
`vfork()` or `mmap()`: a program starts others by a `clone()` with a function, or by
`posix_spawn()`. So its system (tombl/distro) changes each program that forks: 38 of its
patches have clone, spawn or fork in their name, 7 of them for bash alone. Our goal is no
change to any recipe for the architecture. It also has no MMU and no aarch64 programs.

It is active, but mostly one person's work, in bursts: 53 pull requests merged in
December 2026, none in November, one in September. Its kernel is based on Linux 7.1.5, ours
on 7.4, and each task there is a worker while unkernel's are JSPI stacks, so its patches
do not apply here. What we take is written anew for unkernel and names its source.

[Kandelo](https://github.com/Automattic/kandelo) is a kernel of its
own and not Linux. It dropped Binaryen's Asyncify for a tool that changes only the
functions on the way to `fork()`. Its notes say that leaving out empty pages makes
`fork()` 5 to 7 % slower than copying all; ours leaves them out, to be measured.

If it works, it is to be offered to unkernel (on top of its pull request 470).

To be found out first, each can end the plan:

- what an instance of the kernel in each worker costs in time and memory (workers are
  kept, so once for each and not for each program);
- calls that must not run there: `execve()`, `exit()`, `fork()`, those that call
  imports of CPU 0's host. They stay on today's way;
- a program that is killed inside a call: `terminate()` would leave the kernel's locks
  taken. Its end has to wait for the call, as the gate does for copies today;
- snapshots, which need every task at a point where its state is in memory.

## What unkernel has done since (looked at on 2026-12-30)

We are on commit 6656134; `main` is 6 commits ahead. None of this is taken yet.

| Pull request | State | What it means for us |
|---|---|---|
| 486: `posix_v0` and `linux_v0`, with processes, threads, `fork()` by Asyncify, terminals, System V IPC | merged on 2026-12-30 | Replaces `posix_proc_v0` and `unkernel_linux_v0`, which our C library imports, and has much that we added ourselves. Moving to it should shrink our patches. Its calls go through the helper; not all programs start in the kernel yet |
| 470: kwprog, the kernel does the calls | still a draft, no commits since our version | Our base. It does not know the new modules yet, so a move to 486 has to wait for it or join the two ourselves |
| 501: idle CPUs look for work for up to 100 us before they sleep | open | Their numbers: a pipe or lock between two CPUs 73 -> 3 us per round trip. This is the same cost as in "System calls", one step further: between two programs |
| 495: a child starts on another CPU if one is idle | open | Their numbers: about 10 % for a single shell that starts programs |
| 500: the other CPUs come up as soon as the console starts | open | Their numbers: first command after boot 228 -> 130 ms with 4 CPUs |
| 517: Chrome keeps the compiled kernel between visits | open | Does not help the kernel for several CPUs, which we use |

**495 is taken after all** (patch 0006, for `wasm32` only). The first measurement below
had too few spare workers, whose noise hid the gain. Again with 16, BusyBox's shell,
medians of 5 in turns, milliseconds, "idle" is `kw_fork_local=0`:

| | 4 CPUs: before | idle | 24 CPUs: before | idle |
|---|---|---|---|---|
| start of a program | 0.35 | 0.30 | 0.40 | 0.38 |
| subshell | 0.40 | 0.40 | 0.50 | 0.47 |
| `$(...)` | 0.45 | 0.45 | 0.57 | 0.50 |
| `echo` into `cat` | 1.27 | 1.25 | 1.55 | 1.25 |
| 4 shells that start programs | 0.72 | 0.68 | 0.70 | 0.70 |

**The first measurement of 495 and 501.** Quiet PC, 3 rounds, medians in
seconds; programs are WebAssembly, `spinUs` is 20:

| | 4 CPUs: before | 495 | 495 + 501 | 16 CPUs: before | 495 | 495 + 501 |
|---|---|---|---|---|---|---|
| 500 starts of a program | 0.19 | 0.17 | 0.15 | 0.19 | 0.18 | 0.17 |
| 500 subshells | 0.21 | 0.21 | 0.22 | 0.25 | 0.23 | 0.21 |
| 500 times `$(...)` | 0.23 | 0.24 | 0.22 | 0.25 | 0.25 | 0.24 |
| 200 times `echo` into `cat` | 0.75 | 0.59 | 0.96 | 0.37 | 0.25 | 0.33 |
| 4 shells with 500 starts each | 0.37 | 0.36 | 0.35 | 0.33 | 0.35 | 0.32 |
| pipe, 100,000 writes of 64 bytes | 0.09 | 0.10 | 0.10 | 0.09 | 0.09 | 0.09 |
| pipe, 500 MB | 0.17 | 0.20 | 0.18 | 0.18 | 0.19 | 0.17 |

With 501 starts are up to a fifth faster, but `echo` into `cat` got slower with 4
CPUs than with 495 alone. The rest is within the spread. The large gain unkernel
measured is for two programs that answer each other in turn, which none of these
tests does; that is still to be measured before a final decision. `echo` into `cat` was
measured here with too few spare workers, see "Many starts at once".

unkernel left `spinUs` off by default because it was not measured in browsers and
on hosts with few cores. We have measured 2, 4 and 8 host CPUs (table above), and
one page in Chrome. Its notes also say that a loop of small calls gains nothing
beside 30 busy threads on 32.

## Where we are against native and aarch64 (2026-12-30)

Newer numbers, with the lent CPU, are in the README (2026-12-31).

`scripts/bench.py` with the recipe `unkernel-bench`: the same sources and versions
from Yocto for all, natively too. 24 CPUs for the PC and for each guest, 10 rounds in
turns, medians, quiet PC (Ryzen 9 9900X, Node.js 24, `spinUs` 20, 16 spare workers):

| ms | native | aarch64 | wasm with the helper | wasm without aarch64 | the last against native | against aarch64 |
|---|---|---|---|---|---|---|
| whole numbers | 82 | 236 | 85 | 84 | 1.0 times | 2.8 times as fast |
| floating point | 38 | 3079 | 66 | 65 | 1.7 times | 47.3 times as fast |
| `gawk`, 2 M rounds | 53 | 1602 | 193 | 193 | 3.6 times | 8.3 times as fast |
| Python, 1 M rounds | 50 | 1570 | 155 | 148 | 3.0 times | 10.6 times as fast |
| `sort -n` | 20 | 294 | 89 | 89 | 4.4 times | 3.3 times as fast |
| `gzip -9` | 141 | 764 | 169 | 168 | 1.2 times | 4.5 times as fast |
| 500 program starts | 80 | 227 | 189 | 105 | 1.3 times | 2.2 times as fast |
| 5000 small files | 18 | 24 | 41 | 30 | 1.7 times | 1.3 times as slow |
| pipe, 1000 MB | 92 | 143 | 146 | 152 | 1.6 times | 1.1 times as slow |
| 20,000 turns between two programs | 49 | 104 | 108 | 109 | 2.2 times | 1.0 times as slow |
| 300,000 small system calls | 14 | 18 | 70 | 69 | 4.7 times | 3.9 times as slow |
| 500 times `fork()` | 37 | 24 | 227 | 140 | 3.8 times | 5.9 times as slow |
| 500 threads | 8 | 11 | 128 | 89 | 11.2 times | 7.7 times as slow |

This is after the two changes to starts below (no zeroing, an idle CPU for a child).
Before them, without aarch64: 500 program starts 202 ms, `fork()` 226, threads 116
(95 to 128, so the difference is not certain); the others the same within 5 %. The
gain is larger here than in a shell, as the test program has a `.bss` of 0.9 MB.

Patch 0006 is not for aarch64 programs: in the same kernel their pipe went from 92 to
143 ms and the turns between two programs from 68 to 104 (the table has the slower
values). Two programs that talk to each other are better off on one CPU there. The
kernel of the default `unkernel` does not have the patch.

Computing is where WebAssembly wins. System calls, `fork()` and threads are still
slower than under the translator, whose programs run in the kernel's own thread.
Threads have the largest distance, then `fork()`, then system calls.

Not compared here: the boot, as the aarch64 image starts systemd and the other one
BusyBox. The C library differs too (glibc for aarch64 and natively, musl in
WebAssembly).

## fork(), starts of programs and threads (2026-12-30)

Under the translator a `fork()` shares the pages and copies those that change. An
engine offers nothing like that, so ours starts the program again and sends it the
parent's memory through a pipe. A `fork()` is therefore a start of a program and a
little more. Microseconds for each step, medians of 400, test program
`unkernel-bench`, 24 CPUs:

| | `fork()` | start of a program | thread |
|---|---|---|---|
| the kernel, from one's end to the next's start | 121 | 133 | 22 |
| the server prepares, the worker wakes up | 52 | 48 | 36 |
| the engine makes the program's instance | 158 | 156 | 24 |
| the shim's instance, and the start | 20 | 19 | 15 |
| it runs until its end | 52 | 35 | 30 |

**The instance is slow because of fresh memory**, at 0.6 us for each page of 4 kB that
is touched first. With memory that was in use it takes 10 us. Creating the memory
(3 us) is not the cause, although it looked like it. A good part of the pages is
touched in vain: a program with shared memory sets its `.bss` to zero when it starts,
as the linker cannot know that the memory is new. Ours always is.

**Decided: leave the zeroing out** when a program is linked. Tried on finished files
(the length of that `memory.fill` set to 0): BusyBox 73 -> 42 us, bash 125 -> 74, gawk
140 -> 99, the test program 135 -> 12. In a running system, old and new BusyBox in
turns, medians of 5, milliseconds:

| | 4 CPUs: old | new | 24 CPUs: old | new |
|---|---|---|---|---|
| start of a program | 0.33 | 0.33 | 0.38 | 0.33 |
| subshell | 0.40 | 0.38 | 0.45 | 0.42 |
| `echo` into `cat` | 1.15 | 1.12 | 1.38 | 1.38 |
| 4 shells that start programs | 0.65 | 0.55 | 0.70 | 0.57 |

It belongs into the linking step (`wasm-clang`, or an option of lld), so all programs
have to be built again: together with the next change of the C library.

Built in (`wasm-fresh-memory.py`, called by `wasm-clang`): it changes the start function
only, a `memset()` of the program's own stays. All package tests as before.

**Not the cause: the trips to CPU 0.** Loading, starting and ending a program is work
for CPU 0, whose thread has the host's server. It looked like the reason for the
kernel's share, but a process that is bound to CPU 0, 1, 2 or 5 takes the same time,
some 160 us for a `posix_spawn()` with its wait.

**bash is slow because it forks.** It takes 1 ms for a command, BusyBox's shell 0.2 to
0.3 ms: a `fork()` and then an `execve()` are two starts of a program and a transfer of
bash's memory (empty pages and the free stack are left out already). After thousands
of processes in parallel it takes 1.7 to 2.5 ms for a while, before and after our
change alike; the cause is not known yet, BusyBox does not show it.

**Dropped: memory that idle workers touch in advance.** In a loop of one program
starts took 0.31 instead of 0.43 ms. With a shell and different programs nothing was
gained, and subshells got slower (0.45 -> 0.57 ms). Part of it was to take the worker
that has been idle for longest instead of the last one, which alone gained nothing.

## Graphics: Weston, Mesa and GZDoom without aarch64 (2026-12-31)

Four things were missing. How they work is in `webassembly-port-notes.md`, here is why
we chose them.

**Shared memory.** A Wayland client draws into memory that the compositor reads, and Mesa
does the same with the GPU's. A WebAssembly program has a memory of its own that nothing
else can be mapped into. The choices were a copy at each system call, which no program
that polls such memory survives, or a second memory for the program: the guest's own.
The user decided for the second. The price: such a program can read and write all of the
guest's memory, the kernel's too. So it is not given to all: a program asks for it with
`-mshared-mmap`, and libraries that need it (Wayland, libdrm) record that for the
programs that use them.

**`dlopen()`.** Weston loads its backends, SDL and libgbm the GL drivers by name. A real
dynamic linker would need position-independent code everywhere and a table of functions
that grows in all threads at once. For libraries that are known when the program is
linked, a table of their symbols is enough (`-mdlopen=NAME`). A program that loads what
the user chooses, such as Python with its own modules, is not helped by it.

**Libraries stay archives, but closed ones.** Everything ends up in one program, so two
libraries with a function of the same name got one of the two: Weston and Mesa both have
an `os_create_anonymous_file()`, with different arguments. A library is linked into one
object now, whose hidden symbols become local. The price is size: each program with GL
has all of Mesa in it, 28 MB (Weston 32 MB). The image packs that well: 373 MB of files
are 87 MB.

**libffi** has only a WebAssembly backend that needs Emscripten's JavaScript. Ours calls
through casts for the shapes that Wayland uses. Closures (a function made at run time)
cannot work without help of the host, and fail as such.

Not taken: sdl2-compat, which the aarch64 image has. It exports the same names as SDL3
below it, which cannot be in one program. SDL2's own KMS driver is used instead.

**GZDoom** refuses to be built for 32-bit addresses, and its authors ask not to. We switch
that check off for our own demonstration, and say so in the README: no faults of it go to
them. The one fault found was not of 32 bits, see the port notes.

No way yet: Flutter. Its engine has no WebAssembly target for Linux, so `flutter-demo`
needs another decision.

## A compiler in the guest

`clang_git.bbappend` makes LLVM's "driver" build: clang, the linker and LLVM's tools are one
program under many names. There is no dynamic linker, so each of them alone would have 80 MB.
`wasm-clang` is the script of `clang-cross` around it, as `cc` and `c++`. Tested on 2026-12-31:
C with `fork()`, C++ with a thread and an exception, and an own library, all compiled and run
in the guest. A small C file compiles in 27 ms and links in 0.2 s; with Binaryen's part for
`fork()` a program takes 1.8 s (beside a build).

## BitBake in the guest without aarch64 (2026-12-31)

`yocto-dev` had aarch64 tools, because the Yocto Project's mirror has finished
native parts only for aarch64 and x86_64, and building our own for a build machine
`wasm32` means building everything again. What we do instead:

- The image's own tools are the native ones: all native recipes of the target are
  in `ASSUME_PROVIDED`, clang included.
- The signatures of the target's parts contain the native tools', so they would
  not match. They are given (`SIGGEN_LOCKEDSIGS`), as in the extensible SDK.
- No pseudo, which needs `LD_PRELOAD` and so a dynamic linker: root builds.
- The image is for the machine it is built on. The one for `unkernel` before was
  aarch64, and needed the translator to run.

BitBake and OE-Core each needed one small fix, which belong upstream:
`runqueue.py` expects a provider for each setscene dependency, and the recipe
`meson` knows the loader only of some build machines. `erofs-utils` had an overflow
on 32-bit machines with zstd.

`unkernel-image-hello` from an empty disk took 7 min 24 s in Chrome before.

## How to measure

Each of these has produced a wrong number or a wrong conclusion before.

- Only on a quiet PC. `scripts/bench.py` waits for it. Two systems are measured in
  turn, several rounds, never one after the other next to a build.
- Native tools of Yocto are not always what the name says: `gawk-native` is the build
  machine's own and `gzip-native` is pigz with many threads. The recipes are
  `gawk-replacement-native` and `gzip-replacement-native`; the latter is in `bin`, not
  in `usr/bin`.
- Know every setting that differs between the page and the command line.
- A profile shows where time is spent, not what the other thread waits for.
  Change one thing and measure.
- Switches for an experiment are read once at the start. Reading an environment
  variable inside a loop cost more than what was measured.
- A failure to use the new path can be silent: `kwwasi` falls back to the old one
  (`KWWASI_RUN=direct-only` forbids it).
- Read this file and unkernel's closed pull requests before a new design.

## Traps

- Patches: 0004 goes on top of 0002, and 0005 on top of 0003. unkernel's own kernel
  series is applied before the patches in `SRC_URI`, so a file that one of our
  patches adds to that series is ignored.
- `unkernel.wasm` is a kernel for one CPU with a patch for several in a section of
  its own. Packing it again without `--smp` drops the patch.
- Inside the kernel a system call's first argument is taken from
  `regs->orig_x0`, not from `user.x[0]`.
- `kwwasi` is a link to `kwbox`, so `/proc/self/exe` names `kwbox` for both.
- A build removes the previous image from the deploy directory: serve and test
  copies.
- Check that a build directory names the checkout of this layer that you mean
  (`conf/bblayers.conf`).

## Next

- Decide on the remaining 0.3 us, see above.
- No zeroing of the `.bss` at the start (decided above), then the kernel's part of a
  start, some 130 us, and threads.
- The tables in the README are from before the fast system calls: replace them.
- `yocto-dev` without aarch64: its native tools exist for aarch64 and x86-64 only. The way
  for it: BitBake takes the image's own tools for them (`ASSUME_PROVIDED`), and builds for
  wasm32. The compiler for that is there, `wasm-clang`.
  (`doom-demo` and `weston-wasm` have no aarch64 file since 2026-12-31.)

## Both kinds of programs in one image (2026-12-31)

The kernel starts both, whatever the image is built for. Tested in the default image
(aarch64) with `gawk` for WebAssembly added: the same loop takes 0.36 s, and 9.75 s
with the image's own aarch64 `awk`. Pipes between both kinds work, and each can start
the other. A program is static, so it needs nothing else from its architecture.

aarch64 stays for what WebAssembly cannot do here: libraries loaded at run time,
programs that make code at run time, and Flutter.

The fragment `unkernel/wasm32-packages` chooses the packages: `WASM32_PACKAGES`, by default
`gawk gzip python3`. The multiconfig `wasm32` builds them into `wasm32-packages-image`, an
archive with programs only, and `wasm32-packages.bbclass` unpacks it in the image in
`/usr/lib/wasm32`. `/etc/profile.d/wasm32.sh` puts that first in `PATH`, so the aarch64
ones stay as they are. Measured in `core-image-minimal`, 24 CPUs, against its BusyBox:

| | WebAssembly | aarch64 |
|---|---|---|
| `awk`, loop of 3 million | 0.36 s | 8.5 s |
| `gzip`, 20 MB | 0.56 s | 3.2 s |

The image grows from 28 to 52 MB, most of it Python.

- OE-Core's multilib would be the usual way for two architectures in one image, but it
  wants the same C library for both.
- Only login shells and what they start get this `PATH`. Services of systemd and scripts
  that name `/usr/bin/awk` still run the aarch64 program.
- BusyBox is left out of the archive: it would take the place of all commands.
- Only `/usr`, `/bin`, `/sbin` and `/lib` of the packages are taken. A package that needs its
  own files in `/etc` has to find them in the aarch64 image.
