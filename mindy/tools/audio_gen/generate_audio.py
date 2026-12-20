#!/usr/bin/env python3
"""
Synthesizes crisp, royalty-free, low-latency 44.1 kHz 16-bit mono WAV assets
for Mindy (:core:sensory/src/main/res/raw/).

Uses only Python stdlib (wave, math, struct, os).
"""
import math
import os
import struct
import wave

SAMPLE_RATE = 44100


def write_wav(path: str, samples: list[float]) -> None:
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with wave.open(path, "w") as wf:
        wf.setnchannels(1)
        wf.setsampwidth(2)
        wf.setframerate(SAMPLE_RATE)
        frames = bytearray()
        for s in samples:
            clamped = max(-1.0, min(1.0, s))
            frames.extend(struct.pack("<h", int(clamped * 32767)))
        wf.writeframes(bytes(frames))


def envelope(t: float, duration: float, attack: float = 0.005, decay_power: float = 2.6) -> float:
    if t < 0 or t > duration:
        return 0.0
    if t < attack:
        return t / attack
    rem = (duration - t) / max(1e-6, duration - attack)
    return rem ** decay_power


def gen_marimba_tone(freq: float, duration: float = 0.24, volume: float = 0.55) -> list[float]:
    n = int(SAMPLE_RATE * duration)
    out = []
    for i in range(n):
        t = i / SAMPLE_RATE
        env = envelope(t, duration, attack=0.004, decay_power=3.0)
        sig = (
            math.sin(2.0 * math.pi * freq * t)
            + 0.22 * math.sin(2.0 * math.pi * freq * 2.0 * t) * math.exp(-t * 14.0)
            + 0.08 * math.sin(2.0 * math.pi * freq * 3.0 * t) * math.exp(-t * 24.0)
        )
        out.append(volume * env * sig / 1.3)
    return out


def gen_sfx_hit() -> list[float]:
    # Crisp high marimba micro-tick
    return gen_marimba_tone(659.25, duration=0.11, volume=0.48)


def gen_sfx_error() -> list[float]:
    # Low muted dual-detune thud
    duration = 0.20
    n = int(SAMPLE_RATE * duration)
    out = []
    for i in range(n):
        t = i / SAMPLE_RATE
        env = envelope(t, duration, attack=0.006, decay_power=2.0)
        freq = 165.0 - 38.0 * (t / duration)
        sig = 0.7 * math.sin(2.0 * math.pi * freq * t) + 0.3 * math.sin(2.0 * math.pi * 112.0 * t)
        out.append(0.55 * env * sig)
    return out


def gen_sfx_brake() -> list[float]:
    # Distinct Signal Coral stop-signal chirp
    duration = 0.14
    n = int(SAMPLE_RATE * duration)
    out = []
    for i in range(n):
        t = i / SAMPLE_RATE
        env = envelope(t, duration, attack=0.003, decay_power=2.2)
        sig = 0.65 * math.sin(2.0 * math.pi * 932.33 * t) + 0.35 * math.sin(2.0 * math.pi * 1244.51 * t)
        out.append(0.50 * env * sig)
    return out


def gen_sfx_shift() -> list[float]:
    # Ascending dual-tone rule-shift cue
    duration = 0.24
    n = int(SAMPLE_RATE * duration)
    out = []
    for i in range(n):
        t = i / SAMPLE_RATE
        env = envelope(t, duration, attack=0.004, decay_power=2.1)
        if t < 0.095:
            sig = math.sin(2.0 * math.pi * 440.0 * t)
        else:
            sig = math.sin(2.0 * math.pi * 587.33 * t) + 0.2 * math.sin(2.0 * math.pi * 880.0 * t)
        out.append(0.45 * env * sig)
    return out


def main() -> None:
    script_dir = os.path.dirname(os.path.abspath(__file__))
    out_dir = os.path.normpath(
        os.path.join(script_dir, "..", "..", "core", "sensory", "src", "main", "res", "raw")
    )

    write_wav(os.path.join(out_dir, "sfx_hit.wav"), gen_sfx_hit())
    write_wav(os.path.join(out_dir, "sfx_error.wav"), gen_sfx_error())
    write_wav(os.path.join(out_dir, "sfx_brake.wav"), gen_sfx_brake())
    write_wav(os.path.join(out_dir, "sfx_shift.wav"), gen_sfx_shift())

    # 10 clean pentatonic/harmonic tones (C4 major pentatonic across 2 octaves)
    pentatonic_freqs = [
        261.63,  # C4
        293.66,  # D4
        329.63,  # E4
        392.00,  # G4
        440.00,  # A4
        523.25,  # C5
        587.33,  # D5
        659.25,  # E5
        783.99,  # G5
        880.00,  # A5
    ]
    for idx, freq in enumerate(pentatonic_freqs):
        write_wav(os.path.join(out_dir, f"tone_{idx}.wav"), gen_marimba_tone(freq, duration=0.28, volume=0.52))

    print(f"Generated 14 audio files in {out_dir}")


if __name__ == "__main__":
    main()
