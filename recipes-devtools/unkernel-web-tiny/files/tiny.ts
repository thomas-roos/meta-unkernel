// SPDX-License-Identifier: MIT
// The part of unkernel's browser SDK (js/web.ts) that a terminal needs, as a
// worker: the kernel with its CPUs, its console, an initramfs, and a worker
// for each WebAssembly program. No disk, network, GL, Vulkan, video or
// Tailscale: rolldown leaves them out.
//
// In a worker, as a CPU waits for another one, which a page's thread may not.
// The page sends the options first, then { input } or { size }; it gets the
// console's bytes, and at the end a string that says why.
import { bootLocalKernel, prepareKernelBoot, type KernelInstance, type Platform } from "./js/core/instance.ts";
import { spawnWebCpu, webCpuBlock } from "./js/web/cpu.ts";
import { spawnWebWasi } from "./js/web/wasi.ts";

const platform: Platform = {
	defaultKernel: () => new URL("./unkernel.wasm", import.meta.url),
	spawnCpu: spawnWebCpu,
	spawnWasi: spawnWebWasi,
	whyNoCpus: () => webCpuBlock(),
};
const page = globalThis as unknown as { postMessage(msg: Uint8Array | string): void };

let vm: Promise<KernelInstance> | undefined;
addEventListener("message", async ({ data }) => {
	if (vm) {
		const { input, size } = data;
		if (input) (await vm).write(input);
		if (size) (await vm).resize(size.cols, size.rows);
		return;
	}
	const { options, ...context } = prepareKernelBoot({
		vsock: false, wasmPrograms: { spinUs: 20 }, cmdline: "console=hvc0 kwprog.binfmt=1 kwprog.lend=1", ...data,
		onOutput: (bytes: Uint8Array) => page.postMessage(bytes),
	});
	vm = bootLocalKernel(platform, options, context);
	vm.then((k) => k.exited).then(({ kind }) => `The machine stopped (${kind}). Reload to boot again.`, (e) => `${e.message}`)
		.then((why) => page.postMessage(why));
});
