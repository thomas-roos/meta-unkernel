/* mmap() with MAP_SHARED: between processes, of files, with semaphores. A line "PASS: name" or "FAIL: name" each. */
#define _GNU_SOURCE
#include <errno.h>
#include <fcntl.h>
#include <pthread.h>
#include <semaphore.h>
#include <signal.h>
#include <stdatomic.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/mman.h>
#include <sys/socket.h>
#include <sys/stat.h>
#include <sys/wait.h>
#include <time.h>
#include <unistd.h>

static int bad;
static void check(const char *name, int ok)
{
	printf("%s: %s\n", ok ? "PASS" : "FAIL", name);
	if (!ok) printf("  errno %d (%s)\n", errno, strerror(errno)), bad = 1;
	fflush(stdout);
}
static int child(void (*f)(void *), void *arg)
{
	int st;
	pid_t pid = fork();

	if (!pid) f(arg), _exit(7);
	return pid > 0 && waitpid(pid, &st, 0) == pid && WIFEXITED(st) && WEXITSTATUS(st) == 7;
}
static void writes(void *p) { strcpy(p, "from the child"); }
static void counts(void *p) { for (int i = 0; i < 100000; i++) atomic_fetch_add((atomic_int *)p, 1); }
static void takes_turns(void *p)
{
	sem_t *s = p;
	for (int i = 0; i < 2000; i++) sem_wait(s), ((int *)(s + 2))[0]++, sem_post(s + 1);
}
static void *thread(void *p) { counts(p); return 0; }
static double now(void)
{
	struct timespec t;
	clock_gettime(CLOCK_MONOTONIC, &t);
	return t.tv_sec * 1e3 + t.tv_nsec / 1e6;
}

int main(void)
{
	size_t n = 5 << 20;
	char buf[64] = "", *p, *q;
	int fd, sv[2], ok;

	p = mmap(0, n, PROT_READ | PROT_WRITE, MAP_SHARED | MAP_ANONYMOUS, -1, 0);
	check("shared anonymous memory", p != MAP_FAILED);
	if (p == MAP_FAILED) return 1;
	ok = 1;
	for (size_t i = 0; i < n; i += 4093) ok &= !p[i];
	check("it is empty", ok);
	check("a child writes to it", child(writes, p + 4090) && !strcmp(p + 4090, "from the child"));

	atomic_int *c = (void *)p;
	*c = 0;
	pthread_t t;
	pid_t pid = fork();
	if (!pid) counts(c), _exit(0);
	pthread_create(&t, 0, thread, c);
	counts(c);
	pthread_join(t, 0);
	waitpid(pid, 0, 0);
	check("two processes and a thread count", *c == 300000);

	sem_t *s = (void *)(p + 8192);
	int *turns = (int *)(s + 2);
	*turns = 0;
	sem_init(s, 1, 0), sem_init(s + 1, 1, 0);
	double t0 = now();
	pid = fork();
	if (!pid) takes_turns(s), _exit(0);
	for (int i = 0; i < 2000; i++) sem_post(s), sem_wait(s + 1);
	waitpid(pid, 0, 0);
	check("semaphores between processes", *turns == 2000);
	printf("  2000 turns in %.1f ms\n", now() - t0);

	for (size_t i = 0; i < n; i++) p[i] = i * 7 >> 3;
	q = malloc(n);
	memcpy(q, p, n);
	check("memcpy() out of it", !memcmp(p, q, n));
	memmove(p + 100, p, n - 100);
	check("memmove() in it", !memcmp(p + 100, q, n - 100));
	memset(p + 4000, 5, 9000);
	check("memset()", p[3999] == q[3899] && p[4000] == 5 && p[12999] == 5 && p[13000] == q[12900]);

	fd = memfd_create("test", MFD_CLOEXEC);
	ftruncate(fd, 65536);
	char *a = mmap(0, 65536, PROT_READ | PROT_WRITE, MAP_SHARED, fd, 0), *b = mmap(0, 8192, PROT_READ, MAP_SHARED, fd, 4096);
	check("two mappings of a memfd", a != MAP_FAILED && b != MAP_FAILED);
	strcpy(a + 5000, "same page");
	check("what one has the other has", !strcmp(b + 904, "same page"));
	check("read() sees it", pread(fd, buf, 10, 5000) == 10 && !strcmp(buf, "same page"));
	check("and a mapping what write() wrote", pwrite(fd, "written", 8, 6000) == 8 && !strcmp(a + 6000, "written"));

	ftruncate(fd, 1 << 20);
	a = mremap(a, 65536, 1 << 20, MREMAP_MAYMOVE);
	check("mremap(): it grows", a != MAP_FAILED && !strcmp(a + 5000, "same page") && !a[999999]);
	a[999999] = 'z';
	check("the new part is the file's", pread(fd, buf, 1, 999999) == 1 && *buf == 'z');
	check("mremap(): it shrinks", mremap(a, 1 << 20, 65536, 0) == a && !strcmp(a + 6000, "written"));

	socketpair(AF_UNIX, SOCK_STREAM, 0, sv);
	pid = fork();
	union { struct cmsghdr h; char room[CMSG_SPACE(sizeof(int))]; } u = { 0 };
	struct iovec v = { buf, 1 };
	struct msghdr m = { .msg_iov = &v, .msg_iovlen = 1, .msg_control = &u, .msg_controllen = sizeof(u) };
	if (!pid) {
		int got = -1;
		if (recvmsg(sv[1], &m, 0) == 1 && CMSG_FIRSTHDR(&m)) memcpy(&got, CMSG_DATA(CMSG_FIRSTHDR(&m)), sizeof(got));
		char *r = mmap(0, 65536, PROT_READ | PROT_WRITE, MAP_SHARED, got, 0);
		if (r == MAP_FAILED) _exit(1);
		strcpy(r + 20000, "by a socket");
		_exit(0);
	}
	u.h = (struct cmsghdr){ .cmsg_len = CMSG_LEN(sizeof(int)), .cmsg_level = SOL_SOCKET, .cmsg_type = SCM_RIGHTS };
	memcpy(CMSG_DATA(&u.h), &fd, sizeof(fd));
	sendmsg(sv[0], &m, 0);
	waitpid(pid, 0, 0);
	check("a descriptor sent to another process", !strcmp(a + 20000, "by a socket"));

	char name[] = "/data/shared-XXXXXX";
	int f = mkstemp(name);
	ftruncate(f, 10000);
	char *d = mmap(0, 10000, PROT_READ | PROT_WRITE, MAP_SHARED, f, 0);
	check("a file on the disk", d != MAP_FAILED);
	if (d != MAP_FAILED) {
		strcpy(d + 9000, "in the file");
		check("msync()", !msync(d, 10000, MS_SYNC));
		check("its bytes in the file", pread(f, buf, 12, 9000) == 12 && !strcmp(buf, "in the file"));
		d[1] = 'x';
		check("munmap()", !munmap(d, 10000));
		sync();
		FILE *w = fopen("/proc/sys/vm/drop_caches", "w");
		if (w) fputs("3", w), fclose(w);
		check("on the disk", pread(f, buf, 2, 0) == 2 && buf[1] == 'x' && pread(f, buf, 12, 9000) == 12 && !strcmp(buf, "in the file"));
	}
	unlink(name);
	int ro = open("/etc/passwd", O_RDONLY);
	d = mmap(0, 4096, PROT_READ, MAP_SHARED, ro, 0);
	check("a file that is only read", d != MAP_FAILED && !memcmp(d, "root", 4));
	errno = 0;
	check("not writable: EACCES", mmap(0, 4096, PROT_READ | PROT_WRITE, MAP_SHARED, ro, 0) == MAP_FAILED && errno == EACCES);
	check("write() from a mapping", pwrite(fd, p + 13000, 40000, 0) == 40000 && !memcmp(a, p + 13000, 40000));
	strcpy(p + 4094, "across two pages");
	lseek(fd, 0, 0);
	check("across two pages", write(fd, p + 4094, 17) == 17 && pread(fd, buf, 17, 0) == 17 && !strcmp(buf, "across two pages"));
	memset(p, 0, 100);
	check("read() into a mapping", pread(fd, p + 4090, 17, 0) == 17 && !strcmp(p + 4090, "across two pages"));

	check("a part given back", !munmap(p + 4096, 8192));
	p[n - 1] = 3;
	check("the rest stays", p[n - 1] == 3 && child(writes, p) && !strcmp(p, "from the child"));

	for (int i = 0; i < 20; i++) {
		pid = fork();
		if (!pid) for (;;) for (size_t j = 1 << 20; j < n; j++) p[j]++;
		usleep(3000);
		kill(pid, SIGKILL);
		waitpid(pid, 0, 0);
	}
	munmap(p, n);
	ok = 1;
	for (int i = 0; i < 300 && ok; i++) {
		char *x = mmap(0, 1 << 20, PROT_READ | PROT_WRITE, MAP_SHARED | MAP_ANONYMOUS, -1, 0);
		ok = x != MAP_FAILED && !x[99999];
		if (ok) x[99999] = 1, ok = !munmap(x, 1 << 20);
	}
	check("300 times 1 MiB, after 20 killed children", ok);

	p = mmap(0, 64 << 20, PROT_READ | PROT_WRITE, MAP_SHARED | MAP_ANONYMOUS, -1, 0);
	q = calloc(1, 64 << 20);
	if (p != MAP_FAILED && q) {
		double w1, w2, r1, r2; volatile long sum = 0; long x = 0;
		memset(q, 1, 64 << 20);
		t0 = now(); memset(p, 1, 64 << 20); w1 = now() - t0;
		t0 = now(); memcpy(p, q, 64 << 20); w2 = now() - t0;
		t0 = now(); for (size_t i = 0; i < 16 << 20; i++) x += ((int *)q)[i]; r1 = now() - t0; sum += x;
		t0 = now(); for (size_t i = 0; i < 16 << 20; i++) x += ((int *)p)[i]; r2 = now() - t0; sum += x;
		printf("  64 MiB: memset() %.0f ms, memcpy() to it %.0f, int by int: own memory %.0f, shared %.0f\n", w1, w2, r1, r2);
	}
	printf("%s\n", bad ? "NOT ALL" : "ALL PASSED");
	return bad;
}
