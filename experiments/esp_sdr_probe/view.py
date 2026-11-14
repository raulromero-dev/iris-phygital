"""Talk to esp_sdr_probe.ino: run a sweep, or dump one burst and plot it.

    .venv/bin/python experiments/esp_sdr_probe/view.py --port /dev/cu.usbmodem1101 sweep
    .venv/bin/python experiments/esp_sdr_probe/view.py --port /dev/cu.usbmodem1101 plot --mhz 2426

The sketch's report line: SDR,<MHz>,<rate>,<floor dB>,<bursts>,<longest us>,<peak dB>,<bw kHz>,<guess>
"""

from __future__ import annotations

import argparse
import sys
import time
import zlib

import numpy as np
import serial

RATE_HZ = {0: 80e6, 1: 40e6, 6: 16e6}


def send(ser, cmd, wait=0.3):
    ser.write((cmd + "\n").encode())
    time.sleep(wait)


def lines(ser, seconds):
    t0 = time.time()
    while time.time() - t0 < seconds:
        l = ser.readline().decode(errors="replace").strip()
        if l:
            yield l


def sweep(ser, rounds):
    print(f"{'MHz':>5} {'floor':>6} {'bursts':>6} {'longest':>8} {'peak':>6} {'bw kHz':>7}  guess")
    for _ in range(rounds):
        send(ser, "s", 0)
        for l in lines(ser, 6):
            if l.startswith("SDR,"):
                f = l.split(",")
                print(f"{f[1]:>5} {f[3]:>6} {f[4]:>6} {f[5]:>7}us {f[6]:>6} {f[7]:>7}  {f[8]}")
            elif l.startswith("ERR"):
                print(l)


def grab(ser):
    send(ser, "c", 0)
    for l in lines(ser, 3):
        if l.startswith("SDR,"):
            print(l)
            break
    send(ser, "d", 0)
    while True:
        l = ser.readline().decode(errors="replace").strip()
        if not l:
            sys.exit("no DATA header")
        if l.startswith("DATA "):
            _, n, crc, us = l.split()
            n = int(n)
            break
    raw = ser.read(2 * n)
    if zlib.crc32(raw) & 0xFFFFFFFF != int(crc, 16):
        print("warning: crc mismatch")
    a = np.frombuffer(raw, dtype=np.int8).astype(np.float32)
    return a[0::2] + 1j * (-a[1::2]), int(us)


def plot(ser, mhz, rate, save=None):
    import matplotlib
    if save:
        matplotlib.use("Agg")
    import matplotlib.pyplot as plt

    send(ser, f"f {mhz}")
    send(ser, f"r {rate}")
    x, us = grab(ser)
    fs = RATE_HZ[rate]
    t = np.arange(len(x)) / fs * 1e3
    fig, ax = plt.subplots(3, 1, figsize=(10, 8))
    ax[0].plot(t, 10 * np.log10(np.abs(x) ** 2 + 1))
    ax[0].set(title=f"{mhz} MHz, {fs/1e6:.0f} MS/s, {len(x)} samples, capture {us} us", xlabel="ms", ylabel="power dB")
    nfft = 256
    spec = np.abs(np.fft.fftshift(np.fft.fft(x[:nfft] * np.hanning(nfft)))) ** 2
    fax = np.fft.fftshift(np.fft.fftfreq(nfft, 1 / fs)) / 1e6
    ax[1].plot(fax, 10 * np.log10(spec + 1))
    ax[1].set(title="spectrum of the first 256 samples", xlabel="MHz from centre", ylabel="dB")
    seg = len(x) // nfft
    S = np.array([np.abs(np.fft.fftshift(np.fft.fft(x[i * nfft:(i + 1) * nfft] * np.hanning(nfft)))) ** 2 for i in range(seg)])
    ax[2].imshow(10 * np.log10(S.T + 1), aspect="auto", origin="lower",
                 extent=[0, seg * nfft / fs * 1e3, fax[0], fax[-1]])
    ax[2].set(title="spectrogram", xlabel="ms", ylabel="MHz from centre")
    plt.tight_layout()
    if save:
        plt.savefig(save, dpi=100)
        print(f"saved {save}")
    else:
        plt.show()


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--port", required=True)
    sub = ap.add_subparsers(dest="cmd", required=True)
    s = sub.add_parser("sweep"); s.add_argument("--rounds", type=int, default=3)
    p = sub.add_parser("plot"); p.add_argument("--mhz", type=int, default=2426); p.add_argument("--rate", type=int, default=6, choices=[0, 1, 6])
    p.add_argument("--save", help="write a PNG instead of opening a window")
    a = ap.parse_args()
    ser = serial.Serial(a.port, 115200, timeout=1)
    time.sleep(1.5)
    ser.reset_input_buffer()
    send(ser, "i")
    for l in lines(ser, 1):
        print(l)
    if a.cmd == "sweep":
        sweep(ser, a.rounds)
    else:
        plot(ser, a.mhz, a.rate, a.save)


if __name__ == "__main__":
    main()
