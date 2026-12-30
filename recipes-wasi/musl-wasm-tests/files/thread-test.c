// SPDX-License-Identifier: MIT
// Threads: each is an instance of the program in a worker of the host's, on
// the same memory. What they share, what each has for itself, and how they end.
#define _GNU_SOURCE
#include <errno.h>
#include <fcntl.h>
#include <grp.h>
#include <pthread.h>
#include <semaphore.h>
#include <setjmp.h>
#include <signal.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/mman.h>
#include <sys/wait.h>
#include <time.h>
#include <unistd.h>

#define THREADS 8
static int failed;
static pthread_mutex_t lock = PTHREAD_MUTEX_INITIALIZER;
static pthread_cond_t cond = PTHREAD_COND_INITIALIZER;
static pthread_barrier_t barrier;
static pthread_key_t key;
static sem_t sem;

static void check(const char *what, int ok)
{
	printf("%s: %s\n", ok ? "PASS" : "FAIL", what);
	fflush(stdout);
	failed |= !ok;
}

// Runs f(0) to f(n - 1) in a thread each, and says whether f(i) gave base + i * step.
static int run(void *(*f)(void *), int n, long base, long step)
{
	pthread_t thread[THREADS];
	int ok = 1;

	for (long i = 0; i < n; i++)
		if (pthread_create(&thread[i], 0, f, (void *)i)) return 0;
	for (long i = 0; i < n; i++) {
		void *got;

		ok &= !pthread_join(thread[i], &got) && (long)got == base + i * step;
	}
	return ok;
}

static long count;
static void *add(void *arg)
{
	// All at once: else the first is done before the next begins.
	pthread_barrier_wait(&barrier);
	for (int i = 0; i < 100000; i++) {
		pthread_mutex_lock(&lock);
		count++;
		pthread_mutex_unlock(&lock);
	}
	return (void *)((long)arg * 2);
}

static __thread int own = 5;
static __thread char zeros[3000];
static int destroyed;
static void destroy(void *value)
{
	__atomic_add_fetch(&destroyed, 1, __ATOMIC_SEQ_CST);
}
static void *has_own(void *arg)
{
	int n = (long)arg, ok = own == 5 && !zeros[2999];

	own += n;
	zeros[2999] = 1;
	pthread_setspecific(key, arg);
	pthread_barrier_wait(&barrier);
	errno = n;
	usleep(1000);
	return (void *)(long)(ok && own == 5 + n && errno == n && pthread_getspecific(key) == arg);
}

static int turn;
static void *take_turns(void *arg)
{
	for (int i = 0; i < 2000; i++) {
		pthread_mutex_lock(&lock);
		while (turn != (long)arg) pthread_cond_wait(&cond, &lock);
		turn = !turn;
		pthread_cond_broadcast(&cond);
		pthread_mutex_unlock(&lock);
	}
	return 0;
}

static void *allocate(void *arg)
{
	unsigned random = (long)arg;
	char mark = (long)arg;

	for (int i = 0; i < 20000; i++) {
		size_t n;
		char *p;

		random = random * 1103515245 + 12345;
		// Now and then one that is a mapping of its own.
		n = i % 1000 ? 1 + random % 9000 : 300000;
		p = malloc(n);
		if (!p) return 0;
		memset(p, mark, n);
		if (p[0] != mark || p[n - 1] != mark) return 0;
		free(p);
	}
	return (void *)1;
}

static void *jump(void *arg)
{
	jmp_buf env;
	volatile int n = 0;

	if (setjmp(env) < 50) longjmp(env, ++n);
	return (void *)(long)(n == 50);
}

static void *leave(void *arg)
{
	pthread_exit((void *)33);
}

static void *fork_here(void *arg)
{
	int status;
	pid_t pid = fork();

	if (!pid) _exit(own == 5 && getpid() > 1 ? 7 : 8);
	return (void *)(long)(pid > 0 && waitpid(pid, &status, 0) == pid && WIFEXITED(status) && WEXITSTATUS(status) == 7);
}

static void *post(void *arg)
{
	sem_post(&sem);
	return 0;
}
static int detached(void)
{
	pthread_attr_t attr;
	pthread_t thread;

	pthread_attr_init(&attr);
	pthread_attr_setdetachstate(&attr, PTHREAD_CREATE_DETACHED);
	for (int i = 0; i < 300; i++) {
		if (pthread_create(&thread, &attr, post, 0)) return 0;
		sem_wait(&sem);
	}
	return 1;
}

static void *wait_for_ever(void *arg)
{
	sem_wait(&sem);
	return 0;
}
static int cancelled(void)
{
	pthread_t thread;
	void *got = 0;

	if (pthread_create(&thread, 0, wait_for_ever, 0)) return 0;
	usleep(5000);
	pthread_cancel(thread);
	return !pthread_join(thread, &got) && got == PTHREAD_CANCELED;
}

static int timed_out(void)
{
	struct timespec end;

	clock_gettime(CLOCK_REALTIME, &end);
	end.tv_nsec += 50000000;
	if (end.tv_nsec >= 1000000000) {
		end.tv_nsec -= 1000000000;
		end.tv_sec++;
	}
	return sem_timedwait(&sem, &end) == -1 && errno == ETIMEDOUT;
}

static volatile int signalled;
static void on_signal(int sig)
{
	signalled = sig;
}
static void *send_signal(void *arg)
{
	usleep(20000);
	kill(getpid(), SIGUSR1);
	return 0;
}
static int signal_ends_wait(void)
{
	struct sigaction action = { .sa_handler = on_signal };
	pthread_t thread;
	int ended;

	sigaction(SIGUSR1, &action, 0);
	if (pthread_create(&thread, 0, send_signal, 0)) return 0;
	ended = sem_wait(&sem) == -1 && errno == EINTR;
	pthread_join(thread, 0);
	return ended && signalled == SIGUSR1;
}

// A signal to one thread: its handler runs there, and ends what that one waits for.
static __thread int here;
static volatile int handled_here;
static int fds[2];
static void on_own_signal(int sig)
{
	handled_here = here;
}
static void *sleeps(void *arg)
{
	struct timespec time = { 5 }, left = { 0 };

	here = 1;
	sem_post(&sem);
	return (void *)(long)(nanosleep(&time, &left) == -1 && errno == EINTR && left.tv_sec == 4 && handled_here);
}
static void *reads(void *arg)
{
	char c;

	here = 1;
	sem_post(&sem);
	return (void *)(long)(read(fds[0], &c, 1) == -1 && errno == EINTR && handled_here);
}
static void *reads_on(void *arg)
{
	char c;

	here = 1;
	sem_post(&sem);
	return (void *)(long)(read(fds[0], &c, 1) == 1 && c == 'x' && handled_here);
}
static void *blocks(void *arg)
{
	sigset_t set, pending;
	int ok;

	here = 1;
	sigemptyset(&set);
	sigaddset(&set, SIGUSR1);
	pthread_sigmask(SIG_BLOCK, &set, 0);
	sem_post(&sem);
	pthread_kill(pthread_self(), SIGUSR1);
	sigpending(&pending);
	ok = !handled_here && sigismember(&pending, SIGUSR1) == 1;
	pthread_sigmask(SIG_UNBLOCK, &set, 0);
	return (void *)(long)(ok && handled_here);
}
static void *waits_for_signal(void *arg)
{
	sigset_t set;
	int sig = 0;

	sigemptyset(&set);
	sigaddset(&set, SIGUSR2);
	sem_post(&sem);
	return (void *)(long)(!sigwait(&set, &sig) && sig == SIGUSR2);
}
enum { NOTHING, KILL_THREAD, KILL_AND_WRITE, KILL_PROCESS, CANCEL };
static int signalled_thread(void *(*f)(void *), int flags, int what, void *want)
{
	struct sigaction action = { .sa_handler = on_own_signal, .sa_flags = flags };
	pthread_t thread;
	void *got;

	sigaction(SIGUSR1, &action, 0);
	handled_here = 0;
	if (pthread_create(&thread, 0, f, 0)) return 0;
	sem_wait(&sem);
	usleep(20000);
	if (what == KILL_THREAD || what == KILL_AND_WRITE) pthread_kill(thread, SIGUSR1);
	if (what == KILL_AND_WRITE) {
		usleep(20000);
		write(fds[1], "x", 1);
	}
	if (what == KILL_PROCESS) kill(getpid(), SIGUSR2);
	if (what == CANCEL) pthread_cancel(thread);
	return !pthread_join(thread, &got) && got == want;
}
static int process_signal(void)
{
	sigset_t set, old;
	int ok;

	signal(SIGUSR2, on_own_signal);
	sigemptyset(&set);
	sigaddset(&set, SIGUSR2);
	pthread_sigmask(SIG_BLOCK, &set, &old);
	ok = signalled_thread(waits_for_signal, 0, KILL_PROCESS, (void *)1);
	pthread_sigmask(SIG_SETMASK, &old, 0);
	return ok;
}

// Started by a cast: other machines do not look at the type of a function.
static int stored;
static void returns_nothing(void *arg)
{
	stored = *(int *)arg;
}
static int cast_function(void)
{
	pthread_t thread;
	int value = 5;

	return !pthread_create(&thread, 0, (void *(*)(void *))(void *)returns_nothing, &value) &&
	       !pthread_join(thread, 0) && stored == 5;
}

static int thread_in_child(void)
{
	int status;
	pid_t pid = fork();

	if (!pid) _exit(!run(leave, 1, 33, 0));
	return pid > 0 && waitpid(pid, &status, 0) == pid && !status;
}

// setuid() is for all threads: none may keep the rights it had.
#define SECRET "/tmp/thread-test.secret"
static int unprivileged(void)
{
	gid_t groups[4];

	return getuid() == 1000 && geteuid() == 1000 && getgid() == 1001 && getgroups(4, groups) == 1 &&
	       groups[0] == 1002 && open(SECRET, O_RDONLY) == -1 && errno == EACCES && setuid(0) == -1 && errno == EPERM;
}
static void *waits(void *arg)
{
	int privileged = !getuid() && open(SECRET, O_RDONLY) != -1;

	pthread_barrier_wait(&barrier);
	sem_wait(&sem);
	return (void *)(long)(privileged && unprivileged());
}
static void *is_unprivileged(void *arg)
{
	return (void *)(long)unprivileged();
}
static int drop_rights(void)
{
	pthread_t thread[THREADS - 1];
	gid_t group = 1002;
	int status, ok = 1;
	pid_t pid = fork();

	if (pid) return pid > 0 && waitpid(pid, &status, 0) == pid && !status;
	close(open(SECRET, O_WRONLY | O_CREAT, 0600));
	for (int i = 0; i < THREADS - 1; i++) ok &= !pthread_create(&thread[i], 0, waits, 0);
	pthread_barrier_wait(&barrier);
	ok &= !setgroups(1, &group) && !setgid(1001) && !setuid(1000) && unprivileged();
	ok &= run(is_unprivileged, 2, 1, 0);
	for (int i = 0; i < THREADS - 1; i++) sem_post(&sem);
	for (int i = 0; i < THREADS - 1; i++) {
		void *got;

		ok &= !pthread_join(thread[i], &got) && got;
	}
	_exit(!ok);
}

// One thread asks for memory, another one fills it at once. It ended the program when the memory grew.
static char *handed;
static void *fills(void *arg)
{
	char *p;

	for (int i = 0; i < 1500; i++) {
		while (!(p = __atomic_exchange_n(&handed, NULL, __ATOMIC_SEQ_CST)));
		memset(p, 1, 65536);
	}
	return arg;
}
static int new_memory(void)
{
	pthread_t t;
	void *result = NULL, *p;

	if (pthread_create(&t, NULL, fills, (void *)1)) return 0;
	for (int i = 0; i < 1500; i++) {
		p = mmap(NULL, 65536, PROT_READ | PROT_WRITE, MAP_PRIVATE | MAP_ANONYMOUS, -1, 0);
		if (p == MAP_FAILED) exit(1);
		__atomic_store_n(&handed, p, __ATOMIC_SEQ_CST);
		while (__atomic_load_n(&handed, __ATOMIC_SEQ_CST));
	}
	return !pthread_join(t, &result) && result == (void *)1;
}

// Two timers that call a function in a thread of their own, as the frame limiter of games does, and one that rings once.
static int ticks[3];
static void tick(union sigval v)
{
	__atomic_fetch_add(&ticks[v.sival_int], 1, __ATOMIC_SEQ_CST);
}
static int timers(void)
{
	static const int ms[3] = { 10, 25, 1 };
	timer_t t[3];
	struct timespec from, to;
	int ran, late, gone[3];

	clock_gettime(CLOCK_MONOTONIC, &from);
	for (int i = 0; i < 3; i++) {
		struct sigevent e = { .sigev_notify = SIGEV_THREAD, .sigev_notify_function = tick, .sigev_value.sival_int = i };
		struct itimerspec at = { .it_value.tv_nsec = ms[i] * 1000000, .it_interval.tv_nsec = i < 2 ? ms[i] * 1000000 : 0 };

		if (timer_create(CLOCK_MONOTONIC, &e, &t[i]) || timer_settime(t[i], 0, &at, NULL)) return 0;
	}
	sleep(1);
	for (int i = 0; i < 3; i++) timer_delete(t[i]);
	clock_gettime(CLOCK_MONOTONIC, &to);
	ran = (to.tv_sec - from.tv_sec) * 1000 + (to.tv_nsec - from.tv_nsec) / 1000000;
	usleep(50000);
	memcpy(gone, ticks, sizeof(gone));
	usleep(100000);
	// Half may be lost: the PC may be busy.
	late = ticks[0] < ran / 20 || ticks[0] > ran / 10 + 2 || ticks[1] < ran / 50 || ticks[1] > ran / 25 + 2 || ticks[2] != 1;
	if (late || memcmp(gone, ticks, sizeof(gone))) printf("# %d %d %d ticks in %d ms\n", ticks[0], ticks[1], ticks[2], ran);
	return !late && !memcmp(gone, ticks, sizeof(gone));
}

// Not all of 4 GiB, which few programs at a time could have in a browser, but more than the reserve when asked for.
static int memory_held(void)
{
	size_t held = __builtin_wasm_memory_size(0) >> 4; // in MiB
	char *big = mmap(0, 700 << 20, PROT_READ | PROT_WRITE, MAP_PRIVATE | MAP_ANONYMOUS, -1, 0);
	int ok = held >= 512 && held < 1024 && big != MAP_FAILED;

	if (big != MAP_FAILED) {
		big[(700 << 20) - 1] = 1;
		munmap(big, 700 << 20);
	}
	if (!ok) printf("# %zu MiB held, mmap: %p\n", held, (void *)big);
	return ok;
}

int main(void)
{
	int ok = 1;

	pthread_barrier_init(&barrier, 0, THREADS);
	pthread_key_create(&key, destroy);
	sem_init(&sem, 0, 0);
	ok = run(add, THREADS, 0, 2);
	check("a mutex", ok && count == THREADS * 100000);
	check("thread-local data, errno and keys", run(has_own, THREADS, 1, 0) && own == 5);
	// No destructor for a value that is NULL, the first one's.
	check("destructors of keys", destroyed == THREADS - 1);
	check("a condition variable", run(take_turns, 2, 0, 0));
	check("malloc() in all threads at once", run(allocate, THREADS, 1, 0));
	check("new memory of another thread", new_memory());
	check("setjmp() in threads", run(jump, THREADS, 1, 0));
	check("pthread_exit()", run(leave, THREADS, 33, 0));
	check("fork() in threads", run(fork_here, 4, 1, 0));
	check("300 detached threads", detached());
	check("pthread_cancel() of a thread that waits", cancelled());
	check("sem_timedwait()", timed_out());
	check("a signal ends a wait for another thread", signal_ends_wait());
	check("pthread_kill() ends a sleep", signalled_thread(sleeps, 0, KILL_THREAD, (void *)1));
	pipe(fds);
	check("pthread_kill() ends a read()", signalled_thread(reads, 0, KILL_THREAD, (void *)1));
	check("with SA_RESTART it goes on", signalled_thread(reads_on, SA_RESTART, KILL_AND_WRITE, (void *)1));
	check("a blocked signal of a thread", signalled_thread(blocks, 0, NOTHING, (void *)1));
	check("timers with a thread each", timers());
	check("sigwait() in a thread", process_signal());
	check("pthread_cancel() ends a sleep", signalled_thread(sleeps, 0, CANCEL, PTHREAD_CANCELED));
	check("pthread_cancel() ends a read()", signalled_thread(reads, 0, CANCEL, PTHREAD_CANCELED));
	check("a function that returns nothing", cast_function());
	check("a thread in a forked child", thread_in_child());
	check("setuid() changes all threads", drop_rights());
	unlink(SECRET);
	ok = 1;
	for (int i = 0; i < 1000 && ok; i++) ok = run(leave, 1, 33, 0);
	check("1000 threads one after another", ok);
	check("the memory held", memory_held());
	return failed;
}
