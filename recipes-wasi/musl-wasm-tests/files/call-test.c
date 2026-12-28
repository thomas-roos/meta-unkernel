// SPDX-License-Identifier: MIT
// System calls that wait, and signals that come before, in and between them.
#include <errno.h>
#include <fcntl.h>
#include <poll.h>
#include <setjmp.h>
#include <signal.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/prctl.h>
#include <sys/socket.h>
#include <sys/syscall.h>
#include <sys/wait.h>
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

int main(void)
{
	void (*volatile first)(int) = handler;
	pid_t pid;
	int n;

	/* The linker counts functions from 1 by itself. */
	check("a handler is not SIG_IGN or SIG_HOLD", (uintptr_t)first > 2);

	waiting();
	between();
	files();
	handlers();
	processes();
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
