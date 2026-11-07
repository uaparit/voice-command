# signal-bridge: installation

Voice Command Service on the phone sends confirmed Signal messages to this bridge. The bridge passes them to
**signal-cli**, which is a **linked device** of your Signal account (like Signal Desktop). The message therefore
comes from you and also appears in Signal on your phone.

- **signal-cli** only listens on `127.0.0.1`; from outside only the bridge is reachable, and it can do nothing
  but "send a message to a number" (with a token).
- The bridge runs as its own user and cannot read the Signal keys.
- Messages and numbers are not logged.

## Setup

Like [pebble-stt](../stt-server/INSTALL.md), the bridge only speaks plain HTTP, and the phone reaches it over the
internet. This guide therefore puts it on the **same Debian 13 server as pebble-stt**, behind the same nginx with
HTTPS and the same domain, under `/signal/`:

```
phone (Voice Command Service) ──HTTPS──▶ nginx :443 ──▶ signal-bridge 127.0.0.1:8081 ──▶ signal-cli 127.0.0.1:7583
                                         └────────────── one Debian 13 server ──────────────────┘
```

Other setups:

- [Separate machine](#variant-separate-machine): a bit safer, see step 0.
- [Without a public domain: VPN](#variant-without-a-public-domain-vpn).
- Without pebble-stt: follow steps 1, 2 and 9 of the [pebble-stt guide](../stt-server/INSTALL.md) for the domain,
  nginx and the certificate, but in `nginx-stt.conf` replace the `location = /v1/transcribe` block with the
  content of `deploy/nginx-signal.conf`.

Placeholder: `stt.example.com` is the domain of your server (shared with pebble-stt).

---

## 0. Security

signal-cli is a full linked device of your account. Whoever takes over the machine can **write in your name**
and **read newly arriving messages** (signal-cli receives continuously, which is needed to stay linked; it keeps
the latest messages in memory but stores no attachments). It does not get older chats.

On the pebble-stt server the Signal keys are separated from the speech service by their own users
(`/var/lib/signal-cli` belongs only to `signal`). A [separate machine](#variant-separate-machine) is a bit safer,
because then a hole in another service is not just one privilege escalation away from the keys.

Emergency brake: in Signal on your phone → Settings → **Linked devices** → remove "Voice Command".

## 1. Resources

signal-cli needs about 0.3 GB RAM and 0.4 GB disk on top of pebble-stt. On its own machine, 2 cores, 1 GB RAM and
8 GB disk are enough.

## 2. Prepare the system

```bash
apt update && apt full-upgrade -y
apt install -y python3 curl ca-certificates qrencode
useradd --system --home /var/lib/signal-cli --shell /usr/sbin/nologin signal
useradd --system --no-create-home --shell /usr/sbin/nologin signal-bridge
install -d -o signal -g signal -m 700 /var/lib/signal-cli
install -d -m 755 /opt/signal-cli /opt/signal-bridge
install -d -o root -g signal-bridge -m 750 /etc/signal-bridge
```

## 3. Install signal-cli

Version 0.14.9 (native, no Java):

```bash
cd /tmp
curl -LO https://github.com/AsamK/signal-cli/releases/download/v0.14.9/signal-cli-0.14.9-Linux-native.tar.gz
echo "a8fab78b5e8053abf3db5725272957ad11d1745b9a16848ddb2ace4743dfa5d5  signal-cli-0.14.9-Linux-native.tar.gz" \
  | sha256sum -c - || { echo "Checksum wrong, stop"; exit 1; }
tar xzf signal-cli-0.14.9-Linux-native.tar.gz -C /opt/signal-cli
/opt/signal-cli/signal-cli --version      # signal-cli 0.14.9
```

The checksum was taken when downloading this version. For a newer version, take the checksum from the release
page and check it the same way; if it differs, do not continue.

## 4. Link with your Signal account

On the server (the link is written to a file and shown as a QR code in the terminal):

```bash
cd /tmp
runuser -u signal -- /opt/signal-cli/signal-cli --data-dir /var/lib/signal-cli \
  link -n "Voice Command" > /tmp/link.txt &
sleep 8
qrencode -t ansiutf8 < /tmp/link.txt
```

On your phone in **Signal** → Settings → **Linked devices** → **Link new device** → scan the QR code. The terminal
window must be large enough to show the whole code (otherwise make the font smaller).

Then wait until the background command has finished, and check:

```bash
wait
runuser -u signal -- /opt/signal-cli/signal-cli --data-dir /var/lib/signal-cli listAccounts
rm /tmp/link.txt
```

`listAccounts` must show your number.

## 5. Bridge and configuration

Copy these files from `signal-bridge/` to the server:

| File | Target |
|---|---|
| `bridge/signal_bridge.py` | `/opt/signal-bridge/signal_bridge.py` (mode 644) |
| `deploy/signal-cli.service` | `/etc/systemd/system/signal-cli.service` |
| `deploy/signal-bridge.service` | `/etc/systemd/system/signal-bridge.service` |
| `deploy/signal-bridge.env.example` | `/etc/signal-bridge/signal-bridge.env` |
| `deploy/signal-cli.env.example` | `/etc/signal-bridge/signal-cli.env` |

Create a token and fill in the configuration:

```bash
python3 -c "import secrets; print(secrets.token_urlsafe(32))"
nano /etc/signal-bridge/signal-bridge.env
chown root:signal-bridge /etc/signal-bridge/signal-bridge.env
chmod 640 /etc/signal-bridge/signal-bridge.env
nano /etc/signal-bridge/signal-cli.env      # only SIGNAL_ACCOUNT
chmod 600 /etc/signal-bridge/signal-cli.env
```

- `BRIDGE_TOKEN`: the value you just created (goes into Voice Command Service later; **not** the pebble-stt token)
- `SIGNAL_ACCOUNT`: your number from `listAccounts`, the same in both files. signal-cli only reads
  `signal-cli.env` and never sees the token.
- `BRIDGE_HOST=127.0.0.1` and `BRIDGE_PORT=8081` stay as they are (pebble-stt uses 8080).

## 6. Start

```bash
systemctl daemon-reload
systemctl enable --now signal-cli signal-bridge
systemctl status signal-cli signal-bridge --no-pager
```

## 7. Test locally

The test message goes to yourself and appears in Signal under "Note to Self":

```bash
TOKEN=$(grep ^BRIDGE_TOKEN /etc/signal-bridge/signal-bridge.env | cut -d= -f2)
ME=$(grep ^SIGNAL_ACCOUNT /etc/signal-bridge/signal-bridge.env | cut -d= -f2)
curl -sS http://127.0.0.1:8081/health; echo
curl -sS -H "Authorization: Bearer $TOKEN" \
     -d "{\"recipient\":\"$ME\",\"message\":\"Test from the Signal bridge\"}" \
     http://127.0.0.1:8081/v1/send; echo
```

Expected: `{"status": "ok"}` and `{"ok": true, "timestamp": …}`, and the message appears in Signal.

## 8. nginx

Add the content of `deploy/nginx-signal.conf` to the 443 server block of `stt.example.com` (next to
`location = /v1/transcribe`) and reload:

```bash
nginx -t && systemctl reload nginx
```

With **Caddy** instead of nginx, the `handle /signal/v1/send` block in `stt-server/deploy/Caddyfile` already does
this.

## 9. Test from outside

```bash
curl -sS -o /dev/null -w "health: HTTP %{http_code}\n" https://stt.example.com/signal/health
curl -sS -o /dev/null -w "no token: HTTP %{http_code}\n" \
     -d '{"recipient":"+15550100","message":"x"}' https://stt.example.com/signal/v1/send
```

Expected: `health: HTTP 404` (not exposed) and `no token: HTTP 401`.

## 10. Voice Command Service

In **Voice Command Service** → menu ⋮ → Service → box **Signal**:

| Field | Value |
|---|---|
| Signal bridge address | `https://stt.example.com/signal/v1/send` |
| Token | `BRIDGE_TOKEN` from above |
| Country code | your country code, e.g. `+49` (for contacts starting with 0) |

Save and tap **Send test message**. Then say e.g. "Signal to Lisa: on my way" on the watch → preview → Select.

---

## Variant: separate machine

The bridge runs on its own machine (`10.0.0.11` here) on an internal network, nginx stays on the pebble-stt
server or another proxy:

```
phone ──HTTPS──▶ nginx ──HTTP (internal network)──▶ signal-bridge 10.0.0.11:8081 ──▶ signal-cli 127.0.0.1:7583
```

| Step | Change |
|---|---|
| 5 | `BRIDGE_HOST=10.0.0.11` instead of `127.0.0.1` |
| 7 | test with `http://10.0.0.11:8081/…` |
| 8 | in `nginx-signal.conf` replace `127.0.0.1` in `proxy_pass` by `10.0.0.11` |

Port 8081 of the bridge machine should only be reachable from nginx: keep it on an internal network or add a
firewall rule (allow port 8081 only from the proxy's IP).

## Variant: without a public domain (VPN)

If the phone is connected to the server through a VPN such as [Tailscale](https://tailscale.com) or WireGuard,
the VPN already encrypts everything and no nginx is needed. Voice Command Service, however, accepts **only
`https://`** for the bridge, so you still need a certificate. With Tailscale (HTTPS certificates enabled for the
tailnet), `tailscale serve` provides one:

```bash
tailscale serve --bg --https=8443 http://127.0.0.1:8081
```

The address in Voice Command Service is then `https://<machine>.<tailnet>.ts.net:8443/v1/send`. Skip steps 8 and 9.
Without the VPN on the phone, Signal messages fail, everything else keeps working.

---

## Maintenance

| Task | Command |
|---|---|
| Logs | `journalctl -u signal-cli -u signal-bridge -n 50` |
| Update signal-cli | download the new version with its checksum as in step 3, unpack to `/opt/signal-cli`, `systemctl restart signal-cli`. Signal regularly requires current clients; on errors like "outdated", update first. |
| Unlink | in Signal on your phone: Linked devices → remove; on the server `systemctl disable --now signal-cli signal-bridge` |
| Change token | edit `signal-bridge.env`, `systemctl restart signal-bridge`, update Voice Command Service |

## Troubleshooting

| Problem | Cause / solution |
|---|---|
| `listAccounts` empty | Linking did not finish; repeat step 4. |
| `/health` → 503 | signal-cli is not running: `journalctl -u signal-cli`. |
| 502 "Specified account does not exist" | `SIGNAL_ACCOUNT` does not match `listAccounts`. |
| 502 with another text | Error from Signal (e.g. the recipient has no Signal, signal-cli outdated). |
| nginx returns 502 | Bridge not running, or `BRIDGE_HOST`/`BRIDGE_PORT` differ from `proxy_pass`. |
| "Signal: …" error on the watch | The Log tab of Voice Command Service shows the reason. |
