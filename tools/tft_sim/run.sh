#!/bin/zsh
# Builds and runs the touch-screen simulator, then converts its frames to PNG in tools/tft_sim/out/.
#   tools/tft_sim/run.sh            # eight scripted screens
# Needs the Adafruit GFX library (Arduino IDE install) and Pillow in .venv.
set -e
HERE=${0:A:h}
GFX=${GFX:-$HOME/Documents/Arduino/libraries/Adafruit_GFX_Library}
cd "$HERE"
mkdir -p out
c++ -std=c++17 -O1 -w -DARDUINO=10819 -I stubs -I "$GFX" -I ../.. sim.cpp "$GFX/Adafruit_GFX.cpp" -o out/sim
(cd "$HERE" && ./out/sim)
"$HERE/../../.venv/bin/python" - <<'EOF'
from PIL import Image
import glob, os
here = os.path.dirname(os.path.abspath(__file__)) if "__file__" in globals() else os.getcwd()
for raw in sorted(glob.glob("out/*.raw")):
    im = Image.frombytes("RGB", (240, 320), open(raw, "rb").read())
    im = im.resize((480, 640), Image.NEAREST)   # 2x so the panel's pixels are easy to judge
    im.save(raw[:-4] + ".png"); os.remove(raw)
    print("png", raw[:-4] + ".png")
EOF
