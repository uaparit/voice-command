# Third-party software

Nothing third-party is bundled in this repository, the `.pbw` or the `.apk`. The servers download the following
when you install them:

| Software | Used by | License |
|---|---|---|
| [signal-cli](https://github.com/AsamK/signal-cli) | signal-bridge (separate program, talks via JSON-RPC) | GPL-3.0 |
| [faster-whisper](https://github.com/SYSTRAN/faster-whisper) | stt-server | MIT |
| [Whisper models](https://github.com/openai/whisper) (e.g. `large-v3-turbo`) | stt-server | MIT |
| [onnx-asr](https://github.com/istupakov/onnx-asr) | stt-server | MIT |
| [NVIDIA Parakeet TDT 0.6B v3](https://huggingface.co/nvidia/parakeet-tdt-0.6b-v3) | stt-server | CC-BY-4.0 |
| [ONNX Runtime](https://github.com/microsoft/onnxruntime) | stt-server (via onnx-asr) | MIT |

The test recording `stt-server/tests/rufe_mama_an.wav` was generated with [Piper](https://github.com/rhasspy/piper)
(voice "Thorsten", CC0).

Speech recognition services you may choose in the watch app (Pebble dictation, Groq) are run by their providers
under their own terms.
