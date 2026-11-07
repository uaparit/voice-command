#!/usr/bin/env python3
# Fake pebble-stt server for the emulator: answers every recording
# with the text from the file say.txt (re-read on every request).
#   tests/emulator/fake_stt.py 8099 say.txt
import json, sys
from http.server import BaseHTTPRequestHandler, HTTPServer

port, say = int(sys.argv[1]), sys.argv[2]


class Handler(BaseHTTPRequestHandler):
    def log_message(self, *a):
        pass

    def do_POST(self):
        self.rfile.read(int(self.headers.get("Content-Length") or 0))
        body = json.dumps({"text": open(say, encoding="utf-8").read().strip()}).encode()
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)


HTTPServer(("127.0.0.1", port), Handler).serve_forever()
