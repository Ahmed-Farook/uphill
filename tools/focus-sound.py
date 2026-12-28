"""Makes the sound at the end of a focus session: three soft bells going up, about three seconds.
Run it from the project folder: python3 tools/focus-sound.py. Needs numpy and ffmpeg."""
import subprocess
import wave

import numpy as np

RATE = 44100
LENGTH = 3.0
# When each bell starts, its pitch (G5, C6, E6) and how loud it is.
BELLS = [(0.0, 783.99, 0.85), (0.38, 1046.5, 0.9), (0.76, 1318.51, 1.0)]
# The overtones of a small bell: how high, how loud, and how fast each dies away.
TONES = [(1.0, 1.0, 1.9), (2.0, 0.32, 3.2), (3.01, 0.14, 5.5), (4.2, 0.06, 9.0)]

t = np.arange(int(RATE * LENGTH)) / RATE
sound = np.zeros_like(t)
for start, pitch, volume in BELLS:
    age = np.clip(t - start, 0, None)
    bell = sum(loud * np.exp(-fade * age) * np.sin(2 * np.pi * pitch * high * age) for high, loud, fade in TONES)
    sound += volume * bell * np.clip(age / 0.006, 0, 1)  # a short rise, so that it doesn't click
sound *= np.clip((LENGTH - t) / 0.6, 0, 1)  # and it ends in silence
sound *= 0.8 / np.abs(sound).max()

wav = "desktop/resources/focus-done.wav"
with wave.open(wav, "wb") as f:
    f.setnchannels(1); f.setsampwidth(2); f.setframerate(RATE)
    f.writeframes((sound * 32767).astype("<i2").tobytes())
quiet = ["ffmpeg", "-y", "-loglevel", "error", "-i", wav]
subprocess.run([*quiet, "-c:a", "libmp3lame", "-b:a", "96k", "app/src/main/res/raw/focus_done.mp3"], check=True)
subprocess.run([*quiet, "-c:a", "libmp3lame", "-b:a", "96k", "website/assets/focus-done.mp3"], check=True)
