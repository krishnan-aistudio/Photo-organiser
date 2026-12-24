"""Speaks every line of guides.py into WORK_DIR/audio (one WAV per line, reused while the line is unchanged)
and writes audio/index.json for edit.py. Usage: voice.py WORK_DIR MODEL_DIR
MODEL_DIR holds the free Kokoro 82M voice model from onnx-community/Kokoro-82M-v1.0-ONNX on Hugging Face:
model.onnx and voices/af_heart.bin. Needs: pip install kokoro-onnx soundfile numpy."""
import hashlib, json, pathlib, sys, tempfile
import numpy as np, soundfile as sf
from kokoro_onnx import Kokoro
from guides import GUIDES

VOICE = "af_heart"
work, model = map(pathlib.Path, sys.argv[1:3])
out = work / "audio"; out.mkdir(parents=True, exist_ok=True)
voices = pathlib.Path(tempfile.mkdtemp()) / "voices.npz"
np.savez(voices, **{VOICE: np.fromfile(model / f"voices/{VOICE}.bin", np.float32).reshape(-1, 1, 256)})
tts = Kokoro(str(model / "model.onnx"), str(voices))
index = {}
for g in GUIDES:
    for line in [g["hook"], *[s["say"] for s in g["steps"]], g["end"]]:
        index[line] = hashlib.md5((VOICE + line).encode()).hexdigest()[:12]
        wav = out / f"{index[line]}.wav"
        if wav.exists(): continue
        audio, rate = tts.create(line.replace("FrameSort", "Frame Sort"), voice=VOICE, speed=1.0, lang="en-us")
        sf.write(wav, audio, rate)
(out / "index.json").write_text(json.dumps(index))
