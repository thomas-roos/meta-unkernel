"""What BitBake needs and Python for wasm32 does not have.

No memory is shared between WebAssembly processes, so multiprocessing has neither semaphores nor
Value. Here a semaphore is an eventfd and a Value a memory file: both work across fork(), which is
the only way BitBake starts its processes. See also ctypes/.
"""
import os
import select
import sys
import time
import types

# For this interpreter only: what it starts may be the other Python.
for _name in ("PYTHONHOME", "PYTHONPATH"):
    os.environ.pop(_name, None)
if "BB_PYTHON" in os.environ:
    sys.executable = os.environ["BB_PYTHON"]


class SemLock:
    SEM_VALUE_MAX = 2**31 - 1

    def __init__(self, kind, value, maxvalue, name, unlink):
        self.kind, self.maxvalue, self.name = kind, maxvalue, name
        self.handle = os.eventfd(value, os.EFD_SEMAPHORE | os.EFD_NONBLOCK | os.EFD_CLOEXEC)
        self._after_fork()

    def __del__(self):
        os.close(self.handle)

    def _after_fork(self):
        self._held, self._owner = 0, None

    def _me(self):
        import threading
        return os.getpid(), threading.get_ident()

    def _is_mine(self):
        return self._held > 0 and self._owner == self._me()

    def _count(self):
        return self._held

    def _get_value(self):
        with open("/proc/self/fdinfo/%d" % self.handle) as f:
            return next(int(line.split()[1], 16) for line in f if line.startswith("eventfd-count"))

    def _is_zero(self):
        return self._get_value() == 0

    def acquire(self, block=True, timeout=None):
        if self.kind == 0 and self._is_mine():  # RECURSIVE_MUTEX
            self._held += 1
            return True
        end = None if timeout is None else time.monotonic() + max(timeout, 0)
        while True:
            try:
                os.eventfd_read(self.handle)
                break
            except BlockingIOError:
                left = None if end is None else end - time.monotonic()
                if not block or (left is not None and left <= 0):
                    return False
                poll = select.poll()
                poll.register(self.handle, select.POLLIN)
                poll.poll(None if left is None else left * 1000)
        self._held += 1
        self._owner = self._me()
        return True

    def release(self):
        if self.kind == 0:
            if not self._is_mine():
                raise AssertionError("attempt to release recursive lock not owned by thread")
            if self._held > 1:
                self._held -= 1
                return
        elif self.maxvalue != self.SEM_VALUE_MAX and self._get_value() >= self.maxvalue:
            raise ValueError("semaphore or lock released too many times")
        self._held -= 1
        os.eventfd_write(self.handle, 1)

    def __enter__(self):
        return self.acquire()

    def __exit__(self, *args):
        self.release()


class Value:
    """multiprocessing.Value for one integer."""

    def __init__(self, typecode, value=0, *, lock=True, ctx=None):
        self._fd = os.memfd_create("Value")
        self._lock = ctx.RLock() if lock is True else lock
        self.get_lock = lambda: self._lock
        self.acquire, self.release = self._lock.acquire, self._lock.release
        self.value = value

    def __del__(self):
        os.close(self._fd)

    value = property(lambda self: int.from_bytes(os.pread(self._fd, 8, 0), "little", signed=True),
                     lambda self, v: os.pwrite(self._fd, v.to_bytes(8, "little", signed=True), 0) and None)

    def __enter__(self):
        return self._lock.__enter__()

    def __exit__(self, *args):
        self._lock.__exit__(*args)


_semaphores = types.ModuleType("_multiprocessing")
_semaphores.SemLock = SemLock
_semaphores.sem_unlink = lambda name: None
sys.modules["_multiprocessing"] = _semaphores
_shared = types.ModuleType("multiprocessing.sharedctypes")
_shared.Value = Value
sys.modules["multiprocessing.sharedctypes"] = _shared


def _private_mmap():
    """A mapping to read a file: private, as no memory is shared, also not with files."""
    import mmap

    class Mmap(mmap.mmap):
        def __new__(cls, fileno, length, *args, access=mmap.ACCESS_DEFAULT, prot=None, **kwargs):
            if access == mmap.ACCESS_READ or prot == mmap.PROT_READ:
                return super().__new__(cls, fileno, length, mmap.MAP_PRIVATE, mmap.PROT_READ, **kwargs)
            if prot is not None:
                kwargs["prot"] = prot
            return super().__new__(cls, fileno, length, *args, access=access, **kwargs)

    mmap.mmap = Mmap


_private_mmap()
