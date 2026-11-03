#!/bin/sh
# Download the two pre-trained thermal models into thermal/vendor/ (not committed:
# SPIRE has no license, so we don't redistribute it).
#   ADGFNet-Lite  github.com/kuaileBenbi/ADGFNet       MIT
#   SPIRE         github.com/NIRIXIANG/SPIRE-IRSTD     no license: research use only
set -e
V="$(cd "$(dirname "$0")" && pwd)/vendor"
raw() { mkdir -p "$(dirname "$3")"; curl -fsSL "https://raw.githubusercontent.com/$1/HEAD/$2" -o "$3"; }
blob() { mkdir -p "$(dirname "$3")"; curl -fsSL "https://github.com/$1/raw/HEAD/$2" -o "$3"; }

A=kuaileBenbi/ADGFNet
for f in model/__init__.py model/ADGFNet/__init__.py model/ADGFNet/ADGFNet.py; do
  raw $A ADGFNet/$f "$V/adgfnet/$f"
done
raw $A LICENSE "$V/adgfnet/LICENSE"
blob $A ADGFNet/checkpoints/IRSTD-1K/ADGFNetLite.pth.tar "$V/adgfnet/checkpoints/IRSTD-1K/ADGFNetLite.pth.tar"

S=NIRIXIANG/SPIRE-IRSTD
for f in model/__init__.py model/spire_net.py modules/ConditionalChannelWeighting.py modules/LA_OCCW.py; do
  raw $S $f "$V/spire/$f"
done
blob $S weights/SPIRE-SIRST4-512-epoch230-lr0.005.pth "$V/spire/weights/SPIRE-SIRST4-512-epoch230-lr0.005.pth"

echo "models in $V"
