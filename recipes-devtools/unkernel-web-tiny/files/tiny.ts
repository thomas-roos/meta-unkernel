// SPDX-License-Identifier: MIT
// The part of unkernel's browser SDK (js/web.ts) that a terminal needs: the
// kernel on the page's thread, its console, and an initramfs. No worker, disk,
// network, GL, Vulkan, video or Tailscale: rolldown leaves them out.
import { bootLocalKernel, prepareKernelBoot, type CreateKernelOptions, type KernelInstance, type Platform } from "./js/core/instance.ts";

const platform: Platform = {
	defaultKernel: () => new URL("./unkernel.wasm", import.meta.url),
	absoluteUrl: (src) => new URL(src, location.href).href,
};

export async function createKernel(opts: CreateKernelOptions): Promise<KernelInstance> {
	const { options, ...context } = prepareKernelBoot({ vsock: false, ...opts });
	return bootLocalKernel(platform, options, context);
}
