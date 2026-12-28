"""Makes the sounds at the end of a focus session. Each is about three seconds long and can follow on itself, for the longer choices.
Run it from the project folder: python3 tools/focus-sound.py. Needs numpy and ffmpeg."""
import os
import subprocess
import tempfile
import wave

import numpy as np

RATE = 48000
EVERY = 10 / 3  # seconds from one round to the next: 1, 3 or 9 rounds make the 3, 10 and 30 seconds in Settings
ROUNDS = {3: 1, 10: 3, 30: 9}
t = np.arange(round(RATE * EVERY)) / RATE


def struck(notes, tones, attack=0.006):
    """Notes as (start, pitch, volume), each made of tones as (how high, how loud, how fast it dies away)."""
    sound = np.zeros_like(t)
    for start, pitch, volume in notes:
        age = np.clip(t - start, 0, None)
        note = sum(loud * np.exp(-fade * age) * np.sin(2 * np.pi * pitch * high * age) for high, loud, fade in tones)
        sound += volume * note * np.clip(age / attack, 0, 1)  # a short rise, so that it doesn't click
    return sound


def beeps():
    sound = np.zeros_like(t)
    for start in [r + i * 0.2 for r in (0, 1.1, 2.2) for i in range(3)]:
        age = t - start
        shape = np.clip(age / 0.008, 0, 1) * np.clip((0.12 - age) / 0.02, 0, 1)
        sound += shape * (np.sin(2 * np.pi * 1046.5 * age) + 0.2 * np.sin(2 * np.pi * 3139.5 * age))
    return sound


SOUNDS = {
    "bells": struck([(0.0, 783.99, 0.85), (0.38, 1046.5, 0.9), (0.76, 1318.51, 1.0)],
                    [(1.0, 1.0, 1.9), (2.0, 0.32, 3.2), (3.01, 0.14, 5.5), (4.2, 0.06, 9.0)]),
    "marimba": struck([(0.0, 523.25, 0.9), (0.18, 659.26, 0.9), (0.36, 783.99, 0.95), (0.54, 1046.5, 1.0),
                       (1.3, 783.99, 0.8), (1.48, 1046.5, 0.95)],
                      [(1.0, 1.0, 5.0), (3.93, 0.25, 14.0), (9.2, 0.06, 30.0)], 0.003),
    "bowl": struck([(0.0, 261.63, 1.0)],
                   [(1.0, 1.0, 0.8), (1.004, 0.6, 0.8), (2.71, 0.5, 1.2), (2.716, 0.3, 1.2), (5.2, 0.16, 2.4), (8.3, 0.05, 5.0)], 0.02),
    "beeps": beeps(),
}

os.makedirs("app/src/main/res/raw", exist_ok=True)
with tempfile.TemporaryDirectory() as folder:
    for name, sound in SOUNDS.items():
        sound = sound * np.clip((3.0 - t) / 0.6, 0, 1)  # it ends in silence
        sound *= (0.45 if name == "beeps" else 0.8) / np.abs(sound).max()

        def write(path, rounds):
            with wave.open(path, "wb") as f:
                f.setnchannels(1); f.setsampwidth(2); f.setframerate(RATE)
                f.writeframes(np.tile((sound * 32767).astype("<i2"), rounds).tobytes())
            return path

        def encode(source, target, *how):
            subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", source, "-map_metadata", "-1", "-fflags", "+bitexact", *how, target], check=True)

        once = write(f"desktop/resources/{name}.wav", 1)
        encode(once, f"website/assets/{name}.mp3", "-c:a", "libmp3lame", "-b:a", "64k")
        # Android plays a notification's sound once, so there every length is a file.
        for seconds, rounds in ROUNDS.items():
            encode(write(f"{folder}/long.wav", rounds), f"app/src/main/res/raw/{name}_{seconds}.ogg", "-c:a", "libopus", "-b:a", "32k")
