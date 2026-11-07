# pebble-stt

Optional speech recognition server for Voice Command: the watch app sends the recording, the server returns the
text. Choose it in the watch app settings as "Own server". Two engines, also loaded at the same time:

- **Parakeet** v3 (onnx-asr): about 0.5 s per request, detects the language itself. Default.
- **Whisper** large-v3-turbo (faster-whisper): about 6 s per request, understands hint words (`prompt`).

Runs on CPU only, needs about 2.5 GB RAM for both engines. Access needs a token; audio is processed in memory
only and never stored, the recognized text is not logged.

| Path | Content |
|---|---|
| `server/pebble_stt.py` | HTTP service: `POST /v1/transcribe` (PCM/WAV → text), `GET /health`, `--download` |
| `deploy/` | example configuration, systemd unit, nginx configuration, Caddyfile as an alternative |
| `tests/rufe_mama_an.wav` | test recording (16 kHz, mono, German "Rufe Mama an") |
| `INSTALL.md` | step-by-step installation with measurements |

Try it locally (Python 3.13):

```bash
python3 -m venv venv && venv/bin/pip install faster-whisper==1.2.1 "onnx-asr[cpu,hub]==0.12.0"
STT_TOKEN=$(python3 -c "import secrets;print(secrets.token_urlsafe(32))") \
STT_HOST=127.0.0.1 STT_ENGINES=parakeet,whisper STT_CPU_THREADS=4 venv/bin/python server/pebble_stt.py
```
