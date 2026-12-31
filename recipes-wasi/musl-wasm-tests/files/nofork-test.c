/* A program linked with -mno-fork: what still works without Asyncify, and what says that it does not. */
#include <errno.h>
#include <semaphore.h>
#include <setjmp.h>
#include <stdio.h>
#include <stdlib.h>
#include <signal.h>
#include <string.h>
#include <sys/wait.h>
#include <time.h>
#include <unistd.h>

static int failed;
static sem_t ticks;

static void tick(union sigval v)
{
	sem_post(v.sival_ptr);
}

static void check(const char *name, int ok)
{
	failed |= !ok;
	printf("%s: nofork: %s\n", ok ? "PASS" : "FAIL", name);
	fflush(stdout);
}

int main(int argc, char **argv)
{
	char line[16] = "", self[256];
	jmp_buf e;
	FILE *f;
	int r;

	if (argc > 1) {
		if (!setjmp(e)) longjmp(e, 1);
		return 0;
	}
	r = fork();
	if (!r) _exit(0);
	check("fork() fails", r == -1 && errno == ENOSYS);
	check("setjmp() returns once", setjmp(e) == 0);
	f = popen("echo hello", "r");
	check("popen()", f && fgets(line, sizeof line, f) && !strcmp(line, "hello\n") && pclose(f) == 0);
	snprintf(self, sizeof self, "%s longjmp 2> /dev/null", argv[0]);
	r = system(self);
	check("longjmp() ends the program", r != -1 && !(WIFEXITED(r) && WEXITSTATUS(r) == 0));
	/* musl left the timer's function by longjmp(), also when it just returned. */
	sem_init(&ticks, 0, 0);
	struct sigevent ev = { .sigev_notify = SIGEV_THREAD, .sigev_notify_function = tick, .sigev_value.sival_ptr = &ticks };
	struct itimerspec every = { { 0, 5000000 }, { 0, 5000000 } };
	struct timespec limit;
	timer_t timer;
	int n = 0;
	r = timer_create(CLOCK_MONOTONIC, &ev, &timer) || timer_settime(timer, 0, &every, NULL);
	clock_gettime(CLOCK_REALTIME, &limit);
	limit.tv_sec += 5;
	while (!r && n < 3 && !sem_timedwait(&ticks, &limit)) n++;
	check("a timer with its own thread", n == 3);
	return failed;
}
