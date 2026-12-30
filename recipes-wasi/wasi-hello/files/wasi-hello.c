/* SPDX-License-Identifier: MIT */
#include <stdio.h>

int main(int argc, char **argv)
{
	char line[128];
	FILE *f = fopen("/etc/os-release", "r");

	if (!f || !fgets(line, sizeof(line), f)) {
		perror("/etc/os-release");
		return 1;
	}
	fclose(f);
	printf("Hello from WebAssembly, on %s", line);
	/* ferror: stdout may be line buffered, then printf already wrote. */
	return fflush(stdout) || ferror(stdout);
}
