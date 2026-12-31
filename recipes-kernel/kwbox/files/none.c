/* kwbox's tools that only aarch64 programs or the host's GPU need. */
#include <stdio.h>
#define NONE(name) int name(int argc, char **argv) { fprintf(stderr, "%s: not in this kwbox\n", argv[0]); return 127; }
NONE(kwshm_main)
NONE(kwwasi_main)
NONE(vtest_bridge_main)
