"""Convert the selected Salamander Grand Piano v3 FLACs to stereo PCM for Android.

Run python3 tools/prepare_piano.py /path/to/SalamanderGrandPiano/Samples
with ffmpeg on PATH. Only the 27 source files listed below are needed.
"""
from array import array
from math import sqrt
from pathlib import Path
import subprocess
import sys

ROOTS = "C3 D#3 F#3 A3 C4 D#4 F#4 A4 C5".split()
RATE = 24000
TAIL_GAIN = 10 ** (4 / 20)  # +4 dB
DEST = Path(__file__).resolve().parents[1] / "app/src/main/assets/piano"


def decode(path):
    args = ["ffmpeg", "-v", "error", "-i", path, "-af", "highpass=f=32",
            "-ar", str(RATE), "-ac", "2", "-f", "s16le", "-"]
    audio = array("h", subprocess.check_output(args))
    if sys.byteorder != "little":
        audio.byteswap()
    return audio


def prepare(path, target):
    audio = decode(path)
    # Keep four milliseconds of hammer attack before the string speaks.
    peak = max(max(audio), -min(audio))
    onset = next(i // 2 for i, x in enumerate(audio) if abs(x) > peak * .05)
    start = max(0, onset - RATE * 4 // 1000)
    window = audio[start * 2:start * 2 + int(.4 * RATE) * 2]
    rms = sqrt(sum(x * x for x in window) / len(window))
    # Equalize the layers here. The player applies velocity once at note-on.
    gain = min(4200 / rms, 23000 / peak)
    frames = len(audio) // 2 - start
    # Cancel the extra gain during the attack, then bring it in smoothly by 1 s.
    # Preserve the recorded decay, easing only the final 20 ms to digital silence.
    filters = (f"highpass=f=32,aresample={RATE},atrim=start_sample={start},"
               f"asetpts=PTS-STARTPTS,volume={gain * TAIL_GAIN:.8f},afade=t=in:d=0.001,"
               f"afade=t=in:st=0.15:d=0.85:curve=hsin:silence={1 / TAIL_GAIN:.8f},"
               f"afade=t=out:ss={frames - RATE // 50}:ns={RATE // 50}")
    pcm = subprocess.check_output(["ffmpeg", "-v", "error", "-i", path, "-af", filters,
                                   "-ac", "2", "-f", "s16le", "-"])
    assert len(pcm) == frames * 4
    target.write_bytes(pcm)


if __name__ == "__main__":
    DEST.mkdir(parents=True, exist_ok=True)
    for i, name in enumerate(ROOTS):
        for layer in (5, 9, 13):
            prepare(Path(sys.argv[1]) / f"{name}v{layer}.flac", DEST / f"{48 + 3*i}-{layer}.pcm")
