#!/usr/bin/env python3
"""Small bridge to signal-cli: it can do exactly one thing, send a Signal message.

POST /v1/send
  Header:  Authorization: Bearer <BRIDGE_TOKEN>
  Body:    {"recipient": "+491701234567", "message": "On my way."}
  Response: 200 {"ok": true, "timestamp": ...}
           400 invalid input, 401 wrong token, 502 signal-cli reports an error,
           504 signal-cli does not answer (message may have been sent anyway)

GET /health -> {"status": "ok"} if signal-cli is running (no token; internal only, nginx does not expose it)

signal-cli runs as a daemon on 127.0.0.1 only (JSON-RPC over HTTP) and cannot be
reached from outside; this bridge only exposes sending. Messages and numbers are
never logged. Python standard library only.
"""
import hmac
import json
import logging
import os
import re
import urllib.error
import urllib.request
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

TOKEN = os.environ.get("BRIDGE_TOKEN", "")
ACCOUNT = os.environ.get("SIGNAL_ACCOUNT", "")  # own number that signal-cli is linked to
RPC_URL = os.environ.get("SIGNAL_RPC_URL", "http://127.0.0.1:7583/api/v1/rpc")
CHECK_URL = RPC_URL.rsplit("/", 1)[0] + "/check"
HOST = os.environ.get("BRIDGE_HOST", "127.0.0.1")
PORT = int(os.environ.get("BRIDGE_PORT", "8080"))
MAX_MESSAGE_CHARS = 2000
E164 = re.compile(r"^\+[1-9][0-9]{6,14}$")
# signal-cli error messages sometimes name the number ("Unregistered user +49...")
NUMBER = re.compile(r"\s*\+?\d[\d ]{5,}\d")
# Otherwise a client that connects and sends nothing holds a thread forever
IDLE_TIMEOUT = float(os.environ.get("BRIDGE_IDLE_TIMEOUT", "10"))

log = logging.getLogger("signal-bridge")


# Below the time limit of Voice Command Service (14 s) so it gets a real answer
RPC_TIMEOUT = 10


def rpc(method, params, timeout=RPC_TIMEOUT):
    """JSON-RPC to signal-cli; returns result or raises RuntimeError with the error message."""
    body = json.dumps({"jsonrpc": "2.0", "method": method, "params": params, "id": 1}).encode()
    req = urllib.request.Request(RPC_URL, data=body, headers={"Content-Type": "application/json"})
    with urllib.request.urlopen(req, timeout=timeout) as resp:
        answer = json.load(resp)
    if "error" in answer:
        raise RuntimeError(answer["error"].get("message", "unknown error"))
    return answer.get("result")


def without_numbers(text):
    return NUMBER.sub("", str(text)).strip()


class Handler(BaseHTTPRequestHandler):
    server_version = "signal-bridge/1.0"
    timeout = IDLE_TIMEOUT

    def log_message(self, fmt, *args):
        log.info("%s %s", self.address_string(), fmt % args)

    def send_json(self, status, obj):
        body = json.dumps(obj, ensure_ascii=False).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):
        if self.path != "/health":
            self.send_json(404, {"error": "not found"})
            return
        try:
            with urllib.request.urlopen(CHECK_URL, timeout=5) as resp:
                ok = resp.status == 200
        except (urllib.error.URLError, OSError):
            ok = False
        self.send_json(200 if ok else 503, {"status": "ok" if ok else "signal-cli not reachable"})

    def do_POST(self):
        if self.path != "/v1/send":
            self.send_json(404, {"error": "not found"})
            return
        auth = self.headers.get("Authorization", "")
        if not hmac.compare_digest(auth.encode(), f"Bearer {TOKEN}".encode()):
            self.send_json(401, {"error": "unauthorized"})
            return
        try:
            length = int(self.headers.get("Content-Length") or 0)
        except ValueError:
            length = 0
        if length <= 0 or length > 16384:
            self.send_json(400, {"error": "bad length"})
            return
        try:
            data = json.loads(self.rfile.read(length).decode("utf-8"))
            recipient = str(data["recipient"]).strip()
            message = str(data["message"]).strip()
        except (ValueError, KeyError, TypeError):
            self.send_json(400, {"error": "expected JSON with recipient and message"})
            return
        if not E164.match(recipient):
            self.send_json(400, {"error": "recipient must be a number like +49..."})
            return
        if not message or len(message) > MAX_MESSAGE_CHARS:
            self.send_json(400, {"error": "message empty or too long"})
            return
        try:
            result = rpc("send", {"account": ACCOUNT, "recipient": [recipient], "message": message})
        except RuntimeError as e:
            log.warning("signal-cli: %s", without_numbers(e))
            self.send_json(502, {"error": without_numbers(e)})
            return
        except TimeoutError:
            # The request already reached signal-cli: the message may go out anyway
            log.warning("signal-cli does not answer")
            self.send_json(504, {"error": "no answer, may have been sent anyway"})
            return
        except (urllib.error.URLError, OSError) as e:
            log.warning("signal-cli not reachable: %s", without_numbers(e))
            self.send_json(502, {"error": "signal-cli not reachable"})
            return
        log.info("sent")  # deliberately without number and text
        self.send_json(200, {"ok": True, "timestamp": (result or {}).get("timestamp")})


def main():
    logging.basicConfig(level=logging.INFO, format="%(levelname)s %(message)s")
    if len(TOKEN) < 24:
        raise SystemExit("BRIDGE_TOKEN missing or too short (at least 24 characters)")
    if not E164.match(ACCOUNT):
        raise SystemExit("SIGNAL_ACCOUNT missing (your own number like +49...)")
    server = ThreadingHTTPServer((HOST, PORT), Handler)
    log.info("Ready on %s:%d", HOST, PORT)
    server.serve_forever()


if __name__ == "__main__":
    main()
