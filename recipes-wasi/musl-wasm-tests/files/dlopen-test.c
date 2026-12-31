#include <dlfcn.h>
#include <stdio.h>
#include <string.h>
int (*b_from_c(void))(const char *);
static int failed;
static void check(const char *name, int ok) { failed |= !ok; printf("%s: %s\n", ok ? "PASS" : "FAIL", name); }

int main(void)
{
	void *a = dlopen("/usr/lib/x/liba.so", RTLD_NOW), *b = dlopen("libb.so.2", RTLD_NOW), *c = dlopen("libc-not.so", RTLD_NOW);
	const char *e = dlerror();
	check("a missing library", a && b && !c && e && strstr(e, "libc-not"));
	if (!a || !b) return 1;
	double (*mix)(int, long long, float) = dlsym(a, "a_mix");
	void (*hello)(void) = dlsym(a, "a_hello");
	int (*len)(const char *) = dlsym(b, "b_len"), *value = dlsym(a, "a_value");
	hello();
	check("functions and data", mix(1, 2, .5) == 3.5 && len("four") == 4 && *value == 41);
	check("a hidden one is not found", !dlsym(a, "a_secret") && dlerror());
	int (*ai)(void) = dlsym(a, "a_inner"), (*bi)(void) = dlsym(b, "b_inner");
	check("hidden ones of the same name", ai && bi && ai() == 1 && bi() == 2);
	check("from all", dlsym(dlopen(0, 0), "b_len") == (void *)len && dlsym(RTLD_DEFAULT, "a_mix") == (void *)mix);
	check("a library's own", b_from_c() == len);
	check("dlclose()", !dlclose(a) && dlclose((void *)77));
	return failed;
}
