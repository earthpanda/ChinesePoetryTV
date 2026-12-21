"""Prepare local audio assets; the licensed original is supplied explicitly."""
import argparse
import json
import math
from pathlib import Path
import struct
import subprocess
import tempfile
import wave


def run(*args):
    subprocess.run(args, check=True)


def chime(path, notes, duration):
    rate = 44100
    samples = []
    for index in range(round(rate * duration)):
        time = index / rate
        value = 0.0
        for frequency, onset in notes:
            age = time - onset
            if age < 0:
                continue
            envelope = min(age / .012, 1.0) * math.exp(-age * 9)
            tone = math.sin(2 * math.pi * frequency * age) + .12 * math.sin(4 * math.pi * frequency * age)
            value += .22 * envelope * tone
        value *= min(max((duration - time) / .06, 0.0), 1.0)
        samples.append(round(max(-1.0, min(1.0, value)) * 32767))
    with wave.open(str(path), 'wb') as output:
        output.setnchannels(1)
        output.setsampwidth(2)
        output.setframerate(rate)
        output.writeframes(struct.pack('<' + 'h' * len(samples), *samples))


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--source', type=Path, required=True)
    parser.add_argument('--duration', type=float)
    parser.add_argument('--output', type=Path, default=Path(__file__).resolve().parents[1] / 'app/src/main/res/raw')
    args = parser.parse_args()
    args.output.mkdir(parents=True, exist_ok=True)
    duration = float(subprocess.check_output([
        'ffprobe', '-v', 'error', '-show_entries', 'format=duration',
        '-of', 'default=noprint_wrappers=1:nokey=1', str(args.source)], text=True).strip())
    if args.duration is not None:
        duration = min(duration, args.duration)
    run('ffmpeg', '-v', 'error', '-y', '-i', str(args.source), '-t', str(duration), '-vn', '-map_metadata', '-1',
        '-ac', '1', '-ar', '44100', '-af',
        f'loudnorm=I=-18:TP=-3:LRA=9,afade=t=in:d=0.7,afade=t=out:st={duration - 2:.3f}:d=2',
        '-c:a', 'libvorbis', '-q:a', '2', str(args.output / 'bgm_reading.ogg'))
    with tempfile.TemporaryDirectory(prefix='poetry-audio-') as temporary:
        for name, notes, seconds in [
            ('answer_correct', [(587.33, 0), (880.0, .11), (1174.66, .22)], .60),
            ('answer_incorrect', [(392.0, 0), (293.66, .15)], .53),
        ]:
            source = Path(temporary) / (name + '.wav')
            chime(source, notes, seconds)
            run('ffmpeg', '-v', 'error', '-y', '-i', str(source), '-map_metadata', '-1',
                '-c:a', 'libvorbis', '-q:a', '4', str(args.output / (name + '.ogg')))
    print(json.dumps({p.name: p.stat().st_size for p in args.output.glob('*.ogg')}, indent=2))


if __name__ == '__main__':
    main()
