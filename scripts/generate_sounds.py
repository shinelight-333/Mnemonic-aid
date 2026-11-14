"""Generate original notification tones; no downloads or third-party audio."""
from array import array
from math import exp, pi, sin, tanh
from pathlib import Path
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
    pcm = array('h', (round(value / peak * 0.90 * 32767) for value in samples))
    if sys.byteorder != 'little':
        pcm.byteswap()
    DESTINATION.mkdir(parents=True, exist_ok=True)
    with wave.open(str(DESTINATION / f'reminder_{name}.wav'), 'wb') as output:
        output.setnchannels(1)
        output.setsampwidth(2)
        output.setframerate(RATE)
        output.writeframes(pcm.tobytes())
    print(f'{name}: {duration:.1f}s, {len(pcm)} samples')

tone('bright', [(0, .45, 1175), (.56, .45, 1568), (1.18, .7, 1175), (2.02, .7, 1568)], 3.0)
tone('triple', [(0, .55, 1047), (.8, .55, 1047), (1.6, .9, 1397)], 2.9)
tone('bell', [(0, 1.6, 880), (.85, 1.6, 1175), (1.7, 1.8, 1568)], 3.8, bell=True)
tone('rising', [(0, .5, 784), (.55, .5, 988), (1.1, .5, 1175), (1.65, 1.0, 1568)], 3.0)
tone('rhythm', [(0, .3, 1319), (.42, .3, 1319), (1.05, .65, 988), (1.95, .3, 1319), (2.37, .8, 1568)], 3.5)
