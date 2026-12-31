#include <string>
extern "C" int b_len(const char *s) { return std::string(s).size(); }
extern "C" __attribute__((visibility("hidden"), noinline)) int inner(long long x) { return (int)x + 2; }
extern "C" int b_inner(void) { return inner(0); }
