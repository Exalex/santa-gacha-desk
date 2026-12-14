#!/usr/bin/env python3
"""
V7 Grand Christmas Finale & Resonance Spatial WAV Audio Synthesizer
Project: Santa Gacha Desk (《圣诞盲盒扭蛋机 MR》)
License: CC0 1.0 Universal (100% original procedural DSP synthesis of public-domain melodies)

Generates:
1. audio/bgm_finale_anthem.wav   (48kHz 16-bit Stereo, 24.00s seamless loop, peak -2.5 dBFS):
   Grand multi-voice Orchestral Christmas Anthem Medley:
   - Jingle Bells chorus + We Wish You a Merry Christmas + Deck the Halls finale
   - Warm stereo detuned orchestral strings + deep bass + bright tubular bells + celesta arpeggios + festive sleigh bells!
2. audio/sfx_finale_fanfare.wav  (48kHz 16-bit Mono, 2.80s):
   Magical sleigh-bell whoosh + soaring 2-octave harp glissando + festive brass/chime chord!
3. audio/sfx_resonance_chime.wav (48kHz 16-bit Mono, 1.20s):
   Sparkling harmonic celesta + golden bell chord for Room Resonance Combos!
"""

from __future__ import annotations

import math
import os
import shutil
import wave

import numpy as np

SR = 48000


def note_hz(midi: int) -> float:
    return 440.0 * (2.0 ** ((midi - 69) / 12.0))


def write_wav(path: str, samples: np.ndarray, channels: int, target_peak: float = 0.749) -> float:
    """Write 48kHz 16-bit PCM WAV normalized cleanly to target_peak (0.749 ≈ -2.5 dBFS)."""
    os.makedirs(os.path.dirname(path), exist_ok=True)
    peak = float(np.max(np.abs(samples))) + 1e-9
    scaled = samples * (target_peak / peak)
    pcm = np.clip(scaled * 32767.0, -32768, 32767).astype(np.int16)
    with wave.open(path, "wb") as wf:
        wf.setnchannels(channels)
        wf.setsampwidth(2)
        wf.setframerate(SR)
        wf.writeframes(pcm.tobytes())
    return float(len(samples) / SR)


def synth_tubular_bell(freq: float, dur: float, amp: float = 0.5) -> np.ndarray:
    """Bright orchestral tubular bell / glockenspiel note with sparkling metallic overtones."""
    n = int(SR * dur)
    t = np.arange(n, dtype=np.float64) / SR
    sig = np.zeros(n, dtype=np.float64)
    for ratio, w, dec in ((1.0, 1.0, 2.2), (2.0, 0.48, 3.4), (2.76, 0.24, 5.2), (4.0, 0.16, 7.0), (5.4, 0.08, 10.0)):
        sig += w * np.sin(2.0 * math.pi * freq * ratio * t) * np.exp(-dec * t)
    env = np.minimum(t / 0.004, 1.0) * np.clip((dur - t) / 0.035, 0.0, 1.0)
    return (sig * env * amp).astype(np.float32)


def synth_celesta(freq: float, dur: float, amp: float = 0.32) -> np.ndarray:
    """Crystalline celesta / fairy harp pluck."""
    n = int(SR * dur)
    t = np.arange(n, dtype=np.float64) / SR
    sig = (
        1.0 * np.sin(2.0 * math.pi * freq * t) * np.exp(-3.0 * t)
        + 0.38 * np.sin(2.0 * math.pi * freq * 2.0 * t) * np.exp(-5.0 * t)
        + 0.16 * np.sin(2.0 * math.pi * freq * 3.0 * t) * np.exp(-7.5 * t)
    )
    env = np.minimum(t / 0.0025, 1.0) * np.clip((dur - t) / 0.025, 0.0, 1.0)
    return (sig * env * amp).astype(np.float32)


def synth_warm_brass(freq: float, dur: float, amp: float = 0.4) -> np.ndarray:
    """Warm celebratory French-horn / festive brass swell."""
    n = int(SR * dur)
    t = np.arange(n, dtype=np.float64) / SR
    sig = np.zeros(n, dtype=np.float64)
    for h, w in ((1, 1.0), (2, 0.62), (3, 0.34), (4, 0.18), (5, 0.09)):
        sig += w * np.sin(2.0 * math.pi * freq * h * t)
    attack = np.minimum(t / 0.06, 1.0)
    release = np.clip((dur - t) / 0.18, 0.0, 1.0)
    return (sig * attack * release * np.exp(-0.45 * t) * amp).astype(np.float32)


def synth_sleigh_jingle(dur: float, seed: int, amp: float = 0.16) -> np.ndarray:
    """Crisp metallic sleigh-bell jingle cluster."""
    rng = np.random.default_rng(seed)
    n = int(SR * dur)
    t = np.arange(n, dtype=np.float64) / SR
    sig = np.zeros(n, dtype=np.float64)
    for f in (3420.0, 4180.0, 5260.0, 6480.0, 7840.0, 9120.0):
        ff = f * float(rng.uniform(0.97, 1.03))
        ph = float(rng.uniform(0.0, 2.0 * math.pi))
        sig += np.sin(2.0 * math.pi * ff * t + ph) * np.exp(-float(rng.uniform(14.0, 22.0)) * t)
    env = np.minimum(t / 0.003, 1.0) * np.clip((dur - t) / 0.015, 0.0, 1.0)
    return (sig * env * (amp / 4.2)).astype(np.float32)


def build_bgm_finale_anthem() -> np.ndarray:
    """
    24.00s seamless stereo Grand Christmas Anthem Medley at 120 BPM (48 beats = 12 bars of 4/4):
    - Bars 1-4 (beats 0..16):  Jingle Bells Chorus (C major, heroic tubular bells + celesta + strings)
    - Bars 5-8 (beats 16..32): We Wish You a Merry Christmas (C major jubilant modulation)
    - Bars 9-12 (beats 32..48): Deck the Halls Triumphant Finale + ringing cadence seamlessly looping to beat 0!
    """
    bpm = 120.0
    beat = 60.0 / bpm  # 0.50s per beat
    dur = 48.0 * beat  # 24.00s exact!
    n = int(SR * dur)
    t = np.arange(n, dtype=np.float64) / SR
    left = np.zeros(n, dtype=np.float64)
    right = np.zeros(n, dtype=np.float64)

    def mix_stereo(onset_sec: float, seg: np.ndarray, pan: float = 0.5) -> None:
        idx0 = int(round(onset_sec * SR))
        idxs = (idx0 + np.arange(len(seg))) % n
        left[idxs] += seg * math.cos(pan * math.pi * 0.5)
        right[idxs] += seg * math.sin(pan * math.pi * 0.5)

    # 1. Warm Stereo Orchestral String & Bass Chord Progression (12 bars, loop-clean!)
    # Format: (start_beat, len_beats, [midi notes])
    chords = [
        # Jingle Bells (4 bars)
        (0, 4,  [48, 55, 60, 64, 67]),  # C
        (4, 4,  [48, 55, 60, 64, 67]),  # C
        (8, 2,  [53, 60, 65, 69]),      # F
        (10, 2, [48, 55, 60, 64]),      # C
        (12, 2, [50, 57, 62, 66]),      # D7
        (14, 2, [55, 62, 67, 71]),      # G7
        # We Wish You a Merry Christmas (4 bars)
        (16, 4, [48, 55, 60, 64, 67]),  # C
        (20, 4, [53, 60, 65, 69]),      # F
        (24, 2, [50, 57, 62, 66]),      # D7
        (26, 2, [55, 62, 67, 71]),      # G
        (28, 2, [53, 60, 65, 69]),      # F -> G -> C
        (30, 2, [55, 62, 67, 71]),      # G7
        # Deck the Halls Triumphant Finale (4 bars)
        (32, 4, [48, 55, 60, 64, 67]),  # C
        (36, 4, [53, 60, 65, 69]),      # F
        (40, 2, [48, 55, 60, 64]),      # C
        (42, 2, [55, 62, 67, 71]),      # G7
        (44, 2, [48, 55, 60, 64, 67]),  # C
        (46, 2, [55, 62, 67, 71]),      # G7 turnaround -> seamless back to bar 1 C!
    ]
    for sb, lb, notes in chords:
        c_dur = lb * beat
        cn = int(SR * c_dur)
        ct = np.arange(cn, dtype=np.float64) / SR
        env = np.minimum(ct / 0.14, 1.0) * np.clip((c_dur - ct) / 0.18, 0.0, 1.0)
        pad_l = np.zeros(cn, dtype=np.float64)
        pad_r = np.zeros(cn, dtype=np.float64)
        for idx_n, m in enumerate(notes):
            f = note_hz(m)
            # Warm stereo chorus string pair (+0.3% / -0.3% detune)
            w = 0.11 if idx_n == 0 else 0.065
            sl = np.sin(2.0 * math.pi * f * 0.9985 * ct) + 0.35 * np.sin(4.0 * math.pi * f * 0.9985 * ct) + 0.12 * np.sin(6.0 * math.pi * f * 0.9985 * ct)
            sr_v = np.sin(2.0 * math.pi * f * 1.0015 * ct) + 0.35 * np.sin(4.0 * math.pi * f * 1.0015 * ct) + 0.12 * np.sin(6.0 * math.pi * f * 1.0015 * ct)
            pad_l += sl * w
            pad_r += sr_v * w
        idx0 = int(round(sb * beat * SR))
        idxs = (idx0 + np.arange(cn)) % n
        left[idxs] += pad_l * env
        right[idxs] += pad_r * env

        # Sparkling celesta chord arpeggios every half-beat!
        arp_steps = int(lb * 2)
        for step in range(arp_steps):
            m = notes[(step % len(notes))] + 12
            mix_stereo((sb + step * 0.5) * beat, synth_celesta(note_hz(m), 0.75, 0.16), pan=0.28 + 0.44 * ((step % 4) / 3.0))

    # 2. Heroic Lead Melody (Tubular Bells + Sparkling High Glockenspiel Octave!)
    # Format: (beat_pos, midi_note, dur_beats)
    melody = [
        # --- Section 1: Jingle Bells Chorus (C major, beats 0..16) ---
        (0.0, 76, 0.9), (1.0, 76, 0.9), (2.0, 76, 1.8),
        (4.0, 76, 0.9), (5.0, 76, 0.9), (6.0, 76, 1.8),
        (8.0, 76, 0.9), (9.0, 79, 0.9), (10.0, 72, 1.4), (11.5, 74, 0.5),
        (12.0, 76, 2.0), (14.0, 74, 1.0), (15.0, 79, 1.0),
        # --- Section 2: We Wish You a Merry Christmas (C major, beats 16..32) ---
        (16.0, 72, 0.9), (17.0, 77, 0.9), (18.0, 77, 0.5), (18.5, 79, 0.5), (19.0, 77, 0.5), (19.5, 76, 0.5),
        (20.0, 74, 0.9), (21.0, 74, 0.9), (22.0, 74, 0.9), (23.0, 79, 0.9),
        (24.0, 79, 0.5), (24.5, 81, 0.5), (25.0, 79, 0.5), (25.5, 77, 0.5), (26.0, 76, 0.9), (27.0, 72, 0.9),
        (28.0, 72, 0.5), (28.5, 74, 0.5), (29.0, 79, 0.9), (30.0, 76, 0.9), (31.0, 77, 1.0),
        # --- Section 3: Deck the Halls Grand Finale (C major, beats 32..48) ---
        (32.0, 79, 1.4), (33.5, 77, 0.5), (34.0, 76, 0.9), (35.0, 74, 0.9),
        (36.0, 72, 0.9), (37.0, 74, 0.9), (38.0, 76, 0.9), (39.0, 72, 0.9),
        (40.0, 74, 0.5), (40.5, 76, 0.5), (41.0, 77, 0.5), (41.5, 74, 0.5), (42.0, 76, 1.4), (43.5, 74, 0.5),
        (44.0, 72, 1.8), (46.0, 79, 0.9), (47.0, 84, 1.0),
    ]
    for bpos, midi, d_b in melody:
        f = note_hz(midi)
        bell = synth_tubular_bell(f, max(0.75, d_b * beat * 1.45), 0.34)
        glock = synth_celesta(f * 2.0, max(0.55, d_b * beat * 1.15), 0.12)
        mix_stereo(bpos * beat, bell, pan=0.48)
        mix_stereo(bpos * beat, glock, pan=0.56)

    # 3. Festive Rhythmic Sleigh-Bell Jingles on every beat + energetic eighth-note shimmer!
    for b_i in range(48):
        mix_stereo(b_i * beat, synth_sleigh_jingle(0.22, 1000 + b_i, amp=0.14 if b_i % 2 == 0 else 0.10), pan=0.35 if b_i % 2 == 0 else 0.65)
        mix_stereo((b_i + 0.5) * beat, synth_sleigh_jingle(0.16, 2000 + b_i, amp=0.075), pan=0.62 if b_i % 2 == 0 else 0.38)

    return np.stack([left, right], axis=-1).astype(np.float32)


def build_sfx_finale_fanfare() -> np.ndarray:
    """2.80s Mono: Magical sleigh-bell whoosh + soaring 2-octave harp glissando + festive brass/chime chord!"""
    dur = 2.80
    n = int(SR * dur)
    t = np.arange(n, dtype=np.float64) / SR
    out = np.zeros(n, dtype=np.float64)

    # 1. Sweeping sleigh-bell whoosh across 0.0 .. 1.0s
    for k in range(10):
        onset = k * 0.085
        amp = 0.14 + 0.14 * math.sin((k / 9.0) * math.pi)
        seg = synth_sleigh_jingle(0.28, 3000 + k, amp=amp)
        i0 = int(onset * SR)
        ln = min(len(seg), n - i0)
        out[i0 : i0 + ln] += seg[:ln]

    # 2. Soaring 2-octave C-major / pentatonic concert harp glissando (0.10s .. 1.15s)
    harp_midis = [60, 62, 64, 67, 69, 72, 74, 76, 79, 81, 84, 86, 88, 91, 96]
    for k, m in enumerate(harp_midis):
        onset = 0.08 + k * 0.068
        seg = synth_celesta(note_hz(m), max(0.55, dur - onset), amp=0.22)
        i0 = int(onset * SR)
        ln = min(len(seg), n - i0)
        out[i0 : i0 + ln] += seg[:ln]

    # 3. Triumphant festive brass + tubular bell fanfare chord at 1.05s (C5-E5-G5-C6!)
    chord_start = 1.02
    for m, w in ((60, 0.32), (64, 0.28), (67, 0.30), (72, 0.34)):
        b_seg = synth_warm_brass(note_hz(m), dur - chord_start, amp=w)
        i0 = int(chord_start * SR)
        ln = min(len(b_seg), n - i0)
        out[i0 : i0 + ln] += b_seg[:ln]
    for k, m in enumerate((72, 76, 79, 84)):
        t_seg = synth_tubular_bell(note_hz(m), dur - (chord_start + k * 0.045), amp=0.30)
        i0 = int((chord_start + k * 0.045) * SR)
        ln = min(len(t_seg), n - i0)
        out[i0 : i0 + ln] += t_seg[:ln]

    out *= np.clip((dur - t) / 0.12, 0.0, 1.0)
    return out.astype(np.float32)


def build_sfx_resonance_chime() -> np.ndarray:
    """1.20s Mono: Sparkling harmonic celesta + golden bell resonance chord."""
    dur = 1.20
    n = int(SR * dur)
    out = np.zeros(n, dtype=np.float64)
    # Luminous major-9th harmonic chime cascade (F#5 - A#5 - C#6 - G#6 -> golden resolve!)
    for onset, m, amp in ((0.00, 74, 0.36), (0.06, 78, 0.38), (0.12, 81, 0.40), (0.18, 86, 0.42), (0.26, 88, 0.32)):
        seg = synth_tubular_bell(note_hz(m), dur - onset, amp) + synth_celesta(note_hz(m + 12), dur - onset, amp * 0.45)
        i0 = int(onset * SR)
        ln = min(len(seg), n - i0)
        out[i0 : i0 + ln] += seg[:ln]
    return out.astype(np.float32)


def main() -> None:
    here = os.path.dirname(os.path.abspath(__file__))
    root = os.path.dirname(here)
    src_dir = os.path.join(here, "audio")
    app_dir = os.path.join(root, "app", "app", "src", "main", "assets", "audio")
    os.makedirs(src_dir, exist_ok=True)
    os.makedirs(app_dir, exist_ok=True)

    tracks = [
        ("bgm_finale_anthem.wav",   build_bgm_finale_anthem(),   2, 0.749),  # -2.5 dBFS
        ("sfx_finale_fanfare.wav",  build_sfx_finale_fanfare(),  1, 0.850),
        ("sfx_resonance_chime.wav", build_sfx_resonance_chime(), 1, 0.850),
    ]
    print("=== Santa Gacha Desk V7: Synthesizing Grand Christmas Anthem & Resonance Audio ===")
    for name, data, ch, peak in tracks:
        sp = os.path.join(src_dir, name)
        ap = os.path.join(app_dir, name)
        dur = write_wav(sp, data, ch, target_peak=peak)
        shutil.copy2(sp, ap)
        print(f"  [OK] {name:<26s} | {ch}ch 48kHz 16-bit | {dur:5.2f}s | {os.path.getsize(sp) / 1024:7.1f} KB")


if __name__ == "__main__":
    main()
