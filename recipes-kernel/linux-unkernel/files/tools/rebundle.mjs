// Put another kernel into an unkernel bundle: keep the bundle's base
// initramfs, command line and data disk template (its unkernel.* custom
// sections), drop its SMP patch (it belongs to the old kernel). With --smp,
// add the patch to the SMP build of the same tree instead.
//
//   node rebundle.mjs <unkernel/kernel/tools/bundle.mjs> <bundle.wasm> <vmlinux32.wasm> -o <out.wasm> [--smp <smp vmlinux32.wasm>]
//
// The base initramfs must match the kernel's KW_ABI_VERSION (include/kw_emu.h).
import fs from "node:fs";
import { pathToFileURL } from "node:url";

const [bundleMjs, from, kernel, o, out, s, smpKernel] = process.argv.slice(2);
if (o !== "-o" || !out || (s && (s !== "--smp" || !smpKernel)))
	throw new Error("usage: rebundle.mjs <bundle.mjs> <bundle.wasm> <vmlinux32.wasm> -o <out.wasm> [--smp <smp vmlinux32.wasm>]");
const { sections, bundle, INITRD_SECTION, CMDLINE_SECTION, DATADISK_SECTION } = await import(pathToFileURL(bundleMjs));

const src = fs.readFileSync(from);
const payload = (name) => {
	const s = sections(src).find((x) => x.id === 0 && x.name === name);
	if (!s) return undefined;
	// id, uleb size, uleb name length, name, payload
	let p = s.start + 1;
	while (src[p++] & 0x80);
	let n = 0, k = 1, c;
	do { c = src[p++]; n += (c & 0x7f) * k; k *= 128; } while (c & 0x80);
	return src.subarray(p + n, s.end);
};
const initrd = payload(INITRD_SECTION);
if (!initrd) throw new Error(`${from} has no ${INITRD_SECTION}`);
const cmdline = payload(CMDLINE_SECTION);
const r = bundle(fs.readFileSync(kernel), initrd, {
	cmdline: cmdline && new TextDecoder().decode(cmdline),
	datadisk: payload(DATADISK_SECTION),
	gzip: false,
	smp: smpKernel && fs.readFileSync(smpKernel),
});
fs.writeFileSync(out, r.bytes);
console.log(`${out}: kernel ${r.kernelBytes}, initrd ${r.initrdBytes}, data disk ${r.datadiskBytes}, SMP patch ${r.smpPatchBytes} bytes`);
