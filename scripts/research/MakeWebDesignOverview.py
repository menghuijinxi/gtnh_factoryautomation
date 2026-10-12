"""Build a contact sheet from the seven generated web references, without API calls."""

from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[2]
OUTPUT = ROOT / 'output/imagegen/ae-web-v2'
PAGES = [
    ('login', '01  登录'),
    ('inventory', '02  AE 网络库存'),
    ('interfaces', '03  接口终端'),
    ('patterns', '04  样板终端'),
    ('expanded', '05  增广样板终端'),
    ('crafting', '06  合成进度'),
    ('chain', '07  合成链查看器'),
]


def main():
    width, margin, gap, header, cell_width, cell_height = 1440, 24, 24, 112, 684, 510
    canvas = Image.new('RGB', (width, header + 4 * cell_height + 3 * gap + margin), '#eef2f4')
    draw = ImageDraw.Draw(canvas)
    bold = ImageFont.truetype('C:/Windows/Fonts/msyhbd.ttc', 24)
    regular = ImageFont.truetype('C:/Windows/Fonts/msyh.ttc', 18)
    draw.rectangle((0, 0, width, 88), fill='#202a32')
    draw.text((margin, 16), 'GTNH 工厂控制台 · 七页设计参考', font=bold, fill='white')
    draw.text((margin, 52), '生图参考，示例物品和配方以实际服务端数据为准', font=regular, fill='#b6c6cc')
    for index, (name, title) in enumerate(PAGES):
        x = margin + (index % 2) * (cell_width + gap)
        y = header + (index // 2) * (cell_height + gap)
        draw.rounded_rectangle((x, y, x + cell_width, y + cell_height), radius=10, fill='white', outline='#ced8dd')
        draw.text((x + 16, y + 14), title, font=bold, fill='#20323d')
        with Image.open(OUTPUT / f'{name}.png') as image:
            image = image.convert('RGB').resize((cell_width - 16, (cell_width - 16) * 2 // 3), Image.Resampling.LANCZOS)
            canvas.paste(image, (x + 8, y + 56))
    x, y = margin + cell_width + gap, header + 3 * (cell_height + gap)
    draw.rounded_rectangle((x, y, x + cell_width, y + cell_height), radius=10, fill='#e1eeee')
    draw.text((x + 28, y + 30), '本轮新增交互', font=bold, fill='#087f85')
    for offset, label in enumerate([
        '搜索合成任务、产物和任务材料',
        '未完成任务和材料默认排在前面',
        '点击材料进入独立的合成链页面',
        '查看上游原材料与下游产品',
        '区分本次实际方案和当前可用配方',
        '返回进度页保留搜索和选中状态',
    ]):
        draw.text((x + 28, y + 94 + offset * 52), label, font=regular, fill='#29414e')
    canvas.save(OUTPUT / 'overview.png')
    print('Created seven-page overview.png')


if __name__ == '__main__':
    main()
