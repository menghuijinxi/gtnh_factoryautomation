"""Derive dye colors and online animation from the saved gptimage artwork.

Requires Pillow. This does not call an image API; only prompt.txt + source.png
in art/network-access-point are needed to reproduce the shipped textures.
"""

import argparse
import colorsys
import json
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont, ImageOps


ROOT = Path(__file__).resolve().parents[2]
# mediumVariant / whiteVariant from the pinned AE2 rv3-beta-1073-GTNH AEColor.
# Transparent uses this artwork's turquoise instead of the cable's fluix purple.
COLORS = {
    "white": (0xDBDBDB, 0xFAFAFA),
    "orange": (0xFAAE44, 0xF4DEC3),
    "magenta": (0xB82AB8, 0xC598C8),
    "lightblue": (0x82ACE7, 0xD8F6FF),
    "yellow": (0xF8FF4A, 0xFFFFE8),
    "lime": (0xBBFF51, 0xE7F7D7),
    "pink": (0xF8B5D7, 0xF7DEEB),
    "gray": (0xA0A0A0, 0xC9C9C9),
    "lightgray": (0xCDCDCD, 0xEFEFEF),
    "cyan": (0x51AAC6, 0xAEDDF4),
    "purple": (0xA453CE, 0xC7A3CC),
    "blue": (0x514AFF, 0xDDE6FF),
    "brown": (0xB7967F, 0xE0D2C8),
    "green": (0x60E32E, 0xE3F2E3),
    "red": (0xFF003C, 0xFFE6ED),
    "black": (0x565656, 0x848484),
    "transparent": (0x1CDFEB, 0xADFFFF),
}
PHASES = (0.70, 0.86, 1.0, 0.86)


def rgb(value):
    return tuple((value >> shift) & 255 for shift in (16, 8, 0))


def lamp_kind(pixel):
    red, green, blue = pixel
    hue, saturation, value = colorsys.rgb_to_hsv(red / 255, green / 255, blue / 255)
    if 0.25 <= hue <= 0.59 and saturation > 0.30 and value > 0.28 and green > red + 18:
        return 1
    # The fluix transmitter core also dims offline; keep its original purple hue.
    if 0.69 <= hue <= 0.89 and saturation > 0.025 and value > 0.35:
        return 2
    return 0


def frame(base, palette, phase):
    medium, light = map(rgb, palette)
    result = base.copy()
    data = []
    for pixel in base.get_flattened_data():
        kind = lamp_kind(pixel)
        if not kind:
            data.append(pixel)
            continue
        value = max(pixel) / 255
        highlight = min(1, max(0, (value - 0.38) / 0.62)) * 0.70
        target = pixel if kind == 2 else tuple(
            medium[i] * (1 - highlight) + light[i] * highlight for i in range(3)
        )
        brightness = phase if kind == 2 else max(0.30, value) * phase
        data.append(tuple(min(255, round(component * brightness)) for component in target))
    result.putdata(data)
    return result


def preview(images, output):
    output.parent.mkdir(parents=True, exist_ok=True)
    canvas = Image.new("RGB", (1032, 390), "#111c24")
    draw = ImageDraw.Draw(canvas)
    font_path = Path("C:/Windows/Fonts/consola.ttf")
    font = ImageFont.truetype(str(font_path), 24) if font_path.exists() else ImageFont.load_default()
    for index, (name, tile) in enumerate(images):
        x = 16 + index * 344
        draw.text((x, 12), name, fill="#c9f3f3", font=font)
        canvas.paste(tile.resize((320, 320), Image.Resampling.NEAREST), (x, 54))
    canvas.save(output)


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--source", type=Path, default=ROOT / "art/network-access-point/source.png")
    cli.add_argument("--out-dir", type=Path,
                     default=ROOT / "src/main/resources/assets/factoryautomation/textures/blocks/network_access_point")
    cli.add_argument("--preview", type=Path, default=ROOT / "build/art/network-access-point/state-preview.png")
    args = cli.parse_args()
    source = Image.open(args.source).convert("RGB")
    if source.width != source.height:
        raise ValueError("Source artwork must be square")
    # Generated images have an unreliable one-percent rim outside the metal housing.
    rim = round(source.width * 0.012)
    source = source.crop((rim, rim, source.width - rim, source.height - rim))
    base = ImageOps.posterize(source.resize((64, 64), Image.Resampling.BOX), 5)
    if sum(lamp_kind(pixel) == 1 for pixel in base.get_flattened_data()) < 30:
        raise ValueError("Source has too few recognizable colored status lights")
    args.out_dir.mkdir(parents=True, exist_ok=True)
    animation = json.dumps({"animation": {"frametime": 8, "frames": [0, 1, 2, 3]}}, indent=2) + "\n"
    for name, palette in COLORS.items():
        off = frame(base, palette, 0.18)
        off.save(args.out_dir / f"off_{name}.png", optimize=True)
        frames = [frame(base, palette, phase) for phase in PHASES]
        strip = Image.new("RGB", (64, 256))
        for index, tile in enumerate(frames):
            strip.paste(tile, (0, index * 64))
        strip.save(args.out_dir / f"on_{name}.png", optimize=True)
        (args.out_dir / f"on_{name}.png.mcmeta").write_text(animation, encoding="utf-8")
    preview([
        ("OFFLINE", frame(base, COLORS["transparent"], 0.18)),
        ("ONLINE", frame(base, COLORS["transparent"], 1.0)),
        ("DYED ORANGE", frame(base, COLORS["orange"], 1.0)),
    ], args.preview)
    print(f"Wrote {len(COLORS)} offline tiles and {len(COLORS)} animated online tiles to {args.out_dir}")


if __name__ == "__main__":
    main()
