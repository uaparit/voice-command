# signal-bridge

Optional: sends Signal messages for Voice Command Service. A small HTTP bridge with a token in front of
**signal-cli** (0.14.9, native), which is a linked device of your own Signal account. Messages therefore come
from you and also appear in Signal on your phone.

| Path | Content |
|---|---|
| `bridge/signal_bridge.py` | `POST /v1/send` (recipient + message) → signal-cli JSON-RPC, `GET /health`; Python standard library only |
| `deploy/` | systemd units (signal-cli, signal-bridge), configuration, nginx snippet |
| `tests/test_bridge.py` | tests against a fake signal-cli daemon: `python3 tests/test_bridge.py` |
| `INSTALL.md` | installation on a Debian server, linking via QR code |
