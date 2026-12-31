#include <dlfcn.h>
int (*b_from_c(void))(const char *) { void *b = dlopen("/usr/lib/sub/libb.so.2", RTLD_NOW); return b ? (int (*)(const char *))dlsym(b, "b_len") : 0; }
