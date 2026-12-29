// SPDX-License-Identifier: MIT
// A forked WebAssembly program has to find all of its parent's memory, and a
// signal that a program sends to itself has to come before kill() returns.
#include <signal.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/wait.h>
#include <unistd.h>

#define PAGE 4096
static int failed;

static void check(const char *what, int ok)
{
	printf("%s: %s\n", ok ? "PASS" : "FAIL", what);
	fflush(stdout);
	failed |= !ok;
}

// Forks, and says whether the child finds words i * step of p with their values.
static int child_has(const uint32_t *p, size_t n, size_t step)
{
	int status;
	pid_t pid = fork();

	if (!pid) {
		for (size_t i = 0; i < n; i++)
			if (p[i] != (i % step ? 0 : (uint32_t)i + 1)) _exit(1);
		_exit(0);
	}
	return pid > 0 && waitpid(pid, &status, 0) == pid && !status;
}

static int memory(size_t pages, size_t step)
{
	size_t n = pages * PAGE / 4;
	uint32_t *p = calloc(pages, PAGE);
	int ok;

	if (!p) return 0;
	for (size_t i = 0; i < n; i += step) p[i] = i + 1;
	ok = child_has(p, n, step);
	free(p);
	return ok;
}

// A child that forks again must keep its locals, those from before its fork() too.
static __attribute__((noinline)) int nested(int level)
{
	volatile int before[600], after[600];
	int status, lost = 0;
	pid_t pid;

	for (int i = 0; i < 600; i++) before[i] = ~i;
	pid = fork();
	if (!pid) {
		for (int i = 0; i < 600; i++) after[i] = i + level;
		if (level) lost = !nested(level - 1);
		for (int i = 0; i < 600; i++) lost |= before[i] != ~i || after[i] != i + level;
		_exit(lost);
	}
	return pid > 0 && waitpid(pid, &status, 0) == pid && !status;
}

// The locals of every level have to be there when the child returns through them.
static __attribute__((noinline)) int deep(int level)
{
	volatile char mark[1000];
	int below;

	memset((char *)mark, level, sizeof(mark));
	below = level ? deep(level - 1) : (int)fork();
	for (size_t i = 0; i < sizeof(mark); i++)
		if (mark[i] != (char)level) return -2;
	return below;
}

static volatile sig_atomic_t came;

static void on_signal(int sig)
{
	came = sig;
}

static int own_signal(void)
{
	signal(SIGUSR1, on_signal);
	for (int i = 0; i < 300; i++) {
		came = 0;
		if (kill(getpid(), SIGUSR1) || came != SIGUSR1) return 0;
	}
	return 1;
}

// A program has the name that its caller gives it, not its file's.
static int own_name(const char *self)
{
	int status;
	pid_t pid = fork();

	if (!pid) {
		execl(self, "-name", "child", (char *)0);
		_exit(1);
	}
	return pid > 0 && waitpid(pid, &status, 0) == pid && WIFEXITED(status) && WEXITSTATUS(status) == 42;
}

int main(int argc, char **argv)
{
	int status = -1, pid;

	if (argc == 2) return strcmp(argv[0], "-name") ? 1 : 42;

	check("a child of a child keeps its locals", nested(3));
	check("a few pages", memory(4, 1));
	check("300 separate pages", memory(600, 2 * PAGE / 4));
	check("5 MB, more than a pipe holds", memory(1280, 1));
	check("5 MB, one word in 3 pages", memory(1280, 3 * PAGE / 4));
	pid = deep(200);
	if (!pid) _exit(7);
	check("fork deep in the stack", pid > 0 && waitpid(pid, &status, 0) == pid && WIFEXITED(status) && WEXITSTATUS(status) == 7);
	pid = fork();
	if (!pid) _exit(memory(100, 1) ? 0 : 1);
	check("fork in a forked process", pid > 0 && waitpid(pid, &status, 0) == pid && !status);
	check("a signal to itself comes before kill() returns", own_signal());
	check("exec with a name of its own", own_name(argv[0]));
	return failed;
}
