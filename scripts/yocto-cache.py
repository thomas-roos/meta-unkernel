#!/usr/bin/env python3
# SPDX-License-Identifier: MIT
"""For yocto-cache.sh: the target's finished parts and their signatures (locked-sigs.inc and
task-depends.dot in the current directory) for a guest that has no native parts.
Usage: yocto-cache.py <SSTATE_DIR> <disk> <target>"""
import glob
import os
import re
import shutil
import sys

TASKS = {"do_" + t for t in ("populate_sysroot packagedata package package_write_ipk package_qa "
                             "populate_lic deploy_source_date_epoch recipe_qa deploy").split()}
# Other names of native recipes.
ALIASES = ("patch-replacement-native virtual/fakeroot-native virtual/update-alternatives-native "
           "virtual/cross-cc virtual/cross-c++ virtual/cross-binutils").split()

sstate, disk, target = sys.argv[1:]
with open("task-depends.dot") as f:
    recipes = {name.rsplit(".do_", 1)[0] for name in re.findall(r'^"([^"]+)"', f.read(), re.M)}
native = {r for r in recipes if r.endswith("-native") or r.startswith(("clang-cross-", "llvm-project-source"))}
# The guest builds the target and Hello World itself.
finished = recipes - native - {"hello", target}

with open("locked-sigs.inc") as f:
    blocks = re.findall(r'SIGGEN_LOCKEDSIGS_(t-\S+) = "\\\n(.*?)\n    "', f.read(), re.S)
types, missing = [], []
with open(os.path.join(disk, "conf/locked-sigs.inc"), "w") as out:
    for kind, lines in blocks:
        signatures = [s for s in lines.replace("\\", " ").split() if s.split(":")[0] in finished]
        if not signatures:
            continue
        types.append(kind)
        out.write('SIGGEN_LOCKEDSIGS_%s = "%s"\n' % (kind, " \\\n    ".join(signatures)))
        for signature in signatures:
            recipe, task, value = signature.split(":")
            if task not in TASKS:
                continue
            place = os.path.join(value[:2], value[2:4])
            files = glob.glob("%s/%s/sstate:%s:*:%s_%s.tar.zst" % (sstate, place, recipe, value, task[3:]))
            if not files:
                missing.append(recipe + ":" + task)
            for name in files:
                os.makedirs(os.path.join(disk, "sstate", place), exist_ok=True)
                shutil.copy(name, os.path.join(disk, "sstate", place))
                shutil.copy(name + ".siginfo", os.path.join(disk, "sstate", place))
    out.write('SIGGEN_LOCKEDSIGS_TYPES = "%s"\n' % " ".join(types))
with open(os.path.join(disk, "conf/native.inc"), "w") as out:
    out.write('ASSUME_PROVIDED += "%s"\n' % " \\\n    ".join(sorted(native) + ALIASES))
if missing:
    sys.exit("no finished part in %s for: %s" % (sstate, " ".join(missing)))
