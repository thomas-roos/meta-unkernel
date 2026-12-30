// SPDX-License-Identifier: MIT
// What mmap() does in a WebAssembly program: a copy of a file, no shared mapping.
#include <errno.h>
#include <fcntl.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/mman.h>
#include <unistd.h>

static int failed;

static void check(const char *what, int ok)
{
	printf("%s: %s\n", ok ? "PASS" : "FAIL", what);
	failed |= !ok;
}

int main(void)
{
	static char data[10000];
	char name[] = "/tmp/mmap-test-XXXXXX", c = 0, *p, *q;
	int fd = mkstemp(name), pipes[2];

	for (int i = 0; i < sizeof(data); i++) data[i] = 'a' + i % 23;
	if (fd < 0 || pipe(pipes) || write(fd, data, sizeof(data)) != sizeof(data)) {
		perror("mmap-test");
		return 1;
	}
	unlink(name);

	p = mmap(0, sizeof(data), PROT_READ | PROT_WRITE, MAP_PRIVATE, fd, 0);
	if (p == MAP_FAILED) {
		check("private mapping of a file", 0);
		return 1;
	}
	check("private mapping of a file", !memcmp(p, data, sizeof(data)));
	check("zeros after the file's end", !p[sizeof(data)] && !p[12287]);
	p[5] = '#';
	check("a write stays private", pread(fd, &c, 1, 5) == 1 && c == data[5]);
	q = mmap(0, 4096, PROT_READ, MAP_PRIVATE, fd, 4096);
	check("mapping from an offset", q != MAP_FAILED && !memcmp(q, data + 4096, 4096));
	check("the file's position stays", lseek(fd, 0, SEEK_CUR) == sizeof(data));
	check("munmap", !munmap(p, sizeof(data)) && !munmap(q, 4096));
	check("a bad descriptor fails", mmap(0, 1, PROT_READ, MAP_PRIVATE, 99, 0) == MAP_FAILED && errno == EBADF);
	check("a pipe fails", mmap(0, 1, PROT_READ, MAP_PRIVATE, pipes[0], 0) == MAP_FAILED && errno == ENODEV);
	check("a shared mapping fails, not a silent copy",
	      mmap(0, 4096, PROT_READ, MAP_SHARED, fd, 0) == MAP_FAILED && errno == ENODEV);
	return failed;
}
