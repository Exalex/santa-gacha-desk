#!/usr/bin/env python3
"""
Procedural 48kHz 16-bit PCM Spatial Audio Synthesizer
Project: Santa Gacha Desk (《圣诞盲盒扭蛋机 MR》)
License: CC0 1.0 Universal (100% original procedural DSP audio)

Outputs:
- Stereo looping BGM (ChannelAudioComponent):
    bgm_gacha_cozy.wav
- Mono 3D point-source SFX (ObjectAudioComponent):
    sfx_knob_crank.wav, sfx_capsule_drop.wav, sfx_open_r.wav,
    sfx_open_sr.wav, sfx_open_ssr.wav, sfx_place_figure.wav,
    sfx_celebration.wav, sfx_ui_click.wav
"""

from __future__ import annotations

import math
import os
import shutil
import wave
import numpy as np

SR = 48000


def note_freq(midi: float) -> float:
    return 440.0 * (2.0 ** ((midi - 69.0) / 12.0))


def write_wav_mono(path: str, samples: np.ndarray, peak: float = 0.85) -> float:
    x = np.asarray(samples, dtype=np.float64)
    mx = np.max(np.abs(x)) if x.size else 1.0
    if mx > 1e-9:
        x = x * (peak / mx)
    x = np.clip(x, -1.0, 1.0)
    pcm = (x * 32767.0).astype(np.int16)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with wave.open(path, "wb") as wf:
        wf.setnchannels(1)
        wf.setsampwidth(2)
        wf.setframerate(SR)
        wf.writeframes(pcm.tobytes())
    return float(len(pcm) / SR)


def write_wav_stereo(path: str, left: np.ndarray, right: np.ndarray, peak: float = 0.78) -> float:
    l = np.asarray(left, dtype=np.float64)
    r = np.asarray(right, dtype=np.float64)
    mx = max(float(np.max(np.abs(l))), float(np.max(np.abs(r))), 1e-9)
    l = np.clip(l * (peak / mx), -1.0, 1.0)
    r = np.clip(r * (peak / mx), -1.0, 1.0)
    interleaved = np.empty(l.size * 2, dtype=np.int16)
    interleaved[0::2] = (l * 32767.0).astype(np.int16)
    interleaved[1::2] = (r * 32767.0).astype(np.int16)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with wave.open(path, "wb") as wf:
        wf.setnchannels(2)
        wf.setsampwidth(2)
        wf.setframerate(SR)
        wf.writeframes(interleaved.tobytes())
    return float(l.size / SR)


def music_box_note(freq: float, dur: float, amp: float = 1.0) -> np.ndarray:
    n = int(SR * dur)
    t = np.arange(n, dtype=np.float64) / SR
    atk = np.minimum(t / 0.004, 1.0)
    env1 = np.exp(-t * 3.8)
    env2 = np.exp(-t * 9.5)
    env3 = np.exp(-t * 18.0)
    sig = (
        1.00 * np.sin(2 * math.pi * freq * t) * env1
        + 0.34 * np.sin(2 * math.pi * freq * 2.0 * t) * env2
        + 0.14 * np.sin(2 * math.pi * freq * 3.01 * t) * env3
        + 0.06 * np.sin(2 * math.pi * freq * 5.4 * t) * np.exp(-t * 32.0)
    )
    return sig * atk * amp


def add_into(buf: np.ndarray, sig: np.ndarray, start_sec: float, gain: float = 1.0) -> None:
    s0 = int(start_sec * SR)
    if s0 >= buf.size:
        return
    end = min(buf.size, s0 + sig.size)
    buf[s0:end] += sig[: end - s0] * gain


def synth_bgm_gacha_cozy() -> tuple[np.ndarray, np.ndarray]:
    """Original 16-second seamless cozy holiday music-box waltz in F major."""
    bpm = 120.0
    beat = 60.0 / bpm  # 0.5 s
    total_beats = 32
    dur = total_beats * beat  # 16.0 s
    n = int(SR * dur)
    left = np.zeros(n, dtype=np.float64)
    right = np.zeros(n, dtype=np.float64)

    # Original festive toy-shop melody (MIDI notes, beat offset, duration)
    melody = [
        (77, 0.0, 1.0), (81, 1.0, 0.5), (84, 1.5, 1.5), (86, 3.0, 1.0),
        (84, 4.0, 0.5), (81, 4.5, 0.5), (79, 5.0, 1.0), (77, 6.0, 1.5), (72, 7.5, 0.5),
        (74, 8.0, 1.0), (77, 9.0, 0.5), (81, 9.5, 1.5), (79, 11.0, 1.0),
        (76, 12.0, 1.0), (79, 13.0, 1.0), (84, 14.0, 2.0),
        (86, 16.0, 1.0), (84, 17.0, 0.5), (81, 17.5, 1.5), (77, 19.0, 1.0),
        (79, 20.0, 0.5), (81, 20.5, 0.5), (82, 21.0, 1.0), (81, 22.0, 1.5), (79, 23.5, 0.5),
        (77, 24.0, 1.0), (74, 25.0, 0.5), (72, 25.5, 1.5), (76, 27.0, 1.0),
        (79, 28.0, 1.0), (81, 29.0, 1.0), (77, 30.0, 2.0),
    ]

    # Warm bass/celesta accompaniment chords
    chords = [
        (0, [53, 60, 65, 69]),
        (4, [55, 60, 64, 67]),
        (8, [58, 62, 65, 69]),
        (12, [60, 64, 67, 72]),
        (16, [58, 62, 65, 70]),
        (20, [53, 60, 65, 69]),
        (24, [55, 58, 62, 67]),
        (28, [60, 64, 67, 70]),
    ]

    for midi, b_off, b_len in melody:
        sig = music_box_note(note_freq(midi), min(2.2, b_len * beat + 0.9), amp=0.55)
        pan = 0.5 + 0.22 * math.sin(b_off * 0.4)
        add_into(left, sig, b_off * beat, gain=1.0 - pan * 0.4)
        add_into(right, sig, b_off * beat, gain=0.6 + pan * 0.4)

    for b_start, notes in chords:
        for idx, midi in enumerate(notes):
            t_start = (b_start + idx * 0.5) * beat
            sig = music_box_note(note_freq(midi), 1.8, amp=0.22)
            l_g = 0.85 if idx % 2 == 0 else 0.55
            r_g = 0.55 if idx % 2 == 0 else 0.85
            add_into(left, sig, t_start, gain=l_g)
            add_into(right, sig, t_start, gain=r_g)

    # Gentle stereo sleigh-bell pulse every 2 beats
    rng = np.random.default_rng(20251225)
    for b in range(0, total_beats, 2):
        bn = int(SR * 0.14)
        bt = np.arange(bn) / SR
        bell = (
            np.sin(2 * math.pi * 4186 * bt) * 0.35
            + np.sin(2 * math.pi * 5587 * bt) * 0.25
            + rng.normal(0, 0.12, bn)
        ) * np.exp(-bt * 26.0) * 0.12
        add_into(left, bell, b * beat, gain=0.9 if (b // 2) % 2 == 0 else 0.5)
        add_into(right, bell, b * beat, gain=0.5 if (b // 2) % 2 == 0 else 0.9)

    # Smooth loop boundary fade (30 ms)
    fade = int(SR * 0.03)
    ramp = np.linspace(0.0, 1.0, fade)
    left[:fade] *= ramp
    right[:fade] *= ramp
    left[-fade:] *= ramp[::-1]
    right[-fade:] *= ramp[::-1]
    return left, right


def synth_knob_crank() -> np.ndarray:
    """Tactile brass gacha dial crank: 6 crisp mechanical ratchet clicks + spring lock."""
    dur = 0.68
    buf = np.zeros(int(SR * dur), dtype=np.float64)
    rng = np.random.default_rng(101)
    click_times = [0.02, 0.11, 0.20, 0.29, 0.39, 0.50]
    for i, ct in enumerate(click_times):
        cn = int(SR * 0.055)
        t = np.arange(cn) / SR
        base_f = 950.0 + i * 95.0
        click = (
            np.sin(2 * math.pi * base_f * t) * np.exp(-t * 75.0) * 0.7
            + np.sin(2 * math.pi * (base_f * 2.4) * t) * np.exp(-t * 110.0) * 0.4
            + rng.normal(0, 0.35, cn) * np.exp(-t * 140.0)
        )
        add_into(buf, click, ct, gain=0.85 + i * 0.04)
    # Final brass latch thunk
    ln = int(SR * 0.12)
    lt = np.arange(ln) / SR
    latch = np.sin(2 * math.pi * 240.0 * lt) * np.exp(-lt * 28.0) * 0.9 + np.sin(2 * math.pi * 1480.0 * lt) * np.exp(-lt * 45.0) * 0.4
    add_into(buf, latch, 0.55)
    return buf


def synth_capsule_drop() -> np.ndarray:
    """Chute slide + 3 diminishing hollow acrylic bounces onto brass tray."""
    dur = 0.75
    buf = np.zeros(int(SR * dur), dtype=np.float64)
    # Slide whoosh
    sn = int(SR * 0.20)
    st = np.arange(sn) / SR
    f_sweep = 480.0 - 220.0 * (st / 0.20)
    slide = np.sin(2 * math.pi * np.cumsum(f_sweep) / SR) * np.exp(-st * 8.0) * 0.22
    add_into(buf, slide, 0.02)

    bounces = [(0.18, 1.0, 520.0), (0.37, 0.62, 580.0), (0.51, 0.34, 640.0)]
    for bt0, amp, freq in bounces:
        bn = int(SR * 0.16)
        t = np.arange(bn) / SR
        pop = (
            np.sin(2 * math.pi * freq * t) * np.exp(-t * 28.0)
            + 0.45 * np.sin(2 * math.pi * (freq * 1.92) * t) * np.exp(-t * 42.0)
            + 0.22 * np.sin(2 * math.pi * 1650.0 * t) * np.exp(-t * 60.0)
        )
        add_into(buf, pop, bt0, gain=amp)
    return buf


def synth_open_r() -> np.ndarray:
    """R Tier unbox: crisp capsule pop + sparkling ice-silver triad."""
    dur = 1.05
    buf = np.zeros(int(SR * dur), dtype=np.float64)
    # Pop transient
    pn = int(SR * 0.08)
    pt = np.arange(pn) / SR
    pop = np.sin(2 * math.pi * (320.0 + 700.0 * np.exp(-pt * 40.0)) * pt) * np.exp(-pt * 35.0)
    add_into(buf, pop, 0.01, gain=0.95)
    for i, midi in enumerate([77, 81, 84]):
        add_into(buf, music_box_note(note_freq(midi), 0.75, 0.65), 0.07 + i * 0.075)
    return buf


def synth_open_sr() -> np.ndarray:
    """SR Tier unbox: vibrant pop + rising golden harp chord + sleigh shimmer."""
    dur = 1.55
    buf = np.zeros(int(SR * dur), dtype=np.float64)
    pn = int(SR * 0.09)
    pt = np.arange(pn) / SR
    pop = np.sin(2 * math.pi * (360.0 + 900.0 * np.exp(-pt * 36.0)) * pt) * np.exp(-pt * 30.0)
    add_into(buf, pop, 0.01, gain=1.0)
    for i, midi in enumerate([72, 76, 79, 84, 88, 91]):
        add_into(buf, music_box_note(note_freq(midi), 1.05, 0.58), 0.06 + i * 0.065)
    return buf


def synth_open_ssr() -> np.ndarray:
    """SSR Tier unbox: epic burst + shimmering aurora fanfare + triumphant holiday bells."""
    dur = 2.60
    buf = np.zeros(int(SR * dur), dtype=np.float64)
    rng = np.random.default_rng(777)
    # Grand pop + sparkle swoosh
    pn = int(SR * 0.25)
    pt = np.arange(pn) / SR
    pop = (
        np.sin(2 * math.pi * (180.0 + 820.0 * np.exp(-pt * 24.0)) * pt) * np.exp(-pt * 14.0)
        + rng.normal(0, 0.22, pn) * np.exp(-pt * 18.0)
    )
    add_into(buf, pop, 0.01, gain=1.0)
    # Rising celestial arpeggio (F major 9 -> F6)
    arp = [65, 69, 72, 76, 77, 79, 81, 84, 88, 89, 93]
    for i, midi in enumerate(arp):
        add_into(buf, music_box_note(note_freq(midi), 1.45, 0.50), 0.06 + i * 0.062)
    # Shimmering aurora choir pad
    cn = int(SR * 1.9)
    ct = np.arange(cn) / SR
    pad_env = np.minimum(ct / 0.22, 1.0) * np.exp(-np.maximum(ct - 0.5, 0.0) * 1.4)
    pad = np.zeros(cn, dtype=np.float64)
    for midi in [65, 72, 77, 81, 84]:
        f = note_freq(midi)
        pad += np.sin(2 * math.pi * f * ct) * 0.20 + np.sin(2 * math.pi * (f * 1.003) * ct) * 0.14
    add_into(buf, pad * pad_env, 0.35, gain=0.65)
    return buf


def synth_place_figure() -> np.ndarray:
    """Warm wooden desk set-down + cute chime sparkle."""
    dur = 0.42
    buf = np.zeros(int(SR * dur), dtype=np.float64)
    tn = int(SR * 0.09)
    t = np.arange(tn) / SR
    thud = np.sin(2 * math.pi * 175.0 * t) * np.exp(-t * 36.0) * 0.85
    add_into(buf, thud, 0.005)
    add_into(buf, music_box_note(note_freq(84), 0.32, 0.45), 0.02)
    add_into(buf, music_box_note(note_freq(89), 0.30, 0.35), 0.07)
    return buf


def synth_celebration() -> np.ndarray:
    """Full-room aurora snowfall & firework fanfare (~2.7s)."""
    dur = 2.75
    buf = np.zeros(int(SR * dur), dtype=np.float64)
    rng = np.random.default_rng(1225)
    # Three festive firework pops
    for ft0 in (0.12, 0.72, 1.32):
        fn = int(SR * 0.42)
        ft = np.arange(fn) / SR
        burst = (
            np.sin(2 * math.pi * 120.0 * ft) * np.exp(-ft * 14.0) * 0.7
            + rng.normal(0, 0.45, fn) * np.exp(-ft * 9.5) * (0.6 + 0.4 * np.sin(2 * math.pi * 45 * ft))
        )
        add_into(buf, burst, ft0, gain=0.65)
    # Joyful holiday bell cascade
    cascade = [72, 77, 81, 84, 86, 89, 93, 96]
    for i, midi in enumerate(cascade):
        add_into(buf, music_box_note(note_freq(midi), 1.3, 0.48), 0.05 + i * 0.095)
    # Warm shimmering chord
    cn = int(SR * 1.8)
    ct = np.arange(cn) / SR
    env = np.minimum(ct / 0.18, 1.0) * np.exp(-np.maximum(ct - 0.55, 0.0) * 1.5)
    chord = sum(np.sin(2 * math.pi * note_freq(m) * ct) * 0.18 for m in [65, 69, 72, 77, 84])
    add_into(buf, chord * env, 0.55, gain=0.7)
    return buf


def synth_ui_click() -> np.ndarray:
    """Crisp frosted-glass spatial UI click."""
    dur = 0.09
    t = np.arange(int(SR * dur), dtype=np.float64) / SR
    sig = (
        np.sin(2 * math.pi * 1380.0 * t) * np.exp(-t * 70.0) * 0.7
        + np.sin(2 * math.pi * 2760.0 * t) * np.exp(-t * 110.0) * 0.3
    )
    return sig


def main() -> None:
    script_dir = os.path.dirname(os.path.abspath(__file__))
    project_root = os.path.dirname(script_dir)
    src_audio_dir = os.path.join(script_dir, "audio")
    app_audio_dir = os.path.join(project_root, "app", "app", "src", "main", "assets", "audio")
    os.makedirs(src_audio_dir, exist_ok=True)
    os.makedirs(app_audio_dir, exist_ok=True)

    print("=== Santa Gacha Desk: Synthesizing 9 Spatial 48kHz 16-bit WAV Assets ===")
    # Stereo BGM
    bgm_l, bgm_r = synth_bgm_gacha_cozy()
    bgm_src = os.path.join(src_audio_dir, "bgm_gacha_cozy.wav")
    bgm_app = os.path.join(app_audio_dir, "bgm_gacha_cozy.wav")
    bgm_dur = write_wav_stereo(bgm_src, bgm_l, bgm_r)
    shutil.copy2(bgm_src, bgm_app)
    print(f"  [OK] bgm_gacha_cozy.wav       | stereo | 48kHz | {bgm_dur:5.2f}s")

    # Mono 3D point-source SFX
    sfx_specs = [
        ("sfx_knob_crank.wav", synth_knob_crank()),
        ("sfx_capsule_drop.wav", synth_capsule_drop()),
        ("sfx_open_r.wav", synth_open_r()),
        ("sfx_open_sr.wav", synth_open_sr()),
        ("sfx_open_ssr.wav", synth_open_ssr()),
        ("sfx_place_figure.wav", synth_place_figure()),
        ("sfx_celebration.wav", synth_celebration()),
        ("sfx_ui_click.wav", synth_ui_click()),
    ]
    for fname, samples in sfx_specs:
        src_p = os.path.join(src_audio_dir, fname)
        app_p = os.path.join(app_audio_dir, fname)
        d = write_wav_mono(src_p, samples)
        shutil.copy2(src_p, app_p)
        print(f"  [OK] {fname:<24s} | mono   | 48kHz | {d:5.2f}s")


if __name__ == "__main__":
    main()
