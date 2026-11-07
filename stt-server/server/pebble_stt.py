#!/usr/bin/env python3
"""Small speech recognition service for Voice Command on Pebble.

Two engines, loaded alone or both at once (STT_ENGINES):
  whisper   faster-whisper (default large-v3-turbo): best quality, about 6 s per request
  parakeet  NVIDIA Parakeet TDT 0.6B v3 via onnx-asr: about 0.5-1 s, language detected

POST /v1/transcribe
  Header:  Authorization: Bearer <STT_TOKEN>
  Body:    raw PCM (16 kHz, 16 bit signed little endian, mono) -- as the watch
           delivers it -- or a WAV file with exactly this format.
  Query:   engine=whisper|parakeet (default: first in STT_ENGINES)
           lang=de (whisper only, default from STT_LANGUAGE)
           prompt=<hint words, e.g. names> (whisper only)
  Response: {"text": "...", "engine": "parakeet", "audio_sec": 2.1, "processing_ms": 850}

GET /health -> {"status": "ok", "engines": {...}} (no token; internal only, nginx does not expose it)

With --download: downloads the configured models and exits.

Configured via environment variables (see pebble-stt.env.example).
Audio is processed in memory only and never stored.
"""
import hmac
import json
import logging
import os
import sys
import threading
import time
import urllib.parse
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

# Both libraries fetch their models via the Hugging Face cache: point it to our
# own model folder before importing them.
MODEL_DIR = os.environ.get("STT_MODEL_DIR") or None
if MODEL_DIR:
    os.environ.setdefault("HF_HUB_CACHE", MODEL_DIR)
# onnxruntime (Parakeet) otherwise sends telemetry to Microsoft on Linux
os.environ.setdefault("ORT_DISABLE_TELEMETRY", "1")
os.environ.setdefault("HF_HUB_DISABLE_TELEMETRY", "1")

import numpy as np

SAMPLE_RATE = 16000

TOKEN = os.environ.get("STT_TOKEN", "")
ENGINES = [e.strip() for e in os.environ.get("STT_ENGINES", "whisper").split(",") if e.strip()]
WHISPER_MODEL = os.environ.get("STT_WHISPER_MODEL") or os.environ.get("STT_MODEL", "large-v3-turbo")
PARAKEET_MODEL = os.environ.get("STT_PARAKEET_MODEL", "nemo-parakeet-tdt-0.6b-v3")
COMPUTE_TYPE = os.environ.get("STT_COMPUTE_TYPE", "int8")
CPU_THREADS = int(os.environ.get("STT_CPU_THREADS", "0"))  # 0 = library default
BEAM_SIZE = int(os.environ.get("STT_BEAM_SIZE", "1"))
LANGUAGE = os.environ.get("STT_LANGUAGE", "de")
HOST = os.environ.get("STT_HOST", "127.0.0.1")
PORT = int(os.environ.get("STT_PORT", "8080"))
MAX_SECONDS = int(os.environ.get("STT_MAX_SECONDS", "60"))
MAX_PROMPT_CHARS = 500
# Otherwise Parakeet sometimes swallows the last word when the recording
# ends right after speaking
PARAKEET_PAD = np.zeros(SAMPLE_RATE // 2, dtype=np.float32)

log = logging.getLogger("pebble-stt")


class WhisperEngine:
    name = "whisper"

    def __init__(self):
        from faster_whisper import WhisperModel
        self.model_name = WHISPER_MODEL
        self.model = WhisperModel(WHISPER_MODEL, device="cpu", compute_type=COMPUTE_TYPE,
                                  cpu_threads=CPU_THREADS, download_root=MODEL_DIR)

    def transcribe(self, samples, language, prompt):
        segments, _ = self.model.transcribe(
            samples,
            language=language,
            beam_size=BEAM_SIZE,
            vad_filter=True,  # Trim silence at start/end
            initial_prompt=prompt or None,
            condition_on_previous_text=False,
        )
        return " ".join(s.text.strip() for s in segments).strip()


class ParakeetEngine:
    name = "parakeet"

    def __init__(self):
        import onnx_asr
        import onnxruntime as ort
        ort.disable_telemetry_events()
        options = ort.SessionOptions()
        if CPU_THREADS:
            # fixed count, otherwise onnxruntime tries to pin threads to cores
            # (in a container that fails with warnings)
            options.intra_op_num_threads = CPU_THREADS
            options.inter_op_num_threads = 1
        self.model_name = PARAKEET_MODEL
        self.model = onnx_asr.load_model(PARAKEET_MODEL, quantization="int8", sess_options=options)

    def transcribe(self, samples, language, prompt):
        padded = np.concatenate([PARAKEET_PAD, samples, PARAKEET_PAD])
        return str(self.model.recognize(padded, sample_rate=SAMPLE_RATE)).strip()


ENGINE_CLASSES = {"whisper": WhisperEngine, "parakeet": ParakeetEngine}
engines = {}
# One recognition at a time: each uses all cores anyway
engine_lock = threading.Lock()


def pcm_from_body(body: bytes) -> np.ndarray:
    """Returns the samples as float32 (-1..1). Accepts raw PCM or WAV."""
    if body[:4] == b"RIFF" and body[8:12] == b"WAVE":
        body = wav_data(body)
    if len(body) % 2:
        body = body[:-1]
    return np.frombuffer(body, dtype="<i2").astype(np.float32) / 32768.0


def wav_data(body: bytes) -> bytes:
    """Finds the data chunk of a WAV file and checks the format (16 kHz, 16 bit, mono)."""
    pos = 12
    fmt_ok = False
    while pos + 8 <= len(body):
        chunk_id = body[pos:pos + 4]
        size = int.from_bytes(body[pos + 4:pos + 8], "little")
        data = body[pos + 8:pos + 8 + size]
        if chunk_id == b"fmt ":
            fmt, channels = int.from_bytes(data[0:2], "little"), int.from_bytes(data[2:4], "little")
            rate, bits = int.from_bytes(data[4:8], "little"), int.from_bytes(data[14:16], "little")
            if (fmt, channels, rate, bits) != (1, 1, SAMPLE_RATE, 16):
                raise ValueError("WAV must be PCM 16 kHz, 16 bit, mono")
            fmt_ok = True
        elif chunk_id == b"data":
            if not fmt_ok:
                raise ValueError("WAV without fmt chunk")
            return data
        pos += 8 + size + (size & 1)
    raise ValueError("WAV without data chunk")


class Handler(BaseHTTPRequestHandler):
    server_version = "pebble-stt/1.1"
    # Otherwise a client that connects and sends nothing (more) holds a thread forever; applies per read
    timeout = float(os.environ.get("STT_IDLE_TIMEOUT", "15"))

    def log_message(self, fmt, *args):  # Access log to the journal instead of stderr
        log.info("%s %s", self.address_string(), fmt % args)

    def send_json(self, status: int, obj: dict):
        body = json.dumps(obj, ensure_ascii=False).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):
        if urllib.parse.urlsplit(self.path).path == "/health":
            self.send_json(200, {"status": "ok", "default": ENGINES[0],
                                 "engines": {n: e.model_name for n, e in engines.items()}})
        else:
            self.send_json(404, {"error": "not found"})

    def do_POST(self):
        url = urllib.parse.urlsplit(self.path)
        if url.path != "/v1/transcribe":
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
        max_bytes = MAX_SECONDS * SAMPLE_RATE * 2 + 1024
        if length <= 0:
            self.send_json(400, {"error": "empty body"})
            return
        if length > max_bytes:
            self.send_json(413, {"error": f"max. {MAX_SECONDS} s audio"})
            return
        body = self.rfile.read(length)

        query = urllib.parse.parse_qs(url.query)
        engine = engines.get(query.get("engine", [ENGINES[0]])[0])
        if engine is None:
            self.send_json(400, {"error": "engine not loaded", "engines": list(engines)})
            return
        language = query.get("lang", [LANGUAGE])[0][:5]
        prompt = query.get("prompt", [""])[0][:MAX_PROMPT_CHARS]
        try:
            samples = pcm_from_body(body)
        except ValueError as e:
            self.send_json(400, {"error": str(e)})
            return

        start = time.monotonic()
        try:
            with engine_lock:
                text = engine.transcribe(samples, language, prompt)
        except Exception:
            log.exception("Recognition failed")
            self.send_json(500, {"error": "transcription failed"})
            return
        ms = int((time.monotonic() - start) * 1000)
        audio_sec = round(len(samples) / SAMPLE_RATE, 2)
        # Deliberately no text in the log (privacy), only the duration
        log.info("%s: %.1f s audio in %d ms", engine.name, audio_sec, ms)
        self.send_json(200, {"text": text, "engine": engine.name,
                             "audio_sec": audio_sec, "processing_ms": ms})


def load_engines():
    for name in ENGINES:
        if name not in ENGINE_CLASSES:
            raise SystemExit(f"Unknown engine '{name}' in STT_ENGINES (whisper, parakeet)")
        log.info("Loading %s ...", name)
        engines[name] = ENGINE_CLASSES[name]()
        log.info("%s ready: %s", name, engines[name].model_name)


def main():
    logging.basicConfig(level=logging.INFO, format="%(levelname)s %(message)s")
    for name in ("httpx", "httpx2"):  # model download not line by line (huggingface_hub 1.x/2.x)
        logging.getLogger(name).setLevel(logging.WARNING)
    if "--download" in sys.argv[1:]:
        load_engines()
        log.info("Models in %s", MODEL_DIR or "~/.cache/huggingface")
        return
    if len(TOKEN) < 24:
        raise SystemExit("STT_TOKEN missing or too short (at least 24 characters)")
    load_engines()
    server = ThreadingHTTPServer((HOST, PORT), Handler)
    log.info("Ready on %s:%d (default: %s)", HOST, PORT, ENGINES[0])
    server.serve_forever()


if __name__ == "__main__":
    main()
