/* Calls by pointers of another type, as GObject has them. Linked with -mcall-casts. */
#include <pthread.h>
#include <signal.h>
#include <stdio.h>
#include <stdlib.h>
#include <sys/wait.h>
#include <unistd.h>

static int failed;
static void check(const char *name, int ok) { failed |= !ok; printf("%s: %s\n", ok ? "PASS" : "FAIL", name); fflush(stdout); }

static int one(int a) { return a + 1; }
static void nothing(int *p) { *p = 5; }
static double mixed(double d, long long l) { return d + l; }
static int compare(const int *a, const int *b) { return *a - *b; }
static int forks(int *status)
{
	int pid = fork();
	if (!pid) _exit(6);
	return waitpid(pid, status, 0) == pid;
}
static void *thread(void *p) { *(int *)p = 8; return p; }
static volatile int got;
static void handler(int s) { got = s; }

/* So that the compiler does not see which function it is. */
static void *hide(void *p) { __asm__ volatile("" : "+r"(p)); return p; }

int main(void)
{
	int n = 0, v[] = { 3, 1, 2 }, st = 0;
	pthread_t t;

	check("more arguments than it has", ((int (*)(int, void *, void *))hide(one))(4, 0, 0) == 5);
	check("a result that it has not", (((int (*)(int *))hide(nothing))(&n), n == 5));
	check("the right type still", ((double (*)(double, long long))hide(mixed))(.5, 1ll << 40) == (1ll << 40) + .5);
	qsort(v, 3, sizeof *v, hide(compare));
	check("qsort()", v[0] == 1 && v[2] == 3);
	check("fork() below one", ((int (*)(int *, void *))hide(forks))(&st, 0) && WEXITSTATUS(st) == 6);
	check("a thread", !pthread_create(&t, 0, thread, &n) && !pthread_join(t, 0) && n == 8);
	signal(SIGUSR1, handler);
	raise(SIGUSR1);
	check("a signal", got == SIGUSR1);
	return failed;
}
