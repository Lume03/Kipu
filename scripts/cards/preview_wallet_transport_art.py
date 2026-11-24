#!/usr/bin/env python3
"""Renderiza SVG y referencias descargadas en un directorio temporal."""

import argparse
import io
import tempfile
from pathlib import Path

import resvg_py
from PIL import Image, ImageDraw, ImageFont

from gen_bcp_visa_qore import DESIGN_DIR


REFERENCES = {
    "astropay": ("astropay.webp", (0, 0, 1, 1)),
    "astropay-global": ("astropay-hero.webp", (0, 0, 1, 1)),
    "lemon": ("lemon-launch.jpg", (0.66, 0.25, 0.86, 0.73)),
    "linea1": ("linea1.png", (0.06, 0.16, 0.94, 0.80)),
    "metropolitano": ("limapass-metropolitano.jpg", (0.36, 0.13, 0.77, 0.56)),
    "lima-pass": ("limapass-metropolitano.jpg", (0.39, 0.52, 0.77, 1)),
    "tit": ("tit-general.jpg", (0.35, 0.22, 0.73, 0.67)),
}


def paste_fit(canvas, image, left, top):
    image = image.convert("RGBA")
    image.thumbnail((426, 264), Image.Resampling.LANCZOS)
    canvas.paste(image, (left + (426 - image.width) // 2, top + (264 - image.height) // 2), image)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--out", type=Path, default=Path(tempfile.gettempdir()) / "kipu-w2-card-art")
    out = parser.parse_args().out
    previews = out / "previews"
    previews.mkdir(parents=True, exist_ok=True)
    sheet = Image.new("RGB", (1350, 308 * len(REFERENCES) + 50), "#E9EEF4")
    draw = ImageDraw.Draw(sheet)
    font = ImageFont.load_default(size=18)
    columns = (12, 462, 912)
    for x, label in zip(columns, ("Referencia pública", "Anverso vectorial", "Reverso ilustrado")):
        draw.text((x + 10, 12), label, font=font, fill="#123047")
    for row, (key, (reference, crop)) in enumerate(REFERENCES.items()):
        y = 55 + row * 308
        draw.text((columns[0] + 10, y), key, font=font, fill="#123047")
        reference_path = out / reference
        if reference_path.exists():
            with Image.open(reference_path) as img:
                l, t, r, b = crop
                paste_fit(sheet, img.crop((int(l * img.width), int(t * img.height), int(r * img.width), int(b * img.height))), columns[0], y + 29)
        for col, side in enumerate(("front", "back"), 1):
            svg = Path(DESIGN_DIR) / key / (side + ".svg")
            png = resvg_py.svg_to_bytes(svg_path=str(svg), width=850)
            (previews / f"{key}-{side}.png").write_bytes(png)
            paste_fit(sheet, Image.open(io.BytesIO(png)), columns[col], y + 29)
    sheet.save(out / "comparison.png")
    print(out / "comparison.png")


if __name__ == "__main__":
    main()
