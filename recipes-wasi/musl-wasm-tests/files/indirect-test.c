/* System calls whose structures hold addresses of arrays: a socket's filter, and ioctl() of a graphics device. */
#include <drm/drm.h>
#include <errno.h>
#include <fcntl.h>
#include <linux/filter.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/ioctl.h>
#include <sys/socket.h>
#include <sys/wait.h>
#include <unistd.h>
#include <linux/input.h>

/* The kernel's, not that of a 32-bit kernel. */
_Static_assert(sizeof(struct input_event) == 24, "struct input_event");

static int failed;

static void check(const char *name, int ok)
{
	failed |= !ok;
	printf("%s: indirect: %s\n", ok ? "PASS" : "FAIL", name);
	fflush(stdout);
}

/* The first connector's modes: how many, and the first one's size. */
static int modes(int fd, struct drm_mode_modeinfo *first)
{
	uint32_t ids[8] = { 0 };
	struct drm_mode_card_res res = { .connector_id_ptr = (uintptr_t)ids, .count_connectors = 8 };
	struct drm_mode_get_connector c = { 0 };
	struct drm_mode_modeinfo *m;
	int n;

	if (ioctl(fd, DRM_IOCTL_MODE_GETRESOURCES, &res) || res.count_connectors < 1 || !ids[0]) return -1;
	if (res.connector_id_ptr != (uintptr_t)ids) return -2;
	c.connector_id = ids[0];
	if (ioctl(fd, DRM_IOCTL_MODE_GETCONNECTOR, &c)) return -3;
	n = c.count_modes;
	m = calloc(n, sizeof(*m));
	c.count_props = c.count_encoders = 0;
	c.modes_ptr = (uintptr_t)m;
	if (ioctl(fd, DRM_IOCTL_MODE_GETCONNECTOR, &c)) return -4;
	*first = m[0];
	free(m);
	return n;
}

static void filter(void)
{
	struct sock_filter no_x[] = {
		BPF_STMT(BPF_LD | BPF_B | BPF_ABS, 0),
		BPF_JUMP(BPF_JMP | BPF_JEQ | BPF_K, 'x', 0, 1),
		BPF_STMT(BPF_RET | BPF_K, 0),
		BPF_STMT(BPF_RET | BPF_K, 0xffff),
	};
	struct sock_fprog f = { 4, no_x };
	char b[4] = "";
	int s[2];

	socketpair(AF_UNIX, SOCK_DGRAM | SOCK_NONBLOCK, 0, s);
	check("a socket's filter", !setsockopt(s[1], SOL_SOCKET, SO_ATTACH_FILTER, &f, sizeof(f)));
	send(s[0], "x1", 2, 0);
	send(s[0], "y2", 2, 0);
	check("it filters", read(s[1], b, 4) == 2 && *b == 'y' && read(s[1], b, 4) == -1);
	close(s[0]);
	close(s[1]);
}

int main(void)
{
	char name[32] = "", big[300000], back[300000];
	struct drm_version v = { .name = name, .name_len = sizeof(name) - 1 };
	struct drm_mode_create_blob blob = { .data = (uintptr_t)big, .length = sizeof(big) };
	struct drm_mode_get_blob get = { .data = (uintptr_t)back, .length = sizeof(back) };
	struct drm_mode_modeinfo m = { 0 };
	int fd = open("/dev/dri/card0", O_RDWR | O_CLOEXEC), n, status;

	filter();
	if (fd < 0) {
		printf("SKIP: indirect: no display\n");
		return failed;
	}
	check("the driver's name", !ioctl(fd, DRM_IOCTL_VERSION, &v) && !strcmp(name, "virtio_gpu") && v.name_len == 10);
	n = modes(fd, &m);
	printf("%d modes, %dx%d\n", n, m.hdisplay, m.vdisplay);
	check("a display's modes", n > 0 && m.hdisplay && m.vdisplay);
	for (unsigned i = 0; i < sizeof(big); i++) big[i] = i * 7 >> 3;
	check("a large array", !ioctl(fd, DRM_IOCTL_MODE_CREATEPROPBLOB, &blob));
	get.blob_id = blob.blob_id;
	check("and back", !ioctl(fd, DRM_IOCTL_MODE_GETPROPBLOB, &get) && !memcmp(big, back, sizeof(big)));
	n = fork();
	if (!n) _exit(modes(fd, &m) > 0 && m.hdisplay ? 0 : 1);
	waitpid(n, &status, 0);
	check("after fork()", !status);
	return failed;
}
