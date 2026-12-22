#!/usr/bin/env python3
# unkernel-shrinkwrap.py UNKERNEL_CHECKOUT > recipes-devtools/unkernel-web/files/npm-shrinkwrap.json
#
# After `pnpm install --frozen-lockfile` in an unkernel checkout at UNKERNEL_SRCREV:
# the SDK build tools (its devDependencies) as installed there (this host's
# platform binaries only), as an npm shrinkwrap with pnpm-lock.yaml's checksums,
# for unkernel-web's npmsw fetch.
import json, os, re, sys
root = sys.argv[1]
pkg = json.load(open(os.path.join(root, "package.json")))
lock = open(os.path.join(root, "pnpm-lock.yaml")).read()
integ = {}
cur = None
for line in lock.splitlines():
    m = re.match(r"^  \x27?(@?[^@\x27\s]+)@([^\x27:\s(]+)\x27?:$", line)
    if m: cur = m.groups(); continue
    m = re.search(r"integrity: (sha\d+-[A-Za-z0-9+/=]+)", line)
    if m and cur: integ.setdefault(cur, m.group(1))
def info(path):
    real = os.path.realpath(path)
    j = json.load(open(os.path.join(real, "package.json")))
    return real, j
packages = {"": {"name": pkg["name"], "version": pkg["version"], "devDependencies": pkg["devDependencies"]}}
placed = {}  # name -> version at top level
todo = [(n, os.path.join(root, "node_modules", n), "") for n in pkg["devDependencies"]]
seen = set()
while todo:
    name, path, parent = todo.pop(0)
    if not os.path.exists(path): continue
    real, j = info(path)
    ver = j["version"]
    key = (name, ver)
    if name not in placed: placed[name] = ver; loc = "node_modules/" + name
    elif placed[name] == ver: loc = "node_modules/" + name
    else: loc = parent + "/node_modules/" + name
    if loc in packages: continue
    i = integ.get(key)
    if not i: sys.exit(f"no integrity for {name}@{ver}")
    base = name.split("/")[-1]
    e = {"version": ver, "resolved": f"https://registry.npmjs.org/{name}/-/{base}-{ver}.tgz", "integrity": i, "dev": True}
    for k in ("dependencies", "optionalDependencies", "peerDependencies", "bin", "engines", "os", "cpu", "license"):
        if j.get(k): e[k] = j[k]
    packages[loc] = e
    sib = os.path.dirname(real) if not name.startswith("@") else os.path.dirname(os.path.dirname(real))
    for d in list(j.get("dependencies", {})) + list(j.get("optionalDependencies", {})) + list(j.get("peerDependencies", {})):
        todo.append((d, os.path.join(sib, d), loc))
print(json.dumps({"name": pkg["name"], "version": pkg["version"], "lockfileVersion": 3, "requires": True, "packages": packages}, indent=2))
