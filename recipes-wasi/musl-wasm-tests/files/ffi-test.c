/* libffi without a JavaScript host. */
#include <ffi.h>
#include <stdint.h>
#include <stdio.h>
#include <string.h>

static int sum22(int a, int b, int c, int d, int e, int f, int g, int h, int i, int j, int k, int l, int m, int n, int o, int p, int q, int r, int s,
	int t, int u, int v)
{
	return a + 2 * b + 3 * c + 4 * d + 5 * e + 6 * f + 7 * g + 8 * h + 9 * i + 10 * j + 11 * k + 12 * l + 13 * m + 14 * n + 15 * o + 16 * p + 17 * q +
		18 * r + 19 * s + 20 * t + 21 * u + 22 * v;
}
static double mixed(float a, int64_t b, double c) { return a + b + c; }
static signed char small(signed char a, unsigned short b) { return a + b; }
static int called;
static void nothing(void *p, int n) { called = p == &called ? n : -1; }
static float one(float f) { return f / 2; }

static int failed;
static void check(const char *name, int ok) { failed |= !ok; printf("%s: %s\n", ok ? "PASS" : "FAIL", name); }
int main(void)
{
	ffi_type *types[25];
	void *values[25];
	int v[25], want = 0;
	ffi_cif cif;
	ffi_arg r = 0;

	for (int i = 0; i < 25; i++) types[i] = &ffi_type_sint32, v[i] = i + 5, values[i] = v + i;
	for (int i = 0; i < 22; i++) want += (i + 1) * v[i];
	int ok = ffi_prep_cif(&cif, FFI_DEFAULT_ABI, 22, &ffi_type_sint32, types) == FFI_OK;
	if (ok) ffi_call(&cif, FFI_FN(sum22), &r, values);
	check("22 numbers", ok && (int)r == want);

	float a = 1.5, half; int64_t b = 1ll << 40; double c = .25, d = 0;
	ok = ffi_prep_cif(&cif, FFI_DEFAULT_ABI, 3, &ffi_type_double, (ffi_type *[]){ &ffi_type_float, &ffi_type_sint64, &ffi_type_double }) == FFI_OK;
	if (ok) ffi_call(&cif, FFI_FN(mixed), &d, (void *[]){ &a, &b, &c });
	check("float, 64 bits and double", ok && d == mixed(a, b, c));

	signed char x = -100; unsigned short y = 3;
	ok = ffi_prep_cif(&cif, FFI_DEFAULT_ABI, 2, &ffi_type_schar, (ffi_type *[]){ &ffi_type_schar, &ffi_type_ushort }) == FFI_OK;
	if (ok) ffi_call(&cif, FFI_FN(small), &r, (void *[]){ &x, &y });
	check("small ones, and a negative result", ok && (ffi_sarg)r == -97);

	void *p = &called; int n = 9;
	ok = ffi_prep_cif(&cif, FFI_DEFAULT_ABI, 2, &ffi_type_void, (ffi_type *[]){ &ffi_type_pointer, &ffi_type_sint32 }) == FFI_OK;
	if (ok) ffi_call(&cif, FFI_FN(nothing), 0, (void *[]){ &p, &n });
	check("no result", ok && called == 9);
	ok = ffi_prep_cif(&cif, FFI_DEFAULT_ABI, 1, &ffi_type_float, (ffi_type *[]){ &ffi_type_float }) == FFI_OK;
	if (ok) ffi_call(&cif, FFI_FN(one), &half, (void *[]){ &a });
	check("a float", ok && half == .75f);

	check("too many: an error", ffi_prep_cif(&cif, FFI_DEFAULT_ABI, 25, &ffi_type_void, types) != FFI_OK);
	ffi_type s = { 0, 0, FFI_TYPE_STRUCT, (ffi_type *[]){ &ffi_type_sint32, &ffi_type_sint32, 0 } };
	check("a structure: an error", ffi_prep_cif(&cif, FFI_DEFAULT_ABI, 1, &ffi_type_void, (ffi_type *[]){ &s }) != FFI_OK);
	void *code, *c2 = ffi_closure_alloc(sizeof(ffi_closure), &code);
	check("a closure: an error", c2 && ffi_prep_closure_loc(c2, &cif, 0, 0, code) != FFI_OK);
	ffi_closure_free(c2);
	return failed;
}
