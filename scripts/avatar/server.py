"""Private, single-stream SoulX-FlashHead Lite adapter. Run from the upstream checkout."""
import gc
import json
import os
import sys
import socketserver
import subprocess
from narration import batches, blocks, sentences, speech
import threading
import time
from fractions import Fraction
from http.server import BaseHTTPRequestHandler
from pathlib import Path

import av
import numpy as np
import torch
from flash_head.inference import (
    get_audio_embedding, get_base_data, get_infer_params, get_pipeline, run_pipeline,
)

ROOT = Path.cwd().parent
SOCKET = ROOT / "avatar.sock"
RATE, FPS = 16000, 25
IDLE_SECONDS = 900
MIN_FREE = 8192 * 1024**2


def load_model():
    model = get_pipeline(1, str(ROOT / "models/SoulX-FlashHead-1_3B"),
                         "lite", str(ROOT / "models/wav2vec2-base-960h"))
    get_base_data(model, os.environ["AVATAR_PORTRAIT"], 42, False)
    cfg = get_infer_params()
    if (cfg["sample_rate"], cfg["tgt_fps"], cfg["width"], cfg["height"]) != (RATE, FPS, 512, 512):
        raise RuntimeError("Unexpected Lite configuration")
    return model


def video_frames(model, chunks):
    # Keep motion within one utterance only. Never carry audio across callers.
    model.reset_person_name()
    cfg = get_infer_params()
    overlap = cfg["motion_frames_num"]
    stride = (cfg["frame_num"] - overlap) * RATE // FPS
    end = cfg["cached_audio_duration"] * FPS
    history = np.zeros(cfg["cached_audio_duration"] * RATE, dtype=np.float32)
    samples = RATE // FPS
    for raw in blocks(chunks, stride * 2):
        pcm = np.frombuffer(raw, dtype="<i2").astype(np.float32) / 32768
        history = np.roll(history, -stride)
        history[-stride:] = 0
        history[-stride:][:len(pcm)] = pcm
        embedding = get_audio_embedding(model, history, end - cfg["frame_num"], end)
        batch = run_pipeline(model, embedding)[overlap:].byte().cpu().numpy()
        for i in range(0, len(pcm), samples):
            # Round only the answer tail to one frame so both clocks stay aligned.
            audio = pcm[i:i + samples]
            if len(audio) < samples:
                audio = np.pad(audio, (0, samples - len(audio)))
            yield batch[i // samples], audio


def stream_mp4(output, model, chunks):
    options = {"movflags": "empty_moov+default_base_moof+frag_keyframe", "flush_packets": "1"}
    with av.open(output, "w", format="mp4", options=options) as container:
        video = container.add_stream("libx264", rate=FPS)
        video.width = video.height = 512
        video.pix_fmt = "yuv420p"
        video.options = {"preset": "veryfast", "tune": "zerolatency", "crf": "21"}
        video.codec_context.thread_count = 3
        video.codec_context.gop_size = 8
        audio = container.add_stream("aac", rate=RATE)
        audio.layout = "mono"
        audio.bit_rate = 48000
        samples = RATE // FPS
        for index, (rgb, sound) in enumerate(video_frames(model, chunks)):
            vf = av.VideoFrame.from_ndarray(rgb, format="rgb24")
            vf.pts, vf.time_base = index, Fraction(1, FPS)
            container.mux(video.encode(vf))
            start = samples * index
            af = av.AudioFrame.from_ndarray(sound[None, :], "fltp", "mono")
            af.sample_rate, af.pts, af.time_base = RATE, start, Fraction(1, RATE)
            container.mux(audio.encode(af))
        container.mux(video.encode())
        container.mux(audio.encode())


class Server(socketserver.ThreadingUnixStreamServer):
    lock = threading.Lock()
    model = None
    last_use = 0

    def service_actions(self):
        if self.model is not None and time.monotonic() - self.last_use >= IDLE_SECONDS:
            if self.lock.acquire(False):
                try:
                    if time.monotonic() - self.last_use >= IDLE_SECONDS:
                        self.model = None
                        gc.collect()
                        torch.cuda.empty_cache()
                finally:
                    self.lock.release()


class Handler(BaseHTTPRequestHandler):
    timeout = 10

    def log_message(self, *args):
        pass  # No request lines, payloads or headers in logs.

    def do_GET(self):
        if self.path != "/health":
            return self.send_error(404)
        body = json.dumps({"model": "SoulX-FlashHead-Lite",
                           "loaded": self.server.model is not None,
                           "busy": self.server.lock.locked()}).encode()
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def prepare_model(self):
        if self.server.model is None:
            self.server.model = load_model()

    def do_POST(self):
        speak = self.path == "/speak"
        if not speak and self.path != "/render":
            return self.send_error(404)
        if self.headers.get_content_type() != ("text/plain" if speak else "application/octet-stream"):
            return self.send_error(415)
        try:
            size = int(self.headers.get("Content-Length", ""))
        except ValueError:
            return self.send_error(411)
        if size <= 0 or (size > 4800 if speak else size % 2 or size > 2 * RATE * 60):
            return self.send_error(400)
        if not self.server.lock.acquire(False):
            return self.send_error(429)
        started = False
        chunks = None
        try:
            raw = self.rfile.read(size)
            if len(raw) != size:
                return self.send_error(400)
            if self.server.model is None and torch.cuda.mem_get_info()[0] < MIN_FREE:
                return self.send_error(503)
            if speak:
                try:
                    parts = list(sentences(raw.decode()))
                except UnicodeError:
                    return self.send_error(400)
                if not parts or len(parts) > 40:
                    return self.send_error(400)
                chunks = speech(list(batches(parts)), self.prepare_model)
                from itertools import chain
                stream = chain([next(chunks)], chunks)
            else:
                self.prepare_model()
                stream = [raw]
            self.send_response(200)
            self.send_header("Content-Type", "video/mp4")
            self.send_header("Cache-Control", "no-store")
            self.end_headers()
            started = True
            stream_mp4(self.wfile, self.server.model, stream)
        except (ConnectionError, TimeoutError):
            pass
        except (subprocess.SubprocessError, ValueError):
            if not started:
                self.send_error(503)
        except Exception as error:
            print("Render failed", type(error).__name__, file=sys.stderr)
            self.server.model = None
            if not started:
                self.send_error(503)
        finally:
            try:
                if chunks is not None:
                    chunks.close()
                if self.server.model is not None:
                    self.server.model.reset_person_name()
            finally:
                self.server.last_use = time.monotonic()
                self.server.lock.release()


if __name__ == "__main__":
    os.umask(0o077)
    for key in ("AVATAR_PORTRAIT", "AVATAR_REFERENCE_AUDIO"):
        path = Path(os.environ[key])
        if not path.is_absolute() or not path.is_file():
            raise RuntimeError(f"Configure an absolute file path for {key}")
    if not os.getenv("AVATAR_TTS_URL"):
        raise RuntimeError("Configure AVATAR_TTS_URL")
    device = os.environ.get("CUDA_VISIBLE_DEVICES", "")
    if not device or "," in device or torch.cuda.device_count() != 1:
        raise RuntimeError("Select exactly one CUDA device")
    if not device.isdecimal() and device != "GPU-" + str(torch.cuda.get_device_properties(0).uuid):
        raise RuntimeError("Expected only the configured GPU")
    if SOCKET.is_socket():
        SOCKET.unlink()
    with Server(str(SOCKET), Handler) as server:
        server.serve_forever()
