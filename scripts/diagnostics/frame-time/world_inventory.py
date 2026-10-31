"""Read a disposable Minecraft 1.7.10 world without changing its NBT."""
import collections
import gzip
import io
import json
from pathlib import Path
import struct
import sys
import zlib


class NbtReader:
    def __init__(self, data):
        self.data = io.BytesIO(data)

    def number(self, fmt):
        return struct.unpack('>' + fmt, self.data.read(struct.calcsize(fmt)))[0]

    def string(self):
        return self.data.read(self.number('H')).decode('utf-8', errors='replace')

    def payload(self, kind):
        if kind in (1, 2, 3, 4, 5, 6):
            return self.number({1: 'b', 2: 'h', 3: 'i', 4: 'q', 5: 'f', 6: 'd'}[kind])
        if kind == 7:
            return self.data.read(self.number('i'))
        if kind == 8:
            return self.string()
        if kind == 9:
            item, count = self.number('B'), self.number('i')
            return [self.payload(item) for _ in range(count)]
        if kind == 10:
            result = {}
            while True:
                item = self.number('B')
                if item == 0:
                    return result
                name = self.string()
                result[name] = self.payload(item)
        if kind in (11, 12):
            count = self.number('i')
            fmt = 'i' if kind == 11 else 'q'
            return struct.unpack('>' + str(count) + fmt, self.data.read(count * (4 if kind == 11 else 8)))
        raise ValueError('Unknown NBT kind ' + str(kind))

    def root(self):
        kind = self.number('B')
        self.string()
        return self.payload(kind)


def load(path):
    return NbtReader(gzip.decompress(Path(path).read_bytes())).root()


def region_chunks(path):
    data = path.read_bytes()
    for slot in range(1024):
        location = int.from_bytes(data[slot * 4:slot * 4 + 4], 'big')
        offset = (location >> 8) * 4096
        if offset == 0:
            continue
        length = int.from_bytes(data[offset:offset + 4], 'big')
        compression = data[offset + 4]
        payload = data[offset + 5:offset + 4 + length]
        raw = gzip.decompress(payload) if compression == 1 else zlib.decompress(payload)
        yield NbtReader(raw).root()['Level']


def main():
    world = Path(sys.argv[1])
    output = Path(sys.argv[2])
    metadata = load(world / 'level.dat')['Data']
    players = []
    for p in sorted((world / 'playerdata').glob('*.dat')):
        nbt = load(p)
        players.append({'file': p.name, 'dim': nbt.get('Dimension'), 'pos': nbt.get('Pos'), 'rotation': nbt.get('Rotation')})
    tiles, entities, chunks, all_tiles = collections.Counter(), collections.Counter(), [], []
    for region in sorted((world / 'PERSONAL_DIM_181/region').glob('*.mca')):
        for c in region_chunks(region):
            tes = c.get('TileEntities', [])
            tiles.update(te.get('id', '?') for te in tes)
            entities.update(e.get('id', '?') for e in c.get('Entities', []))
            chunks.append({'x': c['xPos'], 'z': c['zPos'], 'tile_entities': len(tes)})
            for te in tes:
                all_tiles.append({k: te[k] for k in ('id', 'x', 'y', 'z', 'mID', 'mActive', 'mWorks', 'mStoredEnergy') if k in te})
    result = {'world_name': metadata.get('LevelName'), 'level_player': {k: metadata.get('Player', {}).get(k) for k in ('Dimension', 'Pos', 'Rotation')}, 'players': players, 'tiles': tiles.most_common(), 'entities': entities.most_common(), 'chunks': sorted(chunks, key=lambda x: x['tile_entities'], reverse=True), 'all_tiles': all_tiles}
    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_text(json.dumps(result, ensure_ascii=False, indent=2), encoding='utf-8')
    print(json.dumps({k: v for k, v in result.items() if k != 'all_tiles' and k != 'chunks'}, ensure_ascii=False))
    print('Densest chunks:', json.dumps(result['chunks'][:25]))
    print('Total chunks:', len(chunks), 'Total tile entities:', len(all_tiles))


if __name__ == '__main__':
    main()
