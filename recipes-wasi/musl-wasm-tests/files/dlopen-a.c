#include <stdio.h>
int a_value = 41;
double a_mix(int a, long long b, float c) { return a + b + c; }
void a_hello(void) { puts("hello from a"); }
__attribute__((visibility("hidden"))) void a_secret(void) {}
/* The other library has another one of this name. */
__attribute__((visibility("hidden"), noinline)) int inner(void) { return 1; }
int a_inner(void) { return inner(); }
