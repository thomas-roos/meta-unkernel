#!/bin/sh
# unkernel-bench [TEST...]: work to time, the same in every system. It prints
# "@name" before and "@" after each test; scripts/bench.py takes the time when
# it reads them, as a guest's own clock may differ.
# The shell only starts things: busybox's here, bash there.
BENCH_WORK=$(dirname "$(readlink -f "$0")")/../libexec/unkernel-bench/work; export BENCH_WORK
echo @boot
W=$BENCH_WORK
T=${TMPDIR:-/tmp}/bench.$$; mkdir -p "$T" && cd "$T" || exit 1
gawk 'BEGIN { for (i = 1; i <= 60000; i++) print (i * 7919) % 60013, "line", i }' > data

run() {
	case $1 in
	fork | spawn) $W $1 500 ;;
	pipe) $W pipe 1000 ;;
	pingpong) $W pingpong 20000 ;;
	calls) $W calls 300000 ;;
	files) $W files 5000 ;;
	threads) $W threads 500 ;;
	compute) $W compute 20 ;;
	float) $W float 60 ;;
	gawk) gawk 'BEGIN { for (i = 0; i < 2000000; i++) s += i % 7; print s }' ;;
	sort) sort -n data && sort -n data ;;
	gzip) gzip -9c data > data.gz && gzip -dc data.gz && gzip -9c data ;;
	python) python3 -c 'print(sum(i * i % 7 for i in range(1000000)))' ;;
	*) false ;;
	esac > /dev/null
}

for t in ${*:-fork spawn pipe pingpong calls files threads compute float gawk sort gzip python}; do
	run "$t" || echo "@failed"	# not timed: the engine compiles and the caches fill
	echo "@$t"
	run "$t" || echo "@failed"
	echo @
done
cd / && rm -rf "$T"
echo @done
