#!/usr/bin/env python3
"""Tests the bridge against a fake signal-cli daemon (JSON-RPC).
Run: python3 tests/test_bridge.py"""
import json, os, subprocess, sys, threading, time, urllib.error, urllib.request
from http.server import BaseHTTPRequestHandler, HTTPServer

calls = []

class FakeSignal(BaseHTTPRequestHandler):
    def log_message(self, *a): pass
    def do_GET(self):
        self.send_response(200 if self.path == "/api/v1/check" else 404); self.end_headers()
    def do_POST(self):
        req = json.loads(self.rfile.read(int(self.headers["Content-Length"])))
        calls.append(req)
        p = req["params"]
        if p["recipient"] == ["+4900000000"]:
            ans = {"jsonrpc": "2.0", "error": {"code": -1, "message": "Unregistered user +4900000000"}, "id": req["id"]}
        else:
            ans = {"jsonrpc": "2.0", "result": {"timestamp": 1234}, "id": req["id"]}
        b = json.dumps(ans).encode()
        self.send_response(200); self.send_header("Content-Length", str(len(b))); self.end_headers(); self.wfile.write(b)

fake = HTTPServer(("127.0.0.1", 17583), FakeSignal)
threading.Thread(target=fake.serve_forever, daemon=True).start()

TOKEN = "t" * 32
env = dict(os.environ, BRIDGE_TOKEN=TOKEN, SIGNAL_ACCOUNT="+491709999999", BRIDGE_PORT="18080", BRIDGE_IDLE_TIMEOUT="1",
           SIGNAL_RPC_URL="http://127.0.0.1:17583/api/v1/rpc")
here = os.path.dirname(os.path.abspath(__file__))
proc = subprocess.Popen([sys.executable, os.path.join(here, "..", "bridge", "signal_bridge.py")], env=env,
                        stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
time.sleep(1)

def req(path, body=None, token=TOKEN):
    data = None if body is None else (body if isinstance(body, bytes) else json.dumps(body).encode())
    r = urllib.request.Request("http://127.0.0.1:18080" + path, data=data, method="POST" if data else "GET")
    if token: r.add_header("Authorization", "Bearer " + token)
    try:
        with urllib.request.urlopen(r, timeout=5) as resp:
            return resp.status, json.load(resp)
    except urllib.error.HTTPError as e:
        return e.code, json.load(e)

failed = 0
def check(name, got, want):
    global failed
    ok = got == want
    print(("ok    " if ok else "FAIL  ") + name, "->", got, "" if ok else f"(expected {want})")
    failed += not ok

check("health", req("/health"), (200, {"status": "ok"}))
check("send", req("/v1/send", {"recipient": "+491701234567", "message": "On my way. Äöü"}),
      (200, {"ok": True, "timestamp": 1234}))
check("to signal-cli", calls[-1]["params"], {"account": "+491709999999", "recipient": ["+491701234567"],
                                             "message": "On my way. Äöü"})
check("no token", req("/v1/send", {"recipient": "+491701234567", "message": "x"}, token=None)[0], 401)
check("wrong token", req("/v1/send", {"recipient": "+491701234567", "message": "x"}, token="x" * 32)[0], 401)
check("number not E.164", req("/v1/send", {"recipient": "01701234567", "message": "x"})[0], 400)
check("empty message", req("/v1/send", {"recipient": "+491701234567", "message": " "})[0], 400)
check("no JSON", req("/v1/send", b"hallo")[0], 400)
check("signal-cli error without number", req("/v1/send", {"recipient": "+4900000000", "message": "x"}),
      (502, {"error": "Unregistered user"}))
import socket
s = socket.create_connection(("127.0.0.1", 18080))
s.sendall(b"POST /v1/send HTTP/1.1\r\n")  # header never finished
s.settimeout(5)
start = time.time()
check("hanging connection is closed", s.recv(100) == b"" and time.time() - start < 4, True)
s.close()
check("wrong path", req("/v1/rpc", {"x": 1})[0], 404)
n = len(calls)
fake.shutdown(); fake.server_close()
check("signal-cli gone", req("/v1/send", {"recipient": "+491701234567", "message": "x"}),
      (502, {"error": "signal-cli not reachable"}))
check("health without signal-cli", req("/health")[0], 503)
check("rejected requests never reach signal-cli", n, 2)

proc.terminate()
out = proc.communicate()[0]
check("log without number and text", "+49170123" in out or "+4900000000" in out or "my way" in out, False)
print("\nAll tests passed" if not failed else f"\n{failed} failed")
sys.exit(1 if failed else 0)
