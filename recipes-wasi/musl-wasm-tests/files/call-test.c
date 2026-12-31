// SPDX-License-Identifier: MIT
// System calls that wait, and signals that come before, in and between them.
#define _GNU_SOURCE
#include <errno.h>
#include <fcntl.h>
#include <linux/fiemap.h>
#include <linux/fs.h>
#include <poll.h>
#include <sched.h>
#include <setjmp.h>
#include <pthread.h>
#include <signal.h>
#include <spawn.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/klog.h>
#include <sys/ioctl.h>
#include <sys/file.h>
#include <sys/personality.h>
#include <sys/mman.h>
#include <sys/resource.h>
#include <sys/sendfile.h>
#include <sys/stat.h>
#include <sys/uio.h>
#include <sys/auxv.h>
#include <sys/prctl.h>
#include <sys/select.h>
#include <sys/socket.h>
#include <sys/syscall.h>
#include <sys/wait.h>
#include <sys/xattr.h>
#include <termios.h>
#include <time.h>
#include <unistd.h>

static volatile int handled;
static int failed;
static char big[1 << 20];

static void check(const char *what, int ok)
{
	printf("%s: %s\n", ok ? "PASS" : "FAIL", what);
	fflush(stdout);
	failed |= !ok;
}

/* The linker's zeroing of the .bss is left out (wasm-fresh-memory.py), a program's own memset() must not be. */
static char many[1 << 20];
static int all_zero(void)
{
	for (size_t i = 0; i < sizeof(many); i++)
		if (((volatile char *)many)[i]) return 0;
	return 1;
}
static int zero_memory(void)
{
	int first = all_zero();

	memset(many, 7, sizeof(many));
	if (all_zero()) return 0;
	memset(many, 0, sizeof(many));
	return first && all_zero();
}

/* On one CPU, and back. */
static int one_cpu(void)
{
	cpu_set_t all, one, now;
	int first = 0, ok;

	if (sched_getaffinity(0, sizeof(all), &all)) return 0;
	while (!CPU_ISSET(first, &all)) first++;
	CPU_ZERO(&one);
	CPU_SET(first, &one);
	ok = !sched_setaffinity(0, sizeof(one), &one) && !sched_getaffinity(0, sizeof(now), &now) && CPU_EQUAL(&one, &now);
	return !sched_setaffinity(0, sizeof(all), &all) && ok;
}

/* More than one call can carry: dmesg asks for the whole log. */
static int kernel_log(void)
{
	size_t size = 1 << 20;
	char *log = malloc(size);
	int n = log ? klogctl(3, log, size) : -1;

	free(log);
	return n > 0;
}

static void handler(int sig)
{
	handled++;
}

static void catch(int sig, int flags)
{
	sigaction(sig, &(struct sigaction){ .sa_handler = handler, .sa_flags = flags }, NULL);
}

static int end_of(pid_t pid)
{
	int status;

	while (waitpid(pid, &status, 0) < 0)
		if (errno != EINTR)
			return -1;
	return status;
}

// A signal ends a call that waits; with SA_RESTART it goes on.
static void waiting(void)
{
	pid_t me = getpid(), pid;
	struct pollfd p;
	int fd[2], n;
	char c = 0;

	catch(SIGUSR1, 0);
	pipe(fd);
	handled = 0;
	pid = fork();
	if (!pid) {
		for (int i = 0; i < 3; i++) {
			usleep(200000);
			kill(me, SIGUSR1);
		}
		usleep(200000);
		write(fd[1], "x", 1);
		_exit(3);
	}
	n = read(fd[0], &c, 1);
	check("a signal ends a read() that waits", n == -1 && errno == EINTR && handled == 1);
	p = (struct pollfd){ fd[0], POLLIN };
	n = poll(&p, 1, 5000);
	check("a signal ends a poll() that waits", n == -1 && errno == EINTR && handled == 2);
	catch(SIGUSR1, SA_RESTART);
	n = read(fd[0], &c, 1);
	check("read() goes on with SA_RESTART", n == 1 && c == 'x' && handled == 3);
	n = end_of(pid);
	check("the status of a child", WIFEXITED(n) && WEXITSTATUS(n) == 3);
	close(fd[0]);
	close(fd[1]);
}

// What need not wait has no EINTR: a shell's "read" would start over, without what it had read.
static void between(void)
{
	int fd[2], reads = 0, polls = 0, wrong = 0;
	pid_t me = getpid(), pid;
	unsigned char c;

	catch(SIGUSR1, 0);
	pipe(fd);
	for (int i = 0; i < 4000; i++) {
		c = i;
		write(fd[1], &c, 1);
	}
	handled = 0;
	pid = fork();
	if (!pid) {
		for (int i = 0; i < 300; i++) {
			kill(me, SIGUSR1);
			usleep(100);
		}
		_exit(0);
	}
	for (int i = 0; i < 4000; i++) {
		struct pollfd p = { fd[0], POLLIN };

		if (i % 8 == 0)
			usleep(20);
		if (poll(&p, 1, -1) != 1) {
			polls++;
			i--;
		} else if (read(fd[0], &c, 1) != 1) {
			reads++;
			i--;
		} else {
			wrong += c != (unsigned char)i;
		}
	}
	end_of(pid);
	printf("# %d signals, %d polls and %d reads failed, %d wrong bytes\n", handled, polls, reads, wrong);
	check("signals between calls that need not wait", handled && !polls && !reads && !wrong);
	close(fd[0]);
	close(fd[1]);
}

/* First of all, before malloc() has done the same: brk() must not grow over a page of mmap()'s. */
static void memory(void)
{
	char *end = (char *)syscall(SYS_brk, syscall(SYS_brk, 0) + 8192), *page, seven[4096];

	page = mmap(0, 4096, PROT_READ | PROT_WRITE, MAP_PRIVATE | MAP_ANONYMOUS, -1, 0);
	memset(page, 7, 4096);
	memset(seven, 7, 4096);
	if ((char *)syscall(SYS_brk, end + 8192) == end + 8192) memset(end, 0, 8192);
	check("brk() leaves a mapped page alone", !memcmp(page, seven, 4096));
}
/* gawk compiles an expression, which uses setjmp(), in what qsort() calls. The name is like the C library's getc(). */
static int getcmp(const void *a, const void *b)
{
	jmp_buf env;
	volatile int n = *(int *)a - *(int *)b;

	if (!setjmp(env)) longjmp(env, 1);
	return n;
}

static void files(void)
{
	int zero = open("/dev/zero", O_RDONLY), fd[2];
	struct iovec io = { big, 64 };
	struct msghdr m = { .msg_iov = &io, .msg_iovlen = 1 };
	pid_t pid;
	ssize_t n;

	check("1 MB from /dev/zero in one read()", read(zero, big, sizeof(big)) == sizeof(big));
	pipe(fd);
	if (fcntl(fd[1], F_SETPIPE_SZ, sizeof(big)) < 0) {
		printf("SKIP: a pipe in a device's place (no F_SETPIPE_SZ)\n");
	} else {
		pid = fork();
		if (!pid) {
			close(fd[0]);
			write(fd[1], big, 300000);
			sleep(2);
			_exit(0);
		}
		close(fd[1]);
		dup2(fd[0], zero);
		usleep(300000);
		alarm(1);
		n = read(zero, big, sizeof(big));
		alarm(0);
		check("a pipe in a device's place gives what it has", n > 0 && n <= 300000);
		end_of(pid);
	}
	socketpair(AF_UNIX, SOCK_STREAM, 0, fd);
	check("send() and recv()", send(fd[0], "hello", 5, 0) == 5 && recv(fd[1], big, 64, 0) == 5 && !memcmp(big, "hello", 5));
	write(fd[0], "abc", 3);
	check("recvmsg()", recvmsg(fd[1], &m, 0) == 3 && !memcmp(big, "abc", 3));
	int v[9] = { 5, 3, 8, 1, 9, 2, 7, 4, 6 }, sorted = 1;
	qsort(v, 9, sizeof(*v), getcmp);
	for (int i = 0; i < 9; i++) sorted &= v[i] == i + 1;
	check("setjmp() in what qsort() calls", sorted);
	struct itimerval timer = { .it_value.tv_sec = 100 };
	setitimer(ITIMER_REAL, &timer, 0);
	check("getitimer()", !getitimer(ITIMER_REAL, &timer) && timer.it_value.tv_sec >= 98 && timer.it_value.tv_sec <= 100);
	alarm(0);
	int lock[2] = { open("/tmp/call-test.lock", O_CREAT | O_RDWR, 0600), open("/tmp/call-test.lock", O_RDWR) };
	sigaction(SIGALRM, &(struct sigaction){ .sa_handler = handler }, 0);
	flock(lock[0], LOCK_EX);
	alarm(1);
	check("alarm() ends a wait for a lock", flock(lock[1], LOCK_EX) == -1 && errno == EINTR);
	unlink("/tmp/call-test.lock");
	struct rlimit lim = { 4096, 8192 }, is;
	pid = fork();
	if (!pid) _exit(setrlimit(RLIMIT_FSIZE, &lim) || getrlimit(RLIMIT_FSIZE, &is) || is.rlim_cur != 4096 || is.rlim_max != 8192);
	check("setrlimit() of a file's size", !end_of(pid));
	pthread_attr_t attr;
	void *low;
	size_t size;
	pthread_getattr_np(pthread_self(), &attr);
	pthread_attr_getstack(&attr, &low, &size);
	check("pthread_getattr_np() knows the stack", (char *)&attr > (char *)low && (char *)&attr < (char *)low + size && size >= 1 << 20);
	struct rlimit stack;
	getrlimit(RLIMIT_STACK, &stack);
	check("getrlimit() says about the same", stack.rlim_cur < size && stack.rlim_cur > size / 2);
	struct sigevent event = { .sigev_notify = SIGEV_SIGNAL, .sigev_signo = SIGUSR1, .sigev_value.sival_int = 42 };
	struct itimerspec soon = { .it_value.tv_nsec = 50000000 }, left;
	sigset_t usr1, before;
	timer_t ticker;
	sigemptyset(&usr1);
	sigaddset(&usr1, SIGUSR1);
	sigprocmask(SIG_BLOCK, &usr1, &before);
	check("timer_create()", !timer_create(CLOCK_MONOTONIC, &event, &ticker) && !timer_settime(ticker, 0, &soon, 0));
	check("timer_gettime()", !timer_gettime(ticker, &left) && left.it_value.tv_nsec <= 50000000);
	siginfo_t from;
	check("the timer's signal comes", sigtimedwait(&usr1, &from, &(struct timespec){ 2 }) == SIGUSR1);
	check("... and says so", from.si_code == SI_TIMER && from.si_value.sival_int == 42);
	check("timer_delete()", !timer_delete(ticker) && timer_delete(ticker) != 0);
	sigprocmask(SIG_SETMASK, &before, 0);
	check("personality()", personality(0xffffffff) >= 0);
	int pair[2];
	char in[3][4];
	struct iovec oi[2] = { { "ab", 2 }, { "cde", 3 } }, ii[3] = { { in[0], 4 }, { in[1], 4 }, { in[2], 4 } };
	struct mmsghdr om[2] = { { { .msg_iov = oi, .msg_iovlen = 1 } }, { { .msg_iov = oi + 1, .msg_iovlen = 1 } } };
	struct mmsghdr im[3] = { { { .msg_iov = ii, .msg_iovlen = 1 } }, { { .msg_iov = ii + 1, .msg_iovlen = 1 } }, { { .msg_iov = ii + 2, .msg_iovlen = 1 } } };
	socketpair(AF_UNIX, SOCK_DGRAM, 0, pair);
	check("sendmmsg() sends two messages", sendmmsg(pair[0], om, 2, 0) == 2 && om[1].msg_len == 3);
	check("recvmmsg() takes those that are there", recvmmsg(pair[1], im, 3, MSG_WAITFORONE, 0) == 2 && im[0].msg_len == 2 && im[1].msg_len == 3 && !memcmp(in[1], "cde", 3));
	close(pair[0]);
	close(pair[1]);
	/* perl gives a set only the room it needs. */
	unsigned long few[3] = { 1ul << fd[1], 0x5a5a5a5a, 0x5a5a5a5a };
	write(fd[0], "x", 1);
	check("select() writes only the descriptors asked for", select(fd[1] + 1, (fd_set *)few, 0, 0, 0) == 1 && few[0] == 1ul << fd[1] &&
		few[1] == 0x5a5a5a5a && few[2] == 0x5a5a5a5a && read(fd[1], big, 1) == 1);
	/* More than one call to the kernel carries. */
	char *many = calloc(1, 3 << 20);
	int st = 0;
	pid = fork();
	if (!pid) {
		memset(many, 'm', 3 << 20);
		_exit(send(fd[0], many, 3 << 20, 0) == 3 << 20 ? 0 : 1);
	}
	n = 0;
	for (ssize_t r; n < 3 << 20 && (r = recv(fd[1], many + n, (3 << 20) + 1 - n, 0)) > 0; n += r);
	check("3 MB through a socket at once", n == 3 << 20 && !memchr(many, 0, n) && waitpid(pid, &st, 0) == pid && !st);
	free(many);
}

static sigjmp_buf back;
static void jump(int sig)
{
	siglongjmp(back, sig);
}
static void forks(int sig)
{
	fork();
}
/* Down in functions that call each other, and out of them. */
static volatile int depth;
static __attribute__((noinline)) int down(int n)
{
	depth++;
	if (!n)
		raise(SIGUSR2);
	return n + down(n - 1);
}
static void handlers(void)
{
	pid_t pid;
	int n;

	signal(SIGUSR2, jump);
	for (n = 0; n < 3; n++)
		if (!sigsetjmp(back, 1))
			down(100);
	pid = fork();
	if (!pid)
		_exit(depth == 303 ? 7 : 1);
	n = end_of(pid);
	check("longjmp() out of a handler, then fork()", WEXITSTATUS(n) == 7);
	pid = fork();
	if (!pid) {
		/* Its message is no fault here. */
		close(2);
		signal(SIGUSR2, forks);
		raise(SIGUSR2);
		_exit(0);
	}
	n = end_of(pid);
	check("fork() in a handler ends the program", WIFSIGNALED(n) && WTERMSIG(n) == SIGABRT);
}

static void processes(void)
{
	char name[16] = "";
	struct pollfd p = { .events = POLLIN };
	pid_t pid;
	int fd = dup(1);

	prctl(PR_SET_NAME, "a-name-longer-than-15");
	pid = fork();
	if (!pid) {
		prctl(PR_GET_NAME, name);
		usleep(20000);
		_exit(strcmp(name, "a-name-longer-t") != 0);
	}
	p.fd = syscall(SYS_pidfd_open, pid, 0);
	check("a pidfd of a child", p.fd >= 0 && poll(&p, 1, 5000) == 1);
	check("a child has the name its parent set", end_of(pid) == 0);
	close(p.fd);
	/* What kwwasi has open stays, and the program goes on. */
	check("close_range()", !syscall(SYS_close_range, fd, ~0U, 0) && fcntl(fd, F_GETFD) == -1 &&
	      errno == EBADF && fcntl(1, F_GETFD) == 0);
	/* The same one by one, as Python's subprocess does before it starts a command. */
	pid = fork();
	if (!pid) {
		for (fd = 3; fd < 1024; fd++) close(fd);
		execl("/bin/sh", "sh", "-c", "exit 6", (char *)0);
		_exit(1);
	}
	check("a command after close() of everything", WEXITSTATUS(end_of(pid)) == 6);
	fd = fcntl(1, F_DUPFD, 600);
	check("close() of an own high descriptor", fd >= 600 && !close(fd) && fcntl(fd, F_GETFD) == -1);
}

/* As a shell's child that takes the terminal: SIGTTOU is blocked, not ignored. */
static int takes_terminal(void)
{
	int m = posix_openpt(O_RDWR | O_NOCTTY), n;
	pid_t pid;

	if (m < 0 || grantpt(m) || unlockpt(m))
		return 0;
	pid = fork();
	if (!pid) {
		sigset_t ttou;
		int t;

		setsid();
		t = open(ptsname(m), O_RDWR);
		pid = fork();
		if (!pid) {
			setpgid(0, 0);
			sigemptyset(&ttou);
			sigaddset(&ttou, SIGTTOU);
			sigprocmask(SIG_BLOCK, &ttou, NULL);
			_exit(tcsetpgrp(t, getpid()) || tcgetpgrp(t) != getpid());
		}
		if (waitpid(pid, &n, WUNTRACED) != pid || !WIFEXITED(n))
			_exit(1);
		_exit(WEXITSTATUS(n));
	}
	n = end_of(pid);
	close(m);
	return n == 0;
}

/* As bash: the outer one is put aside, an inner function uses the same buffer, and the outer one comes back. */
static jmp_buf place;
static __attribute__((noinline)) int inner(void)
{
	jmp_buf aside;
	int n;

	memcpy(&aside, &place, sizeof(aside));
	n = setjmp(place);
	if (!n)
		longjmp(place, 5);
	memcpy(&place, &aside, sizeof(aside));
	return n;
}
static int copied_jmp_buf(void)
{
	volatile int n = 0;
	int r = setjmp(place);

	if (!r) {
		n = inner();
		longjmp(place, 6);
	}
	return r == 6 && n == 5;
}

static void more_calls(void)
{
	uid_t u[3] = { 9, 9, 9 };
	siginfo_t si = { 0 };
	char buf[8] = "", path[256] = "";
	posix_spawnattr_t at;
	union { struct fiemap head; struct { char head_size[sizeof(struct fiemap)]; struct fiemap_extent extent[2]; }; } map = { 0 };
	int fd;
	int a = memfd_create("a", MFD_CLOEXEC), b = memfd_create("b", MFD_CLOEXEC);
	pid_t pid;

	check("a blocked SIGTTOU lets a shell's child take the terminal", takes_terminal());
	check("getresuid()", !getresuid(u, u + 1, u + 2) && u[0] == getuid() && u[1] == geteuid() && u[2] == u[1]);
	pid = fork();
	if (!pid)
		_exit(7);
	check("waitid()", !waitid(P_PID, pid, &si, WEXITED) && si.si_pid == pid && si.si_status == 7 &&
	      si.si_code == CLD_EXITED);
	check("setjmp() with a copied jmp_buf", copied_jmp_buf());
	check("/proc/self/exe is this program", readlink("/proc/self/exe", path, sizeof(path) - 1) > 0 &&
	      strstr(path, "call-test"));
	check("posix_spawn() as make does it", !posix_spawnattr_init(&at) &&
	      !posix_spawnattr_setflags(&at, POSIX_SPAWN_USEVFORK | POSIX_SPAWN_SETSIGMASK) &&
	      !posix_spawn(&pid, "/bin/sh", NULL, &at, (char *[]){ "sh", "-c", "exit 4", NULL }, environ) &&
	      WEXITSTATUS(end_of(pid)) == 4);
	check("a handler for a fault can be set", !sigaltstack(&(stack_t){ .ss_sp = big, .ss_size = sizeof(big) }, NULL) &&
	      signal(SIGSEGV, handler) == SIG_DFL && signal(SIGSEGV, SIG_DFL) == handler);
	check("copy_file_range()", write(a, "hello", 5) == 5 && copy_file_range(a, &(off_t){ 1 }, b, NULL, 4, 0) == 4 &&
	      pread(b, buf, 8, 0) == 4 && !strcmp(buf, "ello"));
	fd = open("/proc/self/exe", O_RDONLY);
	map.head.fm_length = ~0ULL;
	map.head.fm_extent_count = 2;
	/* Some file systems have no such call. */
	check("a file's extents", fd >= 0 && (ioctl(fd, FS_IOC_FIEMAP, &map.head) ? errno == EOPNOTSUPP :
	      map.head.fm_mapped_extents > 0 && map.extent[0].fe_length > 0));
	/* Their codes hold the size of a long, which is another one in the kernel. */
	int bits = 0;
	check("a file's flags", !ioctl(a, FS_IOC_GETFLAGS, &bits)); /* in a tmpfs, which has them */
	uint64_t bytes = 0;
	int disk = open("/dev/wda", O_RDONLY), block = 0;
	check("a disk's size", disk < 0 || (!ioctl(disk, BLKGETSIZE64, &bytes) && bytes >= 65536 &&
	                                    !ioctl(disk, BLKBSZGET, &block) && block >= 512 && block <= 65536));
	if (disk >= 0) close(disk);
	close(fd);
	check("extended attributes", !fsetxattr(a, "trusted.x", "abc", 3, 0) && fgetxattr(a, "trusted.x", NULL, 0) == 3 &&
	      fgetxattr(a, "trusted.x", buf, 8) == 3 && !memcmp(buf, "abc", 3));
	close(a);
	close(b);
}

static void sizes(void)
{
	const off_t large[] = { 1ll << 31, (1ll << 32) + (1ll << 31) + 7 };
	int fd = open("/tmp/call-test.large", O_RDWR | O_CREAT | O_TRUNC, 0600), pair[2], ok = 1;
	struct stat st;
	char buf[20];
	off_t from = 3;

	unlink("/tmp/call-test.large");
	for (int i = 0; i < 2; i++) ok &= !ftruncate(fd, large[i]) && !fstat(fd, &st) && st.st_size == large[i];
	check("ftruncate() to more than 2 GB", ok);
	ftruncate(fd, 0);
	pwrite(fd, "0123456789", 10, 0);
	socketpair(AF_UNIX, SOCK_STREAM, 0, pair);
	check("sendfile() to a socket", sendfile(pair[0], fd, &from, 100) == 7 && from == 10 &&
	      read(pair[1], buf, sizeof(buf)) == 7 && !memcmp(buf, "3456789", 7));
	check("memory is zero at the start", zero_memory());
	check("klogctl() with a large buffer", kernel_log());
	check("sched_setaffinity()", one_cpu());
	close(pair[0]);
	close(pair[1]);
	close(fd);
}

// More than one call to the host carries.
static void messages(void)
{
	struct iovec v[2] = { { big, sizeof(big) }, { big, sizeof(big) } };
	struct msghdr m = { .msg_iov = v, .msg_iovlen = 2 };
	size_t sent = 0, got = 0, all = 2 * sizeof(big);
	int fd[2];
	ssize_t n;
	pid_t pid;

	socketpair(AF_UNIX, SOCK_STREAM, 0, fd);
	pid = fork();
	if (!pid) {
		close(fd[0]);
		while ((n = recvmsg(fd[1], &m, 0)) > 0)
			got += n;
		_exit(n || got != all || m.msg_iov != v || m.msg_iovlen != 2);
	}
	close(fd[1]);
	while (sent < all) {
		size_t left = all - sent;

		v[0].iov_len = left > sizeof(big) ? left - sizeof(big) : 0;
		v[1].iov_len = left - v[0].iov_len;
		n = sendmsg(fd[0], &m, 0);
		if (n <= 0)
			break;
		sent += n;
	}
	close(fd[0]);
	n = end_of(pid);
	check("sendmsg() and recvmsg() of 2 MiB", sent == all && !n);
}

// The kernel's task sleeps while the program computes.
/* As Python's subprocess: close on exec by ioctl(), and a fork() in between. */
static void cloexec_by_ioctl(void)
{
	int fd = open("/dev/null", O_RDONLY), st = -1;
	check("FIOCLEX", fd >= 0 && !ioctl(fd, FIOCLEX) && fcntl(fd, F_GETFD) == FD_CLOEXEC);
	pid_t p = fork();
	if (!p) _exit(fcntl(fd, F_GETFD) != FD_CLOEXEC || dup2(fd, 0) != 0);
	check("a descriptor with FIOCLEX is there after fork()", p > 0 && waitpid(p, &st, 0) == p && !st);
	close(fd);
}

/* A pipe at descriptor 0, which was closed: fork() passes it on as any other. */
static void cloexec_at_0(void)
{
	int fds[2], st = -1, saved = dup(0);
	struct f_owner_ex own = { F_OWNER_PID, getpid() }, got = { 0 };

	close(0);
	check("a pipe at the closed descriptor 0", !pipe2(fds, O_CLOEXEC) && fds[0] == 0);
	check("F_SETOWN_EX and F_GETOWN_EX", !fcntl(fds[0], F_SETOWN_EX, &own) && !fcntl(fds[0], F_GETOWN_EX, &got) &&
		got.type == own.type && got.pid == own.pid);
	pid_t p = fork();
	if (!p) _exit(fcntl(0, F_GETFD) != FD_CLOEXEC || close(0) != 0);
	check("the child has it too", p > 0 && waitpid(p, &st, 0) == p && !st);
	close(fds[0]), close(fds[1]);
	if (saved >= 0) dup2(saved, 0), close(saved);
}

/* Descriptors that are closed on exec, and come in pairs, by a message, or in numbers. */
static void cloexec_others(void)
{
	int s[2], st = -1, sent, got = -1, many[100], ok = 1;
	char c = 0, buf[CMSG_SPACE(sizeof(int))] = { 0 };
	struct iovec v = { &c, 1 };
	struct msghdr m = { .msg_iov = &v, .msg_iovlen = 1, .msg_control = buf, .msg_controllen = sizeof(buf) };
	struct cmsghdr *h = CMSG_FIRSTHDR(&m);

	check("socketpair", !socketpair(AF_UNIX, SOCK_STREAM | SOCK_CLOEXEC, 0, s));
	pid_t p = fork();
	if (!p) _exit(write(s[0], "x", 1) != 1);
	check("the child writes to a socketpair", p > 0 && waitpid(p, &st, 0) == p && !st);
	check("and this one reads it", !st && read(s[1], &c, 1) == 1 && c == 'x');

	sent = open("/dev/zero", O_RDONLY);
	h->cmsg_len = CMSG_LEN(sizeof(int)), h->cmsg_level = SOL_SOCKET, h->cmsg_type = SCM_RIGHTS;
	memcpy(CMSG_DATA(h), &sent, sizeof(int));
	check("send a descriptor", sendmsg(s[0], &m, 0) == 1);
	memset(buf, 0, sizeof(buf));
	check("receive it", recvmsg(s[1], &m, MSG_CMSG_CLOEXEC) == 1 && (h = CMSG_FIRSTHDR(&m)) && h->cmsg_type == SCM_RIGHTS);
	if (h) memcpy(&got, CMSG_DATA(h), sizeof(int));
	st = -1;
	if (!(p = fork())) _exit(read(got, &c, 1) != 1 || c);
	check("the child reads a received descriptor", p > 0 && waitpid(p, &st, 0) == p && !st);
	close(s[0]), close(s[1]), close(sent), close(got);

	for (int i = 0; i < 100; i++) ok &= (many[i] = open("/dev/zero", O_RDONLY | O_CLOEXEC)) >= 0;
	st = -1;
	if (!(p = fork())) {
		for (int i = 0; i < 100; i++) ok &= read(many[i], &c, 1) == 1;
		_exit(!ok);
	}
	check("the child has all of 100", p > 0 && waitpid(p, &st, 0) == p && !st && ok);
	for (int i = 0; i < 100; i++) close(many[i]);
}

static void cpu_time(void)
{
	struct timespec a, b;
	clock_t c = clock();

	clock_gettime(CLOCK_MONOTONIC, &a);
	do
		clock_gettime(CLOCK_MONOTONIC, &b);
	while ((b.tv_sec - a.tv_sec) * 1000 + (b.tv_nsec - a.tv_nsec) / 1000000 < 500);
	getppid();
	c = (clock() - c) / (CLOCKS_PER_SEC / 1000);
	printf("# %ld of 500 ms\n", (long)c);
	check("computing counts as CPU time, once", c > 100 && c < 750);
	c = clock();
	usleep(300000);
	check("sleeping does not count as CPU time", (clock() - c) / (CLOCKS_PER_SEC / 1000) < 100);
}

/* Offsets over 4 GB, and what lies behind the end of a call before. */
static void offsets(void)
{
	char a[3] = "", b[3] = "";
	struct iovec out[] = { { "ab", 2 }, { "cd", 2 } }, in[] = { { a, 2 }, { b, 2 } };
	off_t far = 5ll << 30;
	int fd = memfd_create("offsets", 0);

	check("pwritev() at 5 GB", pwritev(fd, out, 2, far) == 4 && lseek(fd, 0, SEEK_END) == far + 4);
	check("preadv() at 5 GB", preadv(fd, in, 2, far) == 4 && !strcmp(a, "ab") && !strcmp(b, "cd"));
	check("SEEK_DATA finds the data at 5 GB", lseek(fd, 0, SEEK_DATA) == far);
	check("SEEK_HOLE finds the hole at 0", lseek(fd, 0, SEEK_HOLE) == 0);
	check("SEEK_DATA behind the end", lseek(fd, far + 9, SEEK_DATA) == -1 && errno == ENXIO);
	close(fd);
	check("getauxval(AT_PAGESZ)", getauxval(AT_PAGESZ) == 4096);
}

int main(void)
{
	void (*volatile first)(int) = handler;
	pid_t pid;
	int n;

	memory();
	/* The linker counts functions from 1 by itself. */
	check("a handler is not SIG_IGN or SIG_HOLD", (uintptr_t)first > 2);

	waiting();
	between();
	files();
	offsets();
	handlers();
	processes();
	more_calls();
	sizes();
	messages();
	cloexec_by_ioctl();
	cloexec_at_0();
	cloexec_others();
	cpu_time();
	check("system()", WEXITSTATUS(system("exit 5")) == 5);
	pid = fork();
	if (!pid)
		for (;;)
			;
	usleep(50000);
	kill(pid, SIGTERM);
	n = end_of(pid);
	check("a signal ends a program that computes", WIFSIGNALED(n) && WTERMSIG(n) == SIGTERM);
	return failed;
}
