"""Reproduce the bundled character dictionary from pinned Apache-2.0 TinyPinyin data."""
import base64
import concurrent.futures
import json
from pathlib import Path
import re
import urllib.request

ROOT = Path(__file__).resolve().parents[2]
REV = 'b65acaaff3553da583c71ee15dac8f7ded443219'
CACHE = ROOT / '.gradle/web-dev'
DEST = ROOT / 'port-probe/src/main/resources/webaccount'


def fetch(name):
    target = CACHE / name
    if target.exists():
        return target
    prefix = '' if name == 'LICENSE' else 'lib/src/main/java/com/github/promeg/pinyinhelper/'
    url = f'https://api.github.com/repos/promeG/TinyPinyin/contents/{prefix}{name}?ref={REV}'
    request = urllib.request.Request(url, headers={'User-Agent': 'GTNH-Web-Catalog'})
    with urllib.request.urlopen(request, timeout=20) as response:
        data = json.load(response)
    target.write_bytes(base64.b64decode(data['content']))
    return target


def numbers(text, name):
    array = re.search(r'\b' + name + r'\s*=.*?\{(.*?)\}', text, re.S).group(1)
    return [int(value, 0) & 255 for value in re.findall(r'(?<![A-Za-z])(?:-?0x[0-9a-fA-F]+|-?\d+)', array)]


def main():
    CACHE.mkdir(parents=True, exist_ok=True)
    names = ['PinyinData.java', 'PinyinCode1.java', 'PinyinCode2.java', 'PinyinCode3.java', 'LICENSE']
    with concurrent.futures.ThreadPoolExecutor(5) as pool:
        files = list(pool.map(fetch, names))
    table = re.findall(r'"([^"]*)"', re.search(r'PINYIN_TABLE\s*=.*?\{(.*?)\}', files[0].read_text(), re.S).group(1))
    readings = {'〇': 'ling'}
    at = 19968
    for path in files[1:4]:
        data = path.read_text()
        indexes, padding = numbers(data, 'PINYIN_CODE'), numbers(data, 'PINYIN_CODE_PADDING')
        for i, index in enumerate(indexes):
            value = index | (256 if padding[i // 8] & (1 << (i % 8)) else 0)
            if value:
                readings[chr(at + i)] = table[value].lower().replace('^', '')
        at += len(indexes)
    # Common ambiguous readings; adapters may register further readings without a network dependency.
    readings.update({'重': 'zhong,chong', '长': 'chang,zhang', '行': 'xing,hang', '乐': 'le,yue', '调': 'diao,tiao', '单': 'dan,shan,chan'})
    DEST.mkdir(parents=True, exist_ok=True)
    (DEST / 'pinyin.tsv').write_text('# TinyPinyin character data, Apache-2.0, commit ' + REV + '\n' + '\n'.join(f'{c}\t{p}' for c, p in sorted(readings.items())) + '\n', encoding='utf-8')
    (DEST / 'TinyPinyin-LICENSE.txt').write_bytes(files[-1].read_bytes())
    (DEST / 'TinyPinyin-NOTICE.txt').write_text('Character data derived from promeG/TinyPinyin, Apache-2.0.\nhttps://github.com/promeG/TinyPinyin/tree/' + REV + '\nConverted to UTF-8 TSV; additional ambiguous readings added.\n', encoding='utf-8')
    print('Generated', len(readings), 'character readings')


if __name__ == '__main__':
    main()
