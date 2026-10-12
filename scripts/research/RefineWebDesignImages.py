"""Correct a few text artifacts in API-generated design references; no network/API calls."""

import shutil
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[2]
OUTPUT = ROOT / 'output/imagegen/ae-web-v2'
RAW = ROOT / '.gradle/imagegen-raw/ae-web-v2'
REGULAR = 'C:/Windows/Fonts/msyh.ttc'
BOLD = 'C:/Windows/Fonts/msyhbd.ttc'


def begin(name):
    RAW.mkdir(parents=True, exist_ok=True)
    source = RAW / f'{name}.png'
    if not source.exists():
        shutil.copy2(OUTPUT / f'{name}.png', source)
    return Image.open(source).convert('RGB')


def patch_label(image, box, text, size=15, bold=False, align='center', fill=(30, 45, 56)):
    left, top, right, bottom = box
    background = image.getpixel((left + 1, top + 1))
    draw = ImageDraw.Draw(image)
    draw.rectangle(box, fill=background)
    font = ImageFont.truetype(BOLD if bold else REGULAR, size)
    center = ((left + right) / 2, (top + bottom) / 2)
    if align == 'left':
        draw.text((left + 3, center[1]), text, font=font, fill=fill, anchor='lm')
    else:
        draw.text(center, text, font=font, fill=fill, anchor='mm')


def main():
    image = begin('crafting')
    # The generation duplicated the status column. Keep the actual row alignment
    # and replace only the header with the intended seven column labels.
    draw = ImageDraw.Draw(image)
    draw.rectangle((585, 674, 1141, 705), fill=(246, 248, 249))
    font = ImageFont.truetype(BOLD, 14)
    for x, text in [(642, '物品'), (747, '状态'), (824, '库存'), (883, '待加工'),
                    (945, '正在加工'), (1025, '缺料'), (1098, '合成链')]:
        draw.text((x, 690), text, font=font, fill=(33, 44, 52), anchor='mm')
    image.save(OUTPUT / 'crafting.png')

    image = begin('chain')
    # Keep topology and icons; make example quantities consistent with the task
    # title and ensure tin is labelled tin in both its card and ingredient list.
    patch_label(image, (298, 423, 349, 447), '×48', 13)
    patch_label(image, (294, 472, 349, 497), '×48', 13)
    patch_label(image, (294, 644, 349, 670), '×16', 13)
    patch_label(image, (1309, 714, 1410, 744), '锡粉 ×1', 18, True, 'left')
    # The generated product card had an incorrect quantity beside its title.
    # Reflow its text into separate lines rather than add another duplicate.
    draw = ImageDraw.Draw(image)
    draw.rectangle((1060, 574, 1162, 639), fill=(248, 249, 250))
    draw.text((1111, 587), '青铜齿轮', font=ImageFont.truetype(BOLD, 15),
              fill=(30, 45, 56), anchor='mm')
    draw.text((1111, 611), '×16', font=ImageFont.truetype(REGULAR, 15),
              fill=(30, 45, 56), anchor='mm')
    draw.text((1111, 631), '本次任务产物', font=ImageFont.truetype(REGULAR, 11),
              fill=(101, 116, 127), anchor='mm')
    image.save(OUTPUT / 'chain.png')
    print('Corrected crafting header and chain example text; raw generations preserved in .gradle.')


if __name__ == '__main__':
    main()
