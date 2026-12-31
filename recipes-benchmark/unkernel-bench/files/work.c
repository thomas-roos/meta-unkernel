// SPDX-License-Identifier: MIT
// The work of the kernel and of plain C that unkernel-bench times: work TEST COUNT
#include <errno.h>
#include <fcntl.h>
#include <pthread.h>
#include <spawn.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/wait.h>
#include <unistd.h>

extern char **environ;
static char *self;

static void need(int ok, const char *what)
{
	if (ok) return;
	fprintf(stderr, "work: %s: %s\n", what, strerror(errno));
	exit(1);
}

static void reap(pid_t pid)
{
	int status;

	need(pid > 0, "start");
	need(waitpid(pid, &status, 0) == pid && status == 0, "child");
}

static void t_fork(long n)
{
	while (n--) {
		pid_t pid = fork();

		if (!pid) _exit(0);
		reap(pid);
	}
}

static void t_spawn(long n)
{
	char *argv[] = { self, "nothing", "0", NULL };
	pid_t pid;

	while (n--) {
		errno = posix_spawn(&pid, self, NULL, NULL, argv, environ);
		need(!errno, "posix_spawn");
		reap(pid);
	}
}

static void t_nothing(long n)
{
	(void)n;
}

/* n MiB through a pipe between two processes, 64 KiB at a time. */
static void t_pipe(long n)
{
	static char buf[65536];
	int fd[2];
	pid_t pid;

	need(!pipe(fd), "pipe");
	pid = fork();
	if (!pid) {
		close(fd[0]);
		for (n *= 16; n--;)
			for (size_t at = 0; at < sizeof(buf);) {
				ssize_t w = write(fd[1], buf + at, sizeof(buf) - at);

				if (w <= 0) _exit(1);
				at += w;
			}
		_exit(0);
	}
	close(fd[1]);
	while (read(fd[0], buf, sizeof(buf)) > 0);
	reap(pid);
}

/* One byte there and back: two switches between processes. */
static void t_pingpong(long n)
{
	int a[2], b[2];
	char c = 0;
	pid_t pid;

	need(!pipe(a) && !pipe(b), "pipe");
	pid = fork();
	if (!pid) {
		while (n--)
			if (read(a[0], &c, 1) != 1 || write(b[1], &c, 1) != 1) _exit(1);
		_exit(0);
	}
	while (n--) need(write(a[1], &c, 1) == 1 && read(b[0], &c, 1) == 1, "pingpong");
	reap(pid);
}

static void t_calls(long n)
{
	int fd = open("/dev/null", O_WRONLY);

	need(fd >= 0, "/dev/null");
	while (n--) need(write(fd, "", 1) == 1, "write");
}

static void t_files(long n)
{
	char name[32], buf[4096] = "";

	for (long i = 0; i < n; i++) {
		int fd;

		snprintf(name, sizeof(name), "f%ld", i);
		need((fd = open(name, O_RDWR | O_CREAT | O_TRUNC, 0600)) >= 0, name);
		need(write(fd, buf, sizeof(buf)) == sizeof(buf), name);
		need(pread(fd, buf, sizeof(buf), 0) == sizeof(buf), name);
		close(fd);
		need(!unlink(name), name);
	}
}

static void *nothing(void *p)
{
	return p;
}

static void t_threads(long n)
{
	pthread_t t;

	while (n--) {
		errno = pthread_create(&t, NULL, nothing, NULL);
		need(!errno, "pthread_create");
		pthread_join(t, NULL);
	}
}

/* n passes over 8 MiB: whole numbers, memory and branches. */
static void t_compute(long n)
{
	enum { N = 1 << 21 };
	uint32_t *v = malloc(N * sizeof(*v)), x = 1, sum = 0;

	need(v != NULL, "malloc");
	while (n--) {
		for (int i = 0; i < N; i++) {
			x ^= x << 13, x ^= x >> 17, x ^= x << 5;
			v[i] = x;
		}
		for (int i = 0; i < N; i++) {
			uint32_t y = v[v[i] % N];

			sum += y & 1 ? y : sum >> 3;
		}
	}
	printf("%u\n", sum);
	free(v);
}

static void t_float(long n)
{
	enum { N = 160 };
	static double a[N][N], b[N][N], c[N][N];

	for (int i = 0; i < N; i++)
		for (int j = 0; j < N; j++) a[i][j] = i + j, b[i][j] = i - j;
	while (n--)
		for (int i = 0; i < N; i++)
			for (int j = 0; j < N; j++) {
				double s = 0;

				for (int k = 0; k < N; k++) s += a[i][k] * b[k][j];
				c[i][j] = s + c[i][j] / 2;
			}
	printf("%g\n", c[3][7]);
}

int main(int argc, char **argv)
{
	static const struct { const char *name; void (*run)(long); } tests[] = {
		{ "fork", t_fork }, { "spawn", t_spawn }, { "nothing", t_nothing }, { "pipe", t_pipe },
		{ "pingpong", t_pingpong }, { "calls", t_calls }, { "files", t_files }, { "threads", t_threads },
		{ "compute", t_compute }, { "float", t_float },
	};

	self = getenv("BENCH_WORK");
	if (!self) self = argv[0];
	for (size_t i = 0; argc == 3 && i < sizeof(tests) / sizeof(*tests); i++)
		if (!strcmp(argv[1], tests[i].name)) {
			tests[i].run(atol(argv[2]));
			return 0;
		}
	fprintf(stderr, "usage: work TEST COUNT\n");
	return 2;
}
