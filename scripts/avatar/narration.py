"""Split the authorized answer and synthesize one batch ahead."""
import re
import subprocess
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

ROOT = Path(__file__).resolve().parent


def sentences(text):
    # Keep decimal points and version numbers inside the same sentence.
    parts = re.split(r'(?<=[。！？!?；;])(?=[^。！？!?；;”」』])|(?<=[。！？!?][”」』])|(?<=[^\d]\.)\s+|[\r\n]+', text)
    for part in parts:
        part = part.strip()
        while len(part) > 72:
            split = max(part.rfind(c, 20, 72) for c in '，,、：: ') + 1 or 72
            yield part[:split]
            part = part[split:].strip()
        if re.search(r'\w', part):
            yield part


def batches(parts):
    """Keep short openings and their continuation in the same IndexTTS call."""
    pending = ""
    first = True
    for part in parts:
        # A slightly longer first batch gives the next synthesis a head start.
        minimum, target, limit = (30, 36, 48) if first else (22, 30, 42)
        # Preserve line breaks between list items as spoken punctuation.
        joiner = "。" if pending and pending[-1].isalnum() else ""
        combined = pending + joiner + part
        if len(combined) > limit:
            # Retain sentence boundaries when possible. Never split inside a number.
            cuts = [m.end() for m in re.finditer(r"[，、：]|[,:](?!\d)", combined)
                    if max(minimum, len(pending)) <= m.end() <= limit]
            if cuts:
                cut = min(cuts, key=lambda n: abs(n - target))
                yield combined[:cut]
                first = False
                combined = combined[cut:].lstrip()
            elif pending and (len(pending) >= 22 or len(combined) > 72):
                yield pending
                first = False
                combined = part
        if len(combined) >= (30 if first else 22):
            yield combined
            first = False
            pending = ""
        else:
            pending = combined
    if pending:
        yield pending


def synthesize(text):
    wav = subprocess.run([str(ROOT / "indextts.sh")], input=text.encode(), stdout=subprocess.PIPE,
                         stderr=subprocess.DEVNULL, timeout=45, check=True).stdout
    pcm = subprocess.run(["ffmpeg", "-v", "error", "-i", "pipe:0", "-ar", "16000", "-ac", "1",
                          "-f", "s16le", "pipe:1"], input=wav, stdout=subprocess.PIPE,
                         stderr=subprocess.DEVNULL, timeout=10, check=True).stdout
    if not 0 < len(pcm) <= 60 * 32000:
        raise ValueError("Invalid speech duration")
    return pcm


def speech(parts, prepare_model):
    pool = ThreadPoolExecutor(max_workers=1)
    try:
        # Queue the second call before model warm-up, even if rendering has not started.
        pending = pool.submit(synthesize, parts[0])
        for i in range(len(parts)):
            following = pool.submit(synthesize, parts[i + 1]) if i + 1 < len(parts) else None
            if i == 0:
                prepare_model()
            yield pending.result()
            pending = following
    finally:
        pool.shutdown(wait=False, cancel_futures=True)


def blocks(chunks, size):
    """Only the final block may be short. Keep motion history on the audio clock."""
    tail = b""
    for chunk in chunks:
        data = tail + chunk
        end = len(data) - len(data) % size
        for i in range(0, end, size):
            yield data[i:i + size]
        tail = data[end:]
    if tail:
        yield tail
