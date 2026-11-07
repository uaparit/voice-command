# pebble-stt: installation

A small HTTP service that turns recordings from the Pebble into text. It can load two engines, also both at once:

- **Parakeet** (NVIDIA Parakeet TDT 0.6B v3 via onnx-asr): about 0.5 s per request, detects the language itself.
  Default.
- **Whisper** (faster-whisper, model `large-v3-turbo`): about 6 s per request, but understands hint words (`prompt`).

The request picks the engine (`?engine=...`); without it, the first one in `STT_ENGINES` answers.

Access needs a secret token. Audio is processed in memory only, nothing is stored, the recognized text is not
logged.

## Why HTTPS in front

The phone sends the recording directly to the server, on the go over mobile data. pebble-stt itself only speaks
plain HTTP, so without encryption token and recording could be read on the way. Therefore something in front has
to provide HTTPS. This guide uses **nginx on the same server** (or Caddy, step 9). The service itself only listens
on `127.0.0.1`:

```
Pebble ──BT──▶ phone (Pebble app, JS) ──HTTPS──▶ nginx :443 ──▶ pebble-stt 127.0.0.1:8080
                                                 └──────── one Debian 13 server ────────┘
```

Other setups:

- [Separate reverse proxy](#variant-separate-reverse-proxy): nginx already runs on another machine.
- [Without a public domain: VPN](#variant-without-a-public-domain-vpn): the phone reaches the server through a
  VPN; then no nginx, no certificate and no open port are needed.

Placeholder in this guide: `stt.example.com` is your domain for the service.

---

## 0. Machine

| Resource | Recommendation |
|---|---|
| CPU | x86-64 **with AVX2**, the more cores the faster (a recognition uses all of them) |
| RAM | 4 GB: both models together need about 2.2 GB (Parakeet alone about 1.2 GB, Whisper alone about 1.8 GB) |
| Disk | 16 GB: system, Python packages (about 1.5 GB) and models (Whisper about 1.6 GB, Parakeet about 0.7 GB) |

Whisper runs on the CPU only and depends heavily on AVX2. In a container it sees the host's CPU features
automatically. **In a VM set the CPU type to `host`**, otherwise Whisper is many times slower.

The machine needs internet only for the installation and the one-time model download. In operation the service
downloads nothing.

## 1. DNS

Create an A/AAAA record for `stt.example.com` pointing to the public IP of the server.

## 2. Prepare the system

```bash
apt update && apt full-upgrade -y
apt install -y python3-venv ca-certificates curl
# AVX2 available? (must print "avx2", otherwise it gets very slow)
grep -o -m1 avx2 /proc/cpuinfo

useradd --system --home /var/lib/pebble-stt --shell /usr/sbin/nologin pebble-stt
install -d -o root -g root -m 755 /opt/pebble-stt
install -d -o pebble-stt -g pebble-stt -m 750 /var/lib/pebble-stt /var/lib/pebble-stt/models
install -d -o root -g pebble-stt -m 750 /etc/pebble-stt
```

## 3. Copy the files

| File in `stt-server/` | Target |
|---|---|
| `server/pebble_stt.py` | `/opt/pebble-stt/pebble_stt.py` |
| `deploy/pebble-stt.service` | `/etc/systemd/system/pebble-stt.service` |
| `deploy/pebble-stt.env.example` | `/etc/pebble-stt/pebble-stt.env` |
| `tests/rufe_mama_an.wav` | `/root/rufe_mama_an.wav` (for testing only) |

For example with `scp` from your computer, or `git clone` this repository on the machine and copy from there.

## 4. Python environment

```bash
python3 -m venv /opt/pebble-stt/venv
/opt/pebble-stt/venv/bin/pip install --upgrade pip
/opt/pebble-stt/venv/bin/pip install "faster-whisper==1.2.1" "onnx-asr[cpu,hub]==0.12.0"
chmod 644 /opt/pebble-stt/pebble_stt.py
```

Tested with Python 3.13 (Debian 13), faster-whisper 1.2.1 (CTranslate2 4.8.4), onnx-asr 0.12.0, onnxruntime
1.31.1 and huggingface-hub 2.4.0. If you only use one engine, you can leave out the other package.

**Telemetry:** on Linux onnxruntime otherwise sends usage data to Microsoft. The service turns that off
(`ORT_DISABLE_TELEMETRY`, also set in the unit and the configuration), as well as Hugging Face telemetry. In a
test there was not a single outgoing connection attempt afterwards.

## 5. Configuration

Create a token and edit the configuration:

```bash
python3 -c "import secrets; print(secrets.token_urlsafe(32))"
nano /etc/pebble-stt/pebble-stt.env
```

In the file:

- `STT_TOKEN=` the value you just created. **Keep it**, it goes into the watch app settings later.
- `STT_HOST=127.0.0.1` stays as it is (other values only for the variants below).
- `STT_CPU_THREADS=` as many as the machine has cores.
- `STT_ENGINES=parakeet,whisper` loads both (Parakeet is the default). Only one engine: `STT_ENGINES=parakeet`
  or `whisper`.
- The rest can stay.

Permissions (the token must not be readable by everyone):

```bash
chown root:pebble-stt /etc/pebble-stt/pebble-stt.env
chmod 640 /etc/pebble-stt/pebble-stt.env
```

## 6. Download the models once

The service itself downloads nothing (`HF_HUB_OFFLINE=1` in the unit). So fetch the models once as the service
user. `--download` loads all engines from `STT_ENGINES` (together about 2.3 GB) and exits:

```bash
cd /tmp && runuser -u pebble-stt -- bash -c \
  'set -a; . /etc/pebble-stt/pebble-stt.env; exec /opt/pebble-stt/venv/bin/python /opt/pebble-stt/pebble_stt.py --download'
```

At the end it prints `parakeet ready`, `whisper ready` and `Models in /var/lib/pebble-stt/models`.

## 7. Start the service

```bash
systemctl daemon-reload
systemctl enable --now pebble-stt
systemctl status pebble-stt
journalctl -u pebble-stt -f     # wait for "Ready on <IP>:8080" (5 to 10 s), then Ctrl+C
```

## 8. Test locally

Whisper needs 6 to 12 s depending on the cores.

```bash
TOKEN=$(grep ^STT_TOKEN /etc/pebble-stt/pebble-stt.env | cut -d= -f2)
curl -s http://127.0.0.1:8080/health; echo
curl -s -H "Authorization: Bearer $TOKEN" --data-binary @/root/rufe_mama_an.wav \
     http://127.0.0.1:8080/v1/transcribe; echo
curl -s -H "Authorization: Bearer $TOKEN" --data-binary @/root/rufe_mama_an.wav \
     "http://127.0.0.1:8080/v1/transcribe?engine=whisper"; echo
```

Expected:

```json
{"status": "ok", "default": "parakeet", "engines": {"parakeet": "nemo-parakeet-tdt-0.6b-v3", "whisper": "large-v3-turbo"}}
{"text": "Rufe Mama an.", "engine": "parakeet", "audio_sec": 1.03, "processing_ms": 251}
{"text": "Rufe Mama an.", "engine": "whisper", "audio_sec": 1.03, "processing_ms": 6710}
```

Without a token or with a wrong one you get `401`.

## 9. HTTPS with nginx

The server needs ports 80 and 443 open to the internet.

1. Install nginx and certbot: `apt install -y nginx certbot python3-certbot-nginx`
2. Copy `deploy/nginx-stt.conf` to `/etc/nginx/sites-available/stt.example.com` and adjust the domain (4×).
3. Get a certificate: `certbot certonly --nginx -d stt.example.com` (before enabling the site, which already
   refers to it). certbot renews it automatically.
4. Enable it:

```bash
ln -s /etc/nginx/sites-available/stt.example.com /etc/nginx/sites-enabled/
nginx -t && systemctl reload nginx
```

**Always run `nginx -t` before reloading.** If the configuration is invalid, nginx silently keeps running with
the old one. Typical mistake: the `limit_req_zone` line at the top of the file is missing →
`zero size shared memory zone "stt"`. From outside this looks like a wrong certificate
(`no alternative certificate subject name matches`), because another server block answers.

Notes:

- `limit_req_zone` must be in the `http` context. Files in `sites-enabled` are included there, so that fits. If
  the zone name `stt` already exists, rename it.
- `client_max_body_size 2m` is enough for 60 s of audio.
- `access_log off`: no requests are logged. Turn it on temporarily for troubleshooting.
- `/health` is deliberately not exposed.

### Alternative: Caddy

Instead of nginx and certbot, [Caddy](https://caddyserver.com) gets and renews the certificate by itself:
`apt install -y caddy`, copy `deploy/Caddyfile` to `/etc/caddy/Caddyfile`, adjust the domain,
`systemctl reload caddy`. Caddy has no built-in request limit like nginx's `limit_req`; the token still protects
the service.

## 10. Test from outside

From your computer, in the `stt-server` folder:

```bash
curl -sS -o /dev/null -w "health: HTTP %{http_code}\n" https://stt.example.com/health
curl -sS -H "Authorization: Bearer <TOKEN>" --data-binary @tests/rufe_mama_an.wav \
     https://stt.example.com/v1/transcribe; echo
curl -sS -o /dev/null -w "no token: HTTP %{http_code}\n" --data-binary @tests/rufe_mama_an.wav \
     https://stt.example.com/v1/transcribe
```

Expected: `health: HTTP 404` (not exposed), JSON as in step 8, then `no token: HTTP 401`.

## 11. Watch app

In the Voice Command settings (Service tab → Speech recognition): provider **Own server**, server address
`https://stt.example.com` (the app adds `/v1/transcribe`), access token from step 5.

## Variant: separate reverse proxy

If nginx already runs on another machine (e.g. in a home lab with several services), pebble-stt runs on an
internal machine and the proxy forwards to it:

```
phone ──HTTPS──▶ nginx (proxy machine) ──HTTP (internal network)──▶ pebble-stt 10.0.0.10:8080
```

Differences to the steps above (`10.0.0.10` = internal IP of the pebble-stt machine):

| Step | Change |
|---|---|
| 5 | `STT_HOST=10.0.0.10` instead of `127.0.0.1` |
| 8 | test with `http://10.0.0.10:8080/…` |
| 9 | on the proxy machine; in `nginx-stt.conf` replace `127.0.0.1` in `proxy_pass` by `10.0.0.10` |

Port 8080 of the pebble-stt machine should only be reachable from the proxy: keep it on an internal network or
add a firewall rule (allow port 8080 only from the proxy's IP).

## Variant: without a public domain (VPN)

If the phone is connected to the server through a VPN such as [Tailscale](https://tailscale.com) or
WireGuard, the VPN already encrypts everything. Then no domain, no certificate, no nginx and no open port are
needed:

1. Install the VPN on the server and on the phone, and keep it switched on on the phone.
2. Step 5: `STT_HOST=` the server's VPN IP (e.g. `100.x.y.z` with Tailscale); test in step 8 with that IP.
3. Skip steps 1, 9 and 10.
4. Watch app: server address `http://<VPN IP>:8080`. The settings page warns about `http://`; inside the VPN
   that is fine.

Without the VPN on the phone, speech recognition fails, everything else in Voice Command keeps working.

## API

```
POST https://stt.example.com/v1/transcribe?engine=parakeet&lang=de&prompt=<optional>
Authorization: Bearer <TOKEN>
Body: raw PCM 16 kHz, 16 bit signed little endian, mono (as the watch delivers it)
      or a WAV file with exactly this format

200 → {"text": "...", "engine": "parakeet", "audio_sec": 2.1, "processing_ms": 450}
400 → wrong format / empty body / engine not loaded
401 → token missing or wrong
413 → longer than STT_MAX_SECONDS         429 → request limit (nginx)
```

`engine` is optional (default: first in `STT_ENGINES`). `lang` and `prompt` only affect Whisper; Parakeet detects
the language itself. `prompt` is an optional hint text, e.g. names from your contacts
(`prompt=Mom, Dad, Lisa`), which helps with the spelling of rare words.

## Speed (measured)

Whisper always processes a **30-second window** internally, so the time hardly depends on the length of the
recording: a 1 s command takes as long as a 5 s sentence.

Measured with 5 threads of an Intel i7-12700H (int8, beam 1) and German test sentences from a text-to-speech
voice:

| Engine / model | Time per request | Quality |
|---|---|---|
| Parakeet v3 | about 0.25 to 0.5 s | nearly as good as turbo |
| Whisper `small` | about 1.5 s | clearly more errors |
| Whisper `medium` | about 4.2 s | similar to turbo, occasional errors |
| Whisper `large-v3-turbo` | about 6.2 to 6.8 s | best |

Parakeet has no fixed window, so it only computes as long as the recording. Without a pause at the end it
occasionally swallows the last word; the service therefore adds 0.5 s of silence at both ends.

Not faster: `chunk_length` (CTranslate2 still computes the full window) and whisper.cpp (slower than
faster-whisper on this CPU; with a smaller window it repeats sentences).

## Maintenance

| Task | Command |
|---|---|
| Logs | `journalctl -u pebble-stt -n 50` |
| Restart | `systemctl restart pebble-stt` |
| System updates | `apt update && apt full-upgrade` |
| Update Python packages | `/opt/pebble-stt/venv/bin/pip install -U faster-whisper "onnx-asr[cpu,hub]"`, restart, repeat step 8 with both engines |
| Change token | edit `pebble-stt.env`, restart, update the watch app settings |
| Other Whisper model | change `STT_WHISPER_MODEL`, repeat step 6, restart |
| Add or remove an engine | change `STT_ENGINES`, repeat step 6 if needed, restart |

**Models:** `large-v3-turbo` is the best compromise for German on a CPU. `small` answers much faster but makes
more mistakes; `large-v3` is a bit more accurate but several times slower. `STT_BEAM_SIZE=5` makes recognition a
bit more accurate and about twice as slow.

## Troubleshooting

| Problem | Cause / solution |
|---|---|
| Much slower than above (> 10 s) | No AVX2 visible (`grep avx2 /proc/cpuinfo`); in a VM set the CPU type to `host`. Or too few cores. |
| Service does not start, error about the model | Step 6 not run, or as another user; check the permissions of `/var/lib/pebble-stt`. |
| `STT_TOKEN missing or too short` | Enter the token in `pebble-stt.env` (at least 24 characters). |
| Wrong certificate / `HTTP 000` from outside | `nginx -t` shows the error (usually the missing `limit_req_zone`), see step 9. |
| nginx returns 502 | Service not running, or `STT_HOST` is not the address in `proxy_pass`. |
| 413 from nginx | Recording longer than about 60 s; raise `client_max_body_size` and `STT_MAX_SECONDS`. |
| Empty text | Only silence recorded, or wrong format (e.g. 44.1 kHz instead of 16 kHz). |
