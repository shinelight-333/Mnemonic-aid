"""Generate original notification tones; no downloads or third-party audio."""
from array import array
from math import exp, pi, sin, sqrt, tanh, tau
from pathlib import Path
from random import Random
import sys
import wave

RATE = 44100
DESTINATION = Path(__file__).resolve().parents[1] / 'app/src/main/res/raw'

def tone(name, notes, duration, bell=False):
    samples = [0.0] * int(RATE * duration)
    for start, length, frequency in notes:
        for frame in range(int(length * RATE)):
            t = frame / RATE
            attack = min(1.0, t / 0.008)
            release = min(1.0, max(0.0, (length - t) / 0.07))
            envelope = attack * release * (exp(-2.7 * t) if bell else (0.65 + 0.35 * exp(-4 * t)))
            value = sin(2 * pi * frequency * t)
            value += 0.30 * sin(2 * pi * frequency * (2.76 if bell else 2) * t)
            value += 0.12 * sin(2 * pi * frequency * (4.07 if bell else 3) * t)
            index = int(start * RATE) + frame
            if index < len(samples):
                samples[index] += envelope * value
    # Soft limiting and a conservative peak avoid clipped samples at high volume.
    samples = [tanh(value * 1.15) for value in samples]
    peak = max(map(abs, samples))
    write(name, samples, 0.90 / peak)


def write(name, samples, gain):
    pcm = array('h', (round(value * gain * 32767) for value in samples))
    if sys.byteorder != 'little':
        pcm.byteswap()
    DESTINATION.mkdir(parents=True, exist_ok=True)
    with wave.open(str(DESTINATION / f'reminder_{name}.wav'), 'wb') as output:
        output.setnchannels(1)
        output.setsampwidth(2)
        output.setframerate(RATE)
        output.writeframes(pcm.tobytes())
    print(f'{name}: {len(pcm) / RATE:.1f}s, {len(pcm)} samples')

tone('bright', [(0, .45, 1175), (.56, .45, 1568), (1.18, .7, 1175), (2.02, .7, 1568)], 3.0)
tone('triple', [(0, .55, 1047), (.8, .55, 1047), (1.6, .9, 1397)], 2.9)
tone('bell', [(0, 1.6, 880), (.85, 1.6, 1175), (1.7, 1.8, 1568)], 3.8, bell=True)
tone('rising', [(0, .5, 784), (.55, .5, 988), (1.1, .5, 1175), (1.65, 1.0, 1568)], 3.0)
tone('rhythm', [(0, .3, 1319), (.42, .3, 1319), (1.05, .65, 988), (1.95, .3, 1319), (2.37, .8, 1568)], 3.5)


def blank(duration):
    return [0.0] * round(RATE * duration)


def voice(samples, start, duration, waveform):
    offset = round(start * RATE)
    for i in range(min(round(duration * RATE), len(samples) - offset)):
        t = i / RATE
        edge = min(1.0, t / .012, (duration - t) / .04)
        samples[offset + i] += edge * waveform(t)


def finish(name, samples, rms, peak):
    # Match average energy within each family, keeping headroom for transients.
    energy = sqrt(sum(s * s for s in samples) / len(samples))
    write(name, samples, min(rms / energy, peak / max(map(abs, samples))))


def nature(name):
    samples = blank(2.8)
    rng = Random(name)
    if name == 'bird':
        for start, base, glide in [(0.1, 1500, 3400), (.42, 2400, -2500),
                                   (1.25, 1550, 3000), (1.6, 2200, -1900)]:
            voice(samples, start, .32, lambda t: sin(pi * t / .32) ** 2 *
                  sin(tau * (base * t + .5 * glide * t * t) + .5 * sin(tau * 28 * t)))
    elif name == 'cricket':
        for burst in [.10, .63, 1.24, 1.87]:
            for pulse in range(5):
                voice(samples, burst + pulse * .048, .032,
                      lambda t: sin(pi * t / .032) * (sin(tau * 2970 * t) + .28 * sin(tau * 3650 * t)))
    else:
        # Two filtered noise bands give the water a changing, non-tonal bed.
        slow = fast = 0.0
        for i in range(len(samples)):
            t = i / RATE
            noise = rng.uniform(-1, 1)
            slow += .035 * (noise - slow)
            fast += .28 * (noise - fast)
            if name == 'surf':
                swell = sin(pi * t / 1.4) ** 2
                sample = swell * (2 * slow + swell * (fast - slow))
            elif name == 'rain':
                sample = .55 * (noise - fast) + .3 * slow
            else:
                sample = .7 * slow
            samples[i] = sample * min(1, t / .22, (2.8 - t) / .32)
        if name in ('brook', 'rain'):
            for _ in range(48 if name == 'brook' else 24):
                frequency = rng.uniform(560, 1450)
                level = rng.uniform(.25, .75)
                slope = 2500 if name == 'brook' else -950
                voice(samples, rng.uniform(.07, 2.56), .17, lambda t: level * exp(-24 * t) *
                      sin(tau * (frequency * t + .5 * slope * t * t)))
    finish(name, samples, .105, .52)


def space(name, events):
    samples = blank(3.2)
    for start, length, pitch, glide in events:
        # Phase modulation adds soft sidebands. Overlapping releases form a short tail.
        def oscillator(t):
            envelope = min(1, t / min(.22, length / 5)) * (1 - t / length) ** 1.6
            phase = tau * (pitch * t + .5 * glide * t * t)
            return envelope * (sin(phase + .45 * sin(tau * pitch * 1.49 * t)) +
                               .20 * sin(phase * 2.005))
        voice(samples, start, length, oscillator)
    finish(name, samples, .033, .17)


for sound in ['bird', 'brook', 'rain', 'surf', 'cricket']:
    nature(sound)

space('orbit', [(.05, 2.4, 392, 19), (.55, 2.5, 587, -25)])
space('pulsar', [(.12 + i * .43, .36, 370 + i * 7, -80) for i in range(6)])
space('aurora', [(.08, 2.9, 349, 3), (.45, 2.6, 440, -3), (.85, 2.2, 523, 4)])
space('comet', [(.06, 1.2, 570, 490), (1.02, 1.5, 1120, -430), (1.65, 1.4, 780, -215)])
space('stardust', [(.08 + i * .29, .94, pitch, 11) for i, pitch in
                   enumerate([784, 1175, 988, 1568, 880, 1319, 1047, 784])])
