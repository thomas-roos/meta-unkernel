/* What C++ programs need besides libc++ and musl-wasm. */
#include <errno.h>
#include <stdlib.h>

/* Clang gives a hosted program's main() this name on wasm. */
int __main_argc_argv(int, char **);
int main(int argc, char **argv)
{
	return __main_argc_argv(argc, argv);
}

/* C++ exceptions and Asyncify do not go together: no fork(), but
 * posix_spawn(), popen() and system() work. */
long __wasm_fork(void)
{
	return -ENOSYS;
}

/* Threads do not exist, so none ends. */
_Noreturn void __unmapself(void *base, unsigned long size)
{
	abort();
}
