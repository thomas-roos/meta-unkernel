"""ctypes for BitBake where there is no libffi: the names that it uses at import, and a C library
whose functions do nothing. BitBake calls prctl() and unshare() for things it can do without: that
tasks end with their worker, their names in ps, and a network of their own for each task."""
import errno


def c_int(value=0):
    return value


c_uint = c_size_t = c_int
c_char_p = c_void_p = bytes


def create_string_buffer(init, size=None):
    return bytearray(init)


def byref(obj):
    return obj


def get_errno():
    return errno.ENOSYS


class CDLL:
    def __init__(self, name, use_errno=False):
        if name and not name.startswith("libc.so"):
            raise OSError(name + ": no shared libraries in WebAssembly")

    def prctl(self, *args):
        return 0

    def syscall(self, *args):
        return 0

    def unshare(self, *args):
        return -1


class _Loader:
    def __getitem__(self, name):
        return CDLL(name)

    LoadLibrary = __getitem__


cdll = _Loader()
