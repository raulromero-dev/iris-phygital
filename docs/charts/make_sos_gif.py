#!/usr/bin/env python3
"""Animated GIF (1920x1080, deck style) of the board's triple-press SOS, for the final presentation.

Why (2026-12-06, Aaron): the deck needs to show the emergency text in action. The flow follows the
code, not a mock-up: three quick presses of the board's button (Phygital.ino, DOUBLE_MS 450 ms) send
SOS,button to the linked phone; the board shows "ASKING PHONE"; Iris counts down 10 s (Sos.COUNTDOWN_S,
SosOverlay in Discreet.kt: "YOUR BOARD ASKED FOR HELP", "Texting <contact>", Text now / Cancel), then
Messages opens with the help message (Discreet.DEFAULT_MESSAGE + location when allowed) and the person
presses Send. The countdown is sped up in the GIF and says so. Run: python3 docs/charts/make_sos_gif.py
"""
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont

OUT = Path(__file__).resolve().parent
F = OUT / "fonts"
S = 2                                   # draw at 2x, downsample for smooth edges
W, H = 1920, 1080
BG, CARD, CREAM = (15, 22, 19), (24, 34, 29), (242, 241, 233)
MUTED = (160, 163, 158)
PINK, PINK_TXT = (228, 85, 126), (255, 141, 174)
SOLID = (35, 29, 32)


def font(size, w="Regular"):
    return ImageFont.truetype(str(F / f"MonaSans-{w}.ttf"), size * S)


def R(d, box, r, **kw):
    d.rounded_rectangle([v * S for v in box], radius=r * S, **kw)


def T(d, xy, s, f, fill=CREAM, anchor="la"):
    d.text((xy[0] * S, xy[1] * S), s, font=f, fill=fill, anchor=anchor)


def title(d):
    f = font(64)
    x = 52
    T(d, (x, 150), "Three presses ", f, anchor="ls")
    x += d.textlength("Three presses ", font=f) / S
    w = d.textlength("send for help", font=f) / S
    R(d, (x, 92, x + w + 16, 168), 8, fill=PINK)
    T(d, (x + 8, 150), "send for help", f, anchor="ls")
    T(d, (54, 218), "The board has no cellular radio, so it asks the linked phone, which texts your trusted contact",
      font(28), fill=MUTED, anchor="ls")
    T(d, (50, 1004), "MDE Fall Studio  2026", font(14, "SemiBold"), fill=(255, 255, 255))
    T(d, (50, 1026), "Raul, Aaron, Lily", font(14), fill=(255, 255, 255))


STEPS = ["Press three times", "Board asks the phone", "10 s to cancel", "Messages opens, you press Send"]


def steps(d, active):
    x = 640
    for i, s in enumerate(STEPS):
        f = font(22, "SemiBold" if i == active else "Regular")
        w = d.textlength(f"{i + 1}  {s}", font=f) / S + 36
        on = i == active
        R(d, (x, 950, x + w, 994), 22, fill=PINK if on else CARD)
        T(d, (x + 18, 979), f"{i + 1}  {s}", f, fill=CREAM if on else MUTED, anchor="ls")
        x += w + 14


def board(d, presses=0, pressed=False, toast=None):
    # body (the handheld) with the 2.8" touch screen and the D1 button under it
    R(d, (230, 300, 790, 920), 48, fill=(32, 44, 38), outline=(60, 76, 68), width=3 * S)
    R(d, (290, 350, 730, 720), 18, fill=(10, 14, 12))
    # screen content: header + Sweep page
    T(d, (318, 398), "Sweep", font(30, "SemiBold"))
    R(d, (612, 372, 702, 404), 16, fill=(40, 52, 46))
    T(d, (657, 395), "911", font(18, "SemiBold"), fill=PINK_TXT, anchor="ms")
    d.ellipse([v * S for v in (440, 450, 580, 590)], outline=(*PINK, ), width=6 * S)
    T(d, (510, 530), "3", font(44, "SemiBold"), anchor="ms")
    T(d, (510, 625), "leads nearby", font(20), fill=MUTED, anchor="ms")
    T(d, (510, 690), "phone linked", font(16), fill=MUTED, anchor="ms")
    if toast:
        R(d, (330, 470, 690, 560), 16, fill=PINK)
        T(d, (510, 527), toast, font(30, "SemiBold"), anchor="ms")
    # button
    r = 46 if not pressed else 40
    cx, cy = 510, 815
    if pressed:
        d.ellipse([v * S for v in (cx - 70, cy - 70, cx + 70, cy + 70)], outline=PINK, width=4 * S)
    d.ellipse([v * S for v in (cx - r, cy - r, cx + r, cy + r)], fill=PINK if pressed else (70, 86, 78))
    T(d, (cx, cy + 9), "D1", font(24, "SemiBold"), anchor="ms")
    # press counter
    for i in range(3):
        on = i < presses
        d.ellipse([v * S for v in (630 + i * 34, 800, 654 + i * 34, 824)], fill=PINK if on else (50, 62, 56))
    T(d, (510, 960 - 70), "", font(10))


def waves(d, k):
    # Bluetooth line from board to phone: three dots travelling right
    for i in range(3):
        x = 830 + ((k * 90 + i * 110) % 330)
        d.ellipse([v * S for v in (x - 9, 601, x + 9, 619)], fill=PINK)


def phone(d, screen, n=10):
    R(d, (1200, 270, 1580, 1010), 56, fill=(8, 8, 8), outline=(70, 70, 70), width=3 * S)
    R(d, (1214, 284, 1566, 996), 46, fill=SOLID if screen not in ("messages", "sent") else (245, 245, 247))
    R(d, (1350, 298, 1430, 318), 10, fill=(8, 8, 8))
    cx = 1390
    if screen == "home":
        T(d, (1240, 380), "Iris", font(34, "SemiBold"))
        T(d, (1240, 415), "Sweep", font(20), fill=MUTED)
        d.ellipse([v * S for v in (1300, 480, 1480, 660)], outline=PINK, width=5 * S)
        T(d, (cx, 585), "3", font(48, "SemiBold"), anchor="ms")
        T(d, (cx, 700), "leads nearby", font(20), fill=MUTED, anchor="ms")
        T(d, (cx, 920), "Board linked", font(18), fill=MUTED, anchor="ms")
    elif screen == "countdown":
        T(d, (cx, 400), "YOUR BOARD ASKED FOR HELP", font(17, "SemiBold"), fill=PINK_TXT, anchor="ms")
        d.ellipse([v * S for v in (cx - 80, 440, cx + 80, 600)], fill=PINK)
        T(d, (cx, 545), str(n), font(64, "SemiBold"), anchor="ms")
        T(d, (cx, 660), "Texting Sam", font(30, "SemiBold"), anchor="ms")
        T(d, (cx, 692), "trusted contact", font(18), fill=MUTED, anchor="ms")
        T(d, (cx, 730), "Messages opens with your help", font(16), fill=MUTED, anchor="ms")
        T(d, (cx, 752), "message. You press Send.", font(16), fill=MUTED, anchor="ms")
        R(d, (1250, 800, 1530, 856), 28, fill=PINK)
        T(d, (cx, 836), "Text now", font(22, "SemiBold"), anchor="ms")
        R(d, (1250, 872, 1530, 928), 28, outline=(110, 104, 106), width=2 * S)
        T(d, (cx, 908), "Cancel", font(22), anchor="ms")
    elif screen in ("messages", "sent"):
        ink = (20, 20, 22)
        T(d, (cx, 360), "Sam", font(24, "SemiBold"), fill=ink, anchor="ms")
        T(d, (cx, 386), "trusted contact", font(15), fill=(120, 120, 125), anchor="ms")
        d.line([1214 * S, 410 * S, 1566 * S, 410 * S], fill=(220, 220, 224), width=2 * S)
        lines = ["I need help. Please call me", "or come find me.", "My location (9:42 PM):", "maps.google.com/?q=…"]
        if screen == "sent":
            R(d, (1260, 650, 1550, 800), 22, fill=(52, 120, 246))
            for i, l in enumerate(lines):
                T(d, (1278, 685 + i * 30), l, font(17), fill=(255, 255, 255), anchor="ls")
            T(d, (1550, 826), "Delivered", font(14), fill=(120, 120, 125), anchor="rs")
        R(d, (1232, 850, 1548, 980 if screen == "messages" else 900), 22, outline=(205, 205, 210), width=2 * S)
        if screen == "messages":
            for i, l in enumerate(lines):
                T(d, (1250, 885 + i * 26), l, font(16), fill=ink, anchor="ls")
            d.ellipse([v * S for v in (1496, 930, 1540, 974)], fill=PINK)
            T(d, (1518, 960), "↑", font(26, "SemiBold"), anchor="ms")
            T(d, (1470, 1004 + 0), "", font(10))


def wrap(d, s, f, width):
    out, line = [], ""
    for w in s.split():
        t = (line + " " + w).strip()
        if d.textlength(t, font=f) / S > width and line:
            out.append(line); line = w
        else:
            line = t
    return out + [line]


def frame(step, bstate, pscreen, n=10, k=0, caption=None):
    im = Image.new("RGB", (W * S, H * S), BG)
    d = ImageDraw.Draw(im)
    title(d)
    board(d, **bstate)
    if k:
        waves(d, k)
    # the phone is drawn on its own layer and pasted at 88 % so it clears the step pills
    ph = Image.new("RGB", (W * S, H * S), BG)
    phone(ImageDraw.Draw(ph), pscreen, n)
    crop = ph.crop([v * S for v in (1196, 266, 1584, 1014)])
    crop = crop.resize((int(crop.width * 0.88), int(crop.height * 0.88)), Image.LANCZOS)
    im.paste(crop, (1150 * S, 272 * S))
    steps(d, step)
    if caption:   # the right-hand column says what is happening
        f = font(24)
        for i, l in enumerate(wrap(d, caption, f, 300)):
            T(d, (1530, 560 + i * 34), l, f, fill=MUTED, anchor="ls")
    return im.resize((W, H), Image.LANCZOS)


frames, durs = [], []
def add(im, ms):
    frames.append(im); durs.append(ms)

add(frame(0, dict(), "home", caption="Press the button on the board three times."), 1400)
for p in (1, 2, 3):
    add(frame(0, dict(presses=p, pressed=True), "home", caption="Three quick presses, each within 0.45 s of the last."), 330)
    if p < 3:
        add(frame(0, dict(presses=p), "home", caption="Three quick presses, each within 0.45 s of the last."), 200)
for k in range(1, 6):
    add(frame(1, dict(presses=3, toast="ASKING PHONE"), "home", k=k, caption="The board asks the linked phone over Bluetooth."), 220)
for n in range(10, 0, -1):
    add(frame(2, dict(toast="ASKING PHONE" if n > 8 else None), "countdown", n=n,
              caption="Iris counts down 10 s. Cancel stops it, so a press in a pocket texts no one. (Sped up here.)"), 420 if n > 1 else 700)
add(frame(3, dict(), "messages", caption="Messages opens with the help message and your location filled in. You press Send."), 1600)
add(frame(3, dict(), "sent", caption="Sent. In discreet mode the same steps run silently, behind the disguise."), 2600)

out = OUT / "sos_triple_press.gif"
pal = [f.quantize(colors=128, method=Image.Quantize.MEDIANCUT, dither=Image.Dither.NONE) for f in frames]
pal[0].save(out, save_all=True, append_images=pal[1:], duration=durs, loop=0, optimize=True, disposal=1)
frames[17].save(OUT / "sos_triple_press_still.png")
print("wrote", out, f"{out.stat().st_size / 1e6:.1f} MB,", len(frames), "frames,", sum(durs) / 1000, "s")
