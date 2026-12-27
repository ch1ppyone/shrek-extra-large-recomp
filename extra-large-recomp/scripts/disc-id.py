"""Select build inputs. extract_dol.py verifies the executable before recompilation."""
from pathlib import Path
import sys

sys.path.insert(0, str(Path(__file__).resolve().parents[2] / "tools/gcn-recomp/recomp"))
from dol import DiscImage

image = DiscImage(sys.argv[1])
with image.f:
    disc = image.read(0, 6)
if disc not in (b"GS9E6S", b"GS9P6S"):
    sys.exit("Expected a Shrek Extra Large USA or Europe ISO/CISO.")
print(disc.decode("ascii"))
