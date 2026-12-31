/* signalfd(): what is blocked stays pending in the kernel, and is read from the descriptor. */
#include <errno.h>
#include <poll.h>
#include <signal.h>
#include <stdio.h>
#include <sys/epoll.h>
#include <sys/signalfd.h>
#include <sys/wait.h>
#include <unistd.h>

static int failed;

static void check(const char *name, int ok)
{
	failed |= !ok;
	printf("%s: signalfd: %s\n", ok ? "PASS" : "FAIL", name);
	fflush(stdout);
}

int main(void)
{
	struct signalfd_siginfo i = { 0 };
	struct epoll_event ev = { EPOLLIN };
	sigset_t s;

	sigemptyset(&s);
	sigaddset(&s, SIGUSR1);
	sigaddset(&s, SIGCHLD);
	int fd = signalfd(-1, &s, SFD_CLOEXEC | SFD_NONBLOCK);
	check("a descriptor", fd >= 0);
	sigprocmask(SIG_BLOCK, &s, 0);
	check("nothing yet", read(fd, &i, sizeof i) == -1 && errno == EAGAIN);
	kill(getpid(), SIGUSR1);
	struct pollfd p = { fd, POLLIN };
	check("poll()", poll(&p, 1, 2000) == 1);
	check("it is read", read(fd, &i, sizeof i) == sizeof i && i.ssi_signo == SIGUSR1 && i.ssi_pid == getpid());
	int e = epoll_create1(EPOLL_CLOEXEC);
	check("epoll", !epoll_ctl(e, EPOLL_CTL_ADD, fd, &ev));
	int pid = fork();
	if (!pid) _exit(3);
	check("a child that ends", epoll_wait(e, &ev, 1, 3000) == 1 &&
	      read(fd, &i, sizeof i) == sizeof i && i.ssi_signo == SIGCHLD && (int)i.ssi_pid == pid && i.ssi_status == 3);
	waitpid(pid, 0, 0);
	return failed;
}
