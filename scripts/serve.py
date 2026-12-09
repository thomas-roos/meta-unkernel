#!/usr/bin/env python3
"""Serve a deploy directory with HTTP Range support (the page reads the image
in ranges; python's http.server has none), optionally on a public URL through
tunnelmole.

    scripts/serve.py tmp/deploy/images/unkernel            # http://127.0.0.1:8080/unkernel-web/
    scripts/serve.py tmp/deploy/images/unkernel --public   # also https://<random>.tunnelmole.net/unkernel-web/

With --public, the browser asks for a password (user "unkernel"): --password,
else a random one, printed at start.
"""
import argparse, base64, functools, hmac, http.server, os, re, secrets, shutil, subprocess, sys


class Handler(http.server.SimpleHTTPRequestHandler):
    auth = None  # the expected Authorization header, or None for no password

    def send_head(self):
        if self.auth and not hmac.compare_digest(self.headers.get("Authorization", ""), self.auth):
            self.send_response(401)
            self.send_header("WWW-Authenticate", 'Basic realm="unkernel"')
            self.send_header("Content-Length", "0")
            self.end_headers()
            return None
        m = re.fullmatch(r"bytes=(\d*)-(\d*)", self.headers.get("Range", ""))
        path = self.translate_path(self.path)
        # A file's own ETag: else tunnelmole makes one from each response's
        # body, and the page sees the image change from range to range.
        if os.path.isfile(path):
            st = os.stat(path)
            self.etag = f'"{st.st_size:x}-{st.st_mtime_ns:x}"'
        if not m or not os.path.isfile(path):
            return super().send_head()
        size = os.path.getsize(path)
        start, end = m.groups()
        start, end = (int(start), min(int(end or size - 1), size - 1)) if start else (max(size - int(end), 0), size - 1)
        if start > end:
            self.send_error(416)
            return None
        f = open(path, "rb")
        f.seek(start)
        self.send_response(206)
        self.send_header("Content-Type", self.guess_type(path))
        self.send_header("Content-Range", f"bytes {start}-{end}/{size}")
        self.send_header("Content-Length", str(end - start + 1))
        self.end_headers()
        self.range_left = end - start + 1
        return f

    def copyfile(self, src, dst):
        left = getattr(self, "range_left", None)
        if left is None:
            return super().copyfile(src, dst)
        while left > 0 and (chunk := src.read(min(left, 1 << 20))):
            dst.write(chunk)
            left -= len(chunk)

    def end_headers(self):
        self.send_header("Accept-Ranges", "bytes")
        if getattr(self, "etag", None):
            self.send_header("ETag", self.etag)
        self.send_header("Cache-Control", "no-cache")
        super().end_headers()


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("dir", help="the deploy directory (with unkernel-web/ and the image)")
    ap.add_argument("--port", type=int, default=8080)
    ap.add_argument("--public", action="store_true", help="also on a public https URL through tunnelmole (npx)")
    ap.add_argument("--password", help="the password for user unkernel (default with --public: a random one)")
    a = ap.parse_args()
    password = a.password or (secrets.token_urlsafe(9) if a.public else None)
    if password:
        Handler.auth = "Basic " + base64.b64encode(f"unkernel:{password}".encode()).decode()
        print(f"user: unkernel  password: {password}", flush=True)
    server = http.server.ThreadingHTTPServer(("127.0.0.1", a.port), functools.partial(Handler, directory=a.dir))
    print(f"http://127.0.0.1:{a.port}/unkernel-web/", flush=True)
    tunnel = None
    if a.public:
        if not shutil.which("npx"):
            sys.exit("--public needs npx (Node.js) for tunnelmole")
        # ponytail: tunnelmole prints its URLs; the page is under /unkernel-web/.
        tunnel = subprocess.Popen(["npx", "-y", "tunnelmole", str(a.port)])
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass
    finally:
        if tunnel:
            tunnel.terminate()


if __name__ == "__main__":
    main()
