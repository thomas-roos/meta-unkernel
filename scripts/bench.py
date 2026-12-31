#!/usr/bin/env python3
"""Compare the speed of several systems: the same work (recipe unkernel-bench), in turns.

    scripts/bench.py systems.json -o result.json      # 10 rounds and a warm-up
    scripts/bench.py systems.json --quick             # 3 rounds, to see that it works
    scripts/bench.py --show result.json               # the table again

systems.json names the systems and how to run unkernel-bench there, as the last
argument or its end; the first is what the others are compared with. "files"
are hashed into the result:

    {"native":  {"cmd": ["/path/recipe-sysroot-native/usr/bin/unkernel-bench"]},
     "aarch64": {"cmd": ["node", "js/cli.ts", "unkernel.wasm", "--distro", "a.erofs", "--cpus", "16",
                         "--user", "root", "--run", "unkernel-bench"],
                 "files": ["unkernel.wasm", "a.erofs"]}}

The host's clock times the work, as a guest's own may differ. A system starts
anew in each round, so "boot" is from its start to unkernel-bench's first line.
It waits for a quiet machine before each run. Two systems differ ("*") only if
their middle halves (quartiles) do not overlap; else the difference is noise.
"""
import argparse, hashlib, json, os, platform, select, signal, statistics, subprocess, sys, time

HERE = os.path.dirname(os.path.abspath(__file__))
END = b"@done"


def busy():
    """The share of all CPUs that is busy, over half a second."""
    def read():
        t = [int(x) for x in open("/proc/stat").readline().split()[1:9]]
        return sum(t), t[3] + t[4]
    (a, i), _ = read(), time.sleep(0.5)
    b, j = read()
    return 1 - (j - i) / max(1, b - a)


def wait_quiet(limit, patience=60):
    end = time.monotonic() + patience
    while (load := busy()) > limit:
        if time.monotonic() > end:
            sys.exit(f"bench: the machine is {load:.0%} busy (limit {limit:.0%}): stop other work, or --force")
        time.sleep(2)


def parse(lines):
    """[(time, line)] with the start as time 0 -> {test: seconds}."""
    out, name, since = {}, None, 0
    for t, line in lines:
        if line == b"@boot":
            out["boot"] = t
        elif line == b"@failed":
            raise RuntimeError(f"{name} failed")
        elif line == b"@":
            out[name], name = t - since, None
        elif line.startswith(b"@") and line != END:
            name, since = line[1:].decode(), t
    return out


def run(cmd, limit):
    start = time.monotonic()
    p = subprocess.Popen(cmd, stdin=subprocess.DEVNULL, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, start_new_session=True)
    lines, rest, tail = [], b"", b""
    try:
        while not (lines and lines[-1][1] == END):
            left = start + limit - time.monotonic()
            if left <= 0 or not select.select([p.stdout], [], [], left)[0]:
                raise RuntimeError(f"no end after {limit} s")
            chunk = os.read(p.stdout.fileno(), 65536)
            now = time.monotonic() - start
            if not chunk:
                raise RuntimeError("it ended too early")
            tail = (tail + chunk)[-2000:]
            *full, rest = (rest + chunk).split(b"\n")
            lines += [(now, l.strip(b"\r\0 ")) for l in full if l.strip(b"\r\0 ").startswith(b"@")]
        return parse(lines)
    except RuntimeError as e:
        sys.exit(f"bench: {e}: {' '.join(cmd)}\n{tail.decode(errors='replace')}")
    finally:
        try:
            os.killpg(p.pid, signal.SIGKILL)
        except ProcessLookupError:
            pass
        p.wait()


def quartiles(v):
    return statistics.quantiles(v, n=4, method="inclusive") if len(v) > 1 else [v[0]] * 3


def table(result):
    systems = list(result["times"])
    tests = list(dict.fromkeys(t for s in systems for t in result["times"][s]))
    rows = [["ms: median (quartiles)", *systems]]
    for t in tests:
        row, base = [t], result["times"][systems[0]].get(t)
        for s in systems:
            v = result["times"][s].get(t)
            if not v:
                row.append("-")
                continue
            q = quartiles(v)
            cell = f"{q[1] * 1000:.0f} ({q[0] * 1000:.0f}-{q[2] * 1000:.0f})"
            if base and s != systems[0]:
                b = quartiles(base)
                cell += f" {q[1] / b[1]:.2f}x" + ("*" if min(len(v), len(base)) > 2 and (q[0] > b[2] or q[2] < b[0]) else "")
            row.append(cell)
        rows.append(row)
    rows.insert(1, ["---"] * len(rows[0]))
    return "\n".join("| " + " | ".join(r) + " |" for r in rows) + \
        f"\n\n{result['rounds']} rounds in turns. Nx: times {systems[0]}'s median. *: the middle halves do not overlap."


def facts(systems):
    def out(*cmd):
        try:
            return subprocess.run(cmd, capture_output=True, text=True, cwd=HERE).stdout.strip()
        except OSError:
            return ""
    cpu = next((l.split(":")[1].strip() for l in open("/proc/cpuinfo") if l.startswith("model name")), platform.machine())
    files = {f: hashlib.sha256(open(f, "rb").read()).hexdigest() for s in systems.values() for f in s.get("files", [])}
    return {"date": time.strftime("%Y-%m-%dT%H:%M:%S%z"), "cpu": cpu, "cpus": os.cpu_count(), "kernel": platform.release(),
            "layer": out("git", "describe", "--always", "--dirty"),
            "files": files}


def self_test():
    assert parse([(1, b"@boot"), (2, b"@fork"), (5, b"@"), (6, END)]) == {"boot": 1, "fork": 3}
    t = table({"rounds": 3, "times": {"a": {"x": [1, 1.1, 1.2]}, "b": {"x": [2, 2.1, 2.2]}, "c": {"x": [1, 1.15, 1.2], "y": [1]}}})
    assert "1.91x*" in t and "1.05x |" in t and "| y | - | - | 1000" in t, t


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("systems", nargs="?", help="the systems (JSON)")
    ap.add_argument("-o", "--output", help="write the result here (JSON)")
    ap.add_argument("--rounds", type=int, default=10)
    ap.add_argument("--quick", action="store_true", help="3 rounds")
    ap.add_argument("--only", help="only these systems (a,b)")
    ap.add_argument("--tests", default="", help="only these tests (a,b)")
    ap.add_argument("--force", action="store_true", help="on a busy machine too: the numbers mean little then")
    ap.add_argument("--limit", type=float, default=180, help="seconds for one run")
    ap.add_argument("--show", metavar="RESULT", help="print a result's table")
    ap.add_argument("--self-test", action="store_true")
    a = ap.parse_args()
    if a.self_test:
        return self_test()
    if a.show:
        return print(table(json.load(open(a.show))))
    if not a.systems:
        ap.error("which systems?")
    systems = json.load(open(a.systems))
    if a.only:
        systems = {s: systems[s] for s in a.only.split(",")}
    rounds = 3 if a.quick else a.rounds
    times = {s: {} for s in systems}
    result = {**facts(systems), "rounds": rounds, "forced": a.force, "systems": systems, "times": times}
    tests = a.tests.replace(",", " ")
    names = list(systems)
    for r in range(rounds + 1):  # round 0 warms up the host's caches
        for s in names[r % len(names):] + names[:r % len(names)]:  # nobody is always first
            cmd = list(systems[s]["cmd"])
            if tests:  # --run takes one argument, a program its own
                cmd = cmd[:-1] + [f"{cmd[-1]} {tests}"] if "--run" in cmd else cmd + tests.split()
            if not a.force:
                wait_quiet(0.05)
            got = run(cmd, a.limit)
            print(f"round {r}/{rounds} {s}: {sum(got.values()):.1f} s", file=sys.stderr, flush=True)
            if r:
                for t, v in got.items():
                    times[s].setdefault(t, []).append(v)
        if r and a.output:
            json.dump({**result, "rounds": r}, open(a.output, "w"), indent=1)
    print(table(result))


if __name__ == "__main__":
    main()
