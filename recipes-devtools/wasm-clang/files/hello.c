/* SPDX-License-Identifier: MIT */
/* What needs more than the compiler: a child by fork(), which Binaryen prepares, and libc. */
#include <setjmp.h>
#include <stdio.h>
#include <sys/wait.h>
#include <unistd.h>

int main(void)
{
	jmp_buf e;
	int status = 1, r = setjmp(e);

	if (!r) longjmp(e, 42);
	if (!fork()) _exit(7);
	wait(&status);
	printf("Hello %d %d\n", r, WEXITSTATUS(status));
	return 0;
}
