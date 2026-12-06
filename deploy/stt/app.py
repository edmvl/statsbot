"""HTTP-сервис распознавания речи для statsbot.

Запускается на srv1 (4 CPU, без GPU): faster-whisper small, int8.
Принимает OGG/Opus от statsbot, конвертирует ffmpeg в WAV 16 kHz и возвращает текст.
"""

import asyncio
import os
import subprocess
import tempfile
from pathlib import Path

from fastapi import FastAPI, File, Header, HTTPException, UploadFile
from faster_whisper import WhisperModel

TOKEN = os.getenv("STT_TOKEN", "")
MODEL_NAME = os.getenv("STT_MODEL", "small")
LANGUAGE = os.getenv("STT_LANGUAGE", "ru")
CACHE_DIR = os.getenv("STT_CACHE", "/var/lib/stt")
THREADS = int(os.getenv("STT_THREADS", "4"))
MAX_BYTES = int(os.getenv("STT_MAX_BYTES", str(25 * 1024 * 1024)))

app = FastAPI(title="statsbot-stt")
_lock = asyncio.Lock()

model = WhisperModel(
    MODEL_NAME,
    device="cpu",
    compute_type="int8",
    cpu_threads=THREADS,
    download_root=CACHE_DIR,
)


def _transcribe(wav_path: str):
    segments, info = model.transcribe(
        wav_path,
        language=LANGUAGE,
        beam_size=1,
        vad_filter=True,
        condition_on_previous_text=False,
    )
    text = " ".join(segment.text.strip() for segment in segments).strip()
    return text, info


@app.get("/health")
async def health():
    return {"ok": True, "model": MODEL_NAME, "language": LANGUAGE}


@app.post("/transcribe")
async def transcribe(
    file: UploadFile = File(...),
    x_stt_token: str | None = Header(default=None),
):
    if not TOKEN or x_stt_token != TOKEN:
        raise HTTPException(status_code=401, detail="bad token")

    data = await file.read()
    if not data:
        raise HTTPException(status_code=400, detail="empty file")
    if len(data) > MAX_BYTES:
        raise HTTPException(status_code=413, detail="file too large")

    with tempfile.TemporaryDirectory(prefix="stt-") as work:
        ogg_path = Path(work) / "voice.ogg"
        wav_path = Path(work) / "voice.wav"
        ogg_path.write_bytes(data)

        try:
            subprocess.run(
                [
                    "ffmpeg", "-hide_banner", "-loglevel", "error", "-y",
                    "-i", str(ogg_path),
                    "-ar", "16000", "-ac", "1", "-f", "wav", str(wav_path),
                ],
                check=True,
                timeout=60,
                stdout=subprocess.DEVNULL,
                stderr=subprocess.PIPE,
            )
        except (subprocess.CalledProcessError, subprocess.TimeoutExpired) as exc:
            raise HTTPException(status_code=400, detail="cannot decode audio") from exc

        async with _lock:
            text, info = await asyncio.to_thread(_transcribe, str(wav_path))

    return {
        "text": text,
        "language": info.language,
        "duration": round(info.duration, 2),
    }
