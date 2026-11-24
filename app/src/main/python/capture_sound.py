"""
Valkyrie companion — melody -> Flipper tone file.

Converts a clip's lead melody into a monophonic tone the Flipper piezo can play:
PCM (from Android MediaCodec on the phone, or a WAV on the host) ->
downmix mono -> decimate to 8 kHz -> frame-wise YIN pitch -> median smooth ->
segment into sustained notes -> quantize Hz to semitones + durations ->
emit RTTTL and Flipper Music Format (.fmf) strings.

Pure stdlib: runs the same on host CPython and in the app's Chaquopy runtime
(no numpy / no pip). Tuned for a ~5-8 s snippet; a clean lead converts well,
a dense mix comes out rough (that's inherent to a monophonic piezo).
"""

import json
import math
import struct
import wave

TARGET_SR = 8000        # decimate to this before analysis
MAX_SECONDS = 20.0      # scan first 20s so a melody hidden behind an intro is still found
FRAME = 640             # 80 ms analysis window @ 8 kHz
HOP = 320               # 40 ms hop
FMIN = 78.0             # lowest melodic pitch tracked (~D#2)
FMAX = 1200.0           # highest (~D6)
YIN_THRESH = 0.15       # YIN absolute threshold
MIN_NOTE_HOPS = 2       # ignore/merge notes shorter than this
MAX_NOTES = 24          # cap the chirp length
DEFAULT_BPM = 120

NOTE_NAMES = ['C', 'C#', 'D', 'D#', 'E', 'F', 'F#', 'G', 'G#', 'A', 'A#', 'B']


def _pcm_to_int_list(pcm, bits):
    if bits == 16:
        n = len(pcm) // 2
        return list(struct.unpack('<%dh' % n, pcm[:n * 2]))
    elif bits == 8:
        return [b - 128 for b in pcm]
    elif bits == 32:
        n = len(pcm) // 4
        return list(struct.unpack('<%di' % n, pcm[:n * 4]))
    raise ValueError('unsupported bits=%r' % bits)


def _downmix_decimate(samples, sr, channels):
    """Interleaved int samples -> mono float list at TARGET_SR (box-decimated)."""
    if channels > 1:
        c = channels
        mono = [sum(samples[i:i + c]) / c
                for i in range(0, len(samples) - c + 1, c)]
    else:
        mono = [float(s) for s in samples]
    # clamp to the first MAX_SECONDS at the source rate
    mono = mono[:int(MAX_SECONDS * sr)]
    if sr == TARGET_SR or not mono:
        return mono
    ratio = sr / float(TARGET_SR)
    out = []
    pos = 0.0
    while True:
        a = int(pos)
        b = int(pos + ratio)
        if b <= a:
            b = a + 1
        if b > len(mono):
            break
        out.append(sum(mono[a:b]) / (b - a))
        pos += ratio
    return out


def _rms(frame):
    if not frame:
        return 0.0
    return math.sqrt(sum(x * x for x in frame) / len(frame))


def _yin_pitch(frame, sr):
    """YIN f0 estimate for one frame; returns Hz in [FMIN,FMAX] or 0.0."""
    tau_min = max(2, int(sr / FMAX))
    tau_max = min(len(frame) - 1, int(sr / FMIN))
    if tau_max <= tau_min:
        return 0.0
    d = [0.0] * (tau_max + 1)
    for tau in range(tau_min, tau_max + 1):
        s = 0.0
        shifted = frame[tau:]
        for a, b in zip(frame, shifted):
            diff = a - b
            s += diff * diff
        d[tau] = s
    # cumulative mean normalized difference
    cmnd = [1.0] * (tau_max + 1)
    running = 0.0
    k = 0
    for tau in range(tau_min, tau_max + 1):
        running += d[tau]
        k += 1
        cmnd[tau] = (d[tau] * k / running) if running > 0 else 1.0
    # first local min below the absolute threshold
    best = 0
    tau = tau_min
    while tau <= tau_max:
        if cmnd[tau] < YIN_THRESH:
            while tau + 1 <= tau_max and cmnd[tau + 1] < cmnd[tau]:
                tau += 1
            best = tau
            break
        tau += 1
    if best == 0:
        mn = min(range(tau_min, tau_max + 1), key=lambda t: cmnd[t])
        if cmnd[mn] < 0.35:
            best = mn
        else:
            return 0.0
    # parabolic interpolation
    if tau_min < best < tau_max:
        a, b, c = cmnd[best - 1], cmnd[best], cmnd[best + 1]
        denom = a + c - 2 * b
        period = best + (0.5 * (a - c) / denom if denom else 0.0)
    else:
        period = best
    return sr / period if period > 0 else 0.0


def _hz_to_midi(hz):
    return int(round(69 + 12 * math.log(hz / 440.0, 2)))


def _frame_pitches(mono, sr):
    overall = _rms(mono) or 1.0
    gate = overall * 0.10  # accept quieter frames (vocal/soft leads) as pitched
    out = []
    i = 0
    while i + FRAME <= len(mono):
        frame = mono[i:i + FRAME]
        if _rms(frame) < gate:
            out.append(None)
        else:
            hz = _yin_pitch(frame, sr)
            out.append(_hz_to_midi(hz) if FMIN <= hz <= FMAX else None)
        i += HOP
    return out


def _median3(seq):
    out = list(seq)
    for i in range(1, len(seq) - 1):
        vals = sorted(v for v in (seq[i - 1], seq[i], seq[i + 1]) if v is not None)
        out[i] = vals[len(vals) // 2] if vals else None
    return out


def _segment(midis):
    notes = []
    cur, count = 'INIT', 0
    for m in midis:
        if m == cur:
            count += 1
        else:
            if count:
                notes.append([cur, count])
            cur, count = m, 1
    if count:
        notes.append([cur, count])
    merged = []
    for m, c in notes:
        if m is not None and c < MIN_NOTE_HOPS:
            m = None  # too short to be a real note -> rest
        if merged and merged[-1][0] == m:
            merged[-1][1] += c
        else:
            merged.append([m, c])
    return merged


def _dur_value(hops, hop_s, beat_s):
    secs = hops * hop_s
    whole = 4.0 * beat_s
    frac = (secs / whole) if whole else 0.25
    return min((1, 2, 4, 8, 16), key=lambda d: abs((1.0 / d) - frac))


def _emit(notes, name, bpm):
    hop_s = HOP / float(TARGET_SR)
    beat_s = 60.0 / bpm
    rtttl_toks, fmf_toks = [], []
    for m, c in notes[:MAX_NOTES]:
        d = _dur_value(c, hop_s, beat_s)
        if m is None:
            rtttl_toks.append('%dp' % d)
            fmf_toks.append('%dP' % d)
        else:
            octv = max(4, min(7, (m // 12) - 1))
            nm = NOTE_NAMES[m % 12]
            rtttl_toks.append('%d%s%d' % (d, nm.lower(), octv))
            fmf_toks.append('%d%s%d' % (d, nm, octv))
    safe = ''.join(ch for ch in name if ch.isalnum())[:10] or 'FoxCap'
    rtttl = '%s:d=4,o=5,b=%d:%s' % (safe, int(bpm), ','.join(rtttl_toks))
    fmf = ('Filetype: Flipper Music Format\nVersion: 0\n'
           'BPM: %d\nDuration: 4\nOctave: 5\nNotes: %s\n'
           % (int(bpm), ' '.join(fmf_toks)))
    return rtttl, fmf


def convert(pcm, sample_rate, channels=1, bits=16, name='FoxCap', bpm=DEFAULT_BPM):
    """Main entry (phone calls this with MediaCodec PCM). Returns a dict."""
    samples = _pcm_to_int_list(pcm, bits) if isinstance(pcm, (bytes, bytearray)) else list(pcm)
    mono = _downmix_decimate(samples, sample_rate, channels)
    midis = _median3(_frame_pitches(mono, TARGET_SR))
    notes = _segment(midis)
    # trim leading/trailing rests
    while notes and notes[0][0] is None:
        notes.pop(0)
    while notes and notes[-1][0] is None:
        notes.pop()
    n_real = sum(1 for m, _ in notes if m is not None)
    rtttl, fmf = _emit(notes, name, bpm)
    return {'rtttl': rtttl, 'fmf': fmf, 'n_notes': n_real,
            'letters': [NOTE_NAMES[m % 12].lower() for m, _ in notes if m is not None]}


def convert_json(pcm, sample_rate, channels=1, bits=16, name='FoxCap', bpm=DEFAULT_BPM):
    """JSON wrapper for the Kotlin/Chaquopy bridge; never raises."""
    try:
        r = convert(pcm, sample_rate, channels, bits, name, bpm)
        r['ok'] = True
        return json.dumps(r)
    except Exception as e:  # report to the UI instead of crashing the app
        return json.dumps({'ok': False, 'error': str(e)})


def convert_wav(path, name='FoxCap', bpm=DEFAULT_BPM):
    with wave.open(path, 'rb') as w:
        ch, width, sr, nframes = w.getnchannels(), w.getsampwidth(), w.getframerate(), w.getnframes()
        raw = w.readframes(nframes)
    return convert(raw, sr, ch, width * 8, name, bpm)


# ------------------------------- host self-test -----------------------------
def _synth(freqs, dur=0.45, sr=22050, gap=0.06, amp=12000):
    data = []
    for f in freqs:
        for i in range(int(dur * sr)):
            data.append(int(amp * math.sin(2 * math.pi * f * i / sr)))
        data.extend([0] * int(gap * sr))
    return struct.pack('<%dh' % len(data), *data), sr


if __name__ == '__main__':
    # C4 E4 G4 C5 major arpeggio
    pcm, sr = _synth([261.63, 329.63, 392.00, 523.25])
    r = convert(pcm, sr, channels=1, bits=16, name='TestArp')
    print('notes:', r['n_notes'], 'letters:', r['letters'])
    print('RTTTL:', r['rtttl'])
    print('FMF  :', r['fmf'].replace('\n', ' | '))
    got = r['letters']
    expect = ['c', 'e', 'g', 'c']
    ok = got == expect
    print('SELF-TEST', 'PASS' if ok else 'FAIL (got %r expected %r)' % (got, expect))
    raise SystemExit(0 if ok else 1)
