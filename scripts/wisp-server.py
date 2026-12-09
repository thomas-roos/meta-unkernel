#!/usr/bin/env python3
"""A Wisp server for meta-unkernel's page, with nothing but Python 3.

The page's Network field takes its URL (ws://127.0.0.1:6001/): the guest's TCP
connections then leave from this machine. Only the pages given with --origin
may use it, and guests cannot reach private, LAN or loopback addresses.

    scripts/wisp-server.py --origin https://<user>.github.io

Wisp: https://github.com/MercuryWorkshop/wisp-protocol (v1, TCP streams only).
"""
import argparse, asyncio, base64, hashlib, ipaddress, socket, struct

BUFFER = 128  # packets a client may send on a stream before a CONTINUE
CONNECT, DATA, CONTINUE, CLOSE = 1, 2, 3, 4
VOLUNTARY, INVALID, UNREACHABLE, TIMEOUT, REFUSED, BLOCKED = 0x02, 0x41, 0x42, 0x43, 0x44, 0x48


def allowed_origin(origin, origins):
    # An allowed origin without a port allows any port.
    return any(origin == o or origin.rsplit(":", 1)[0] == o for o in origins if origin)


def public(ip):
    a = ipaddress.ip_address(ip)
    return a.is_global and not a.is_multicast


async def websocket_frames(reader):
    """Yields (opcode, payload) of whole messages; control frames as they come."""
    message, first = b"", None
    while True:
        b0, b1 = await reader.readexactly(2)
        n = b1 & 0x7F
        if n == 126:
            n, = struct.unpack("!H", await reader.readexactly(2))
        elif n == 127:
            n, = struct.unpack("!Q", await reader.readexactly(8))
        mask = await reader.readexactly(4) if b1 & 0x80 else b"\0\0\0\0"
        data = await reader.readexactly(n)
        if b1 & 0x80:  # unmask with one big-integer XOR
            data = (int.from_bytes(data, "big") ^ int.from_bytes((mask * (n // 4 + 1))[:n], "big")).to_bytes(n, "big")
        opcode = b0 & 0x0F
        if opcode >= 8:
            yield opcode, data
            continue
        message += data
        first = first or opcode
        if b0 & 0x80:
            yield first, message
            message, first = b"", None


def websocket_frame(opcode, payload):
    n = len(payload)
    head = bytes([0x80 | opcode])
    head += bytes([n]) if n < 126 else struct.pack("!BH", 126, n) if n < 65536 else struct.pack("!BQ", 127, n)
    return head + payload


class Session:
    def __init__(self, writer):
        self.ws = writer
        self.streams = {}  # id -> (queue of data for the remote, task)

    def send(self, kind, sid, payload=b""):
        if not self.ws.is_closing():
            self.ws.write(websocket_frame(2, struct.pack("<BI", kind, sid) + payload))

    def close(self, sid, reason=None):
        stream = self.streams.pop(sid, None)
        if stream:
            stream[1].cancel()
            if reason is not None:
                self.send(CLOSE, sid, bytes([reason]))

    async def stream(self, sid, host, port, queue):
        try:
            infos = await asyncio.get_running_loop().getaddrinfo(host, port, type=socket.SOCK_STREAM)
            ips = [i[4][0] for i in infos]
            if not any(public(ip) for ip in ips):
                return self.close(sid, BLOCKED)
            ip = next(ip for ip in ips if public(ip))
            reader, writer = await asyncio.wait_for(asyncio.open_connection(ip, port), 20)
        except asyncio.TimeoutError:
            return self.close(sid, TIMEOUT)
        except ConnectionRefusedError:
            return self.close(sid, REFUSED)
        except OSError:
            return self.close(sid, UNREACHABLE)

        async def upstream():  # client -> remote, in order, with backpressure
            written = 0
            while (data := await queue.get()) is not None:
                writer.write(data)
                await writer.drain()
                written += 1
                if written % (BUFFER // 2) == 0:
                    self.send(CONTINUE, sid, struct.pack("<I", BUFFER))
            writer.write_eof()

        up = asyncio.create_task(upstream())
        try:
            while data := await reader.read(65536):
                self.send(DATA, sid, data)
                await self.ws.drain()
            self.close(sid, VOLUNTARY)
        except OSError:
            self.close(sid, UNREACHABLE)
        finally:
            up.cancel()
            writer.close()

    def packet(self, p):
        if len(p) < 5:
            return
        kind, sid = struct.unpack_from("<BI", p)
        body = p[5:]
        if kind == CONNECT and len(body) >= 3:
            stype, port = struct.unpack_from("<BH", body)
            if stype != 1:  # ponytail: TCP only; the guest's clock needs no NTP
                return self.send(CLOSE, sid, bytes([INVALID]))
            queue = asyncio.Queue()
            self.streams[sid] = (queue, asyncio.create_task(self.stream(sid, body[3:].decode(), port, queue)))
        elif kind == DATA and sid in self.streams:
            self.streams[sid][0].put_nowait(body)
        elif kind == CLOSE and sid in self.streams:
            self.streams[sid][0].put_nowait(None)
            self.close(sid)


async def handle(reader, writer, origins):
    try:
        head = await asyncio.wait_for(reader.readuntil(b"\r\n\r\n"), 10)
    except (asyncio.TimeoutError, asyncio.IncompleteReadError, asyncio.LimitOverrunError):
        return writer.close()
    lines = head.decode("latin-1").split("\r\n")
    headers = {k.strip().lower(): v.strip() for k, _, v in (l.partition(":") for l in lines[1:] if ":" in l)}
    origin = headers.get("origin", "")
    if headers.get("upgrade", "").lower() != "websocket" or "sec-websocket-key" not in headers:
        writer.write(b"HTTP/1.1 426 Upgrade Required\r\nContent-Length: 0\r\n\r\n")
        return writer.close()
    if not allowed_origin(origin, origins):
        print(f"refused {origin or '(no origin)'}", flush=True)
        writer.write(b"HTTP/1.1 403 Forbidden\r\nContent-Length: 0\r\n\r\n")
        return writer.close()
    accept = base64.b64encode(hashlib.sha1((headers["sec-websocket-key"] + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").encode()).digest())
    writer.write(b"HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: " + accept + b"\r\n\r\n")
    print(f"connected {origin}", flush=True)
    session = Session(writer)
    session.send(CONTINUE, 0, struct.pack("<I", BUFFER))
    try:
        async for opcode, data in websocket_frames(reader):
            if opcode == 2:
                session.packet(data)
            elif opcode == 8:
                writer.write(websocket_frame(8, data[:2]))
                break
            elif opcode == 9:
                writer.write(websocket_frame(10, data))
    except (asyncio.IncompleteReadError, ConnectionError):
        pass
    finally:
        for sid in list(session.streams):
            session.close(sid)
        writer.close()


async def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--origin", action="append", help="a page allowed to use it, e.g. https://<user>.github.io "
                    "(repeatable; without a port: any port; default: http://localhost and http://127.0.0.1)")
    ap.add_argument("--host", default="127.0.0.1")
    ap.add_argument("--port", type=int, default=6001)
    a = ap.parse_args()
    origins = a.origin or ["http://localhost", "http://127.0.0.1"]
    server = await asyncio.start_server(lambda r, w: handle(r, w, origins), a.host, a.port)
    print(f"Wisp server on ws://{a.host}:{a.port}/ for {' '.join(origins)}", flush=True)
    async with server:
        await server.serve_forever()


if __name__ == "__main__":
    try:
        asyncio.run(main())
    except KeyboardInterrupt:
        pass
