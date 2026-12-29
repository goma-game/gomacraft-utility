#!/usr/bin/env python3
"""ワールドの保存(region の .mca)から、ブロックの数を高さごとに数える。標準ライブラリだけで動き、読むだけ。

使い方: python count-ores.py <region のフォルダ> [--match <正規表現>] [--top <件数>] [--detail <ブロックの id>]
        python count-ores.py <region のフォルダ> --compare <ore_survey の記録> --dimension <ディメンション>

- 数えるのは、生成が済んだ chunk(Status が minecraft:full)だけ。
- 出すのは、ブロックごとの 1 chunk あたりの数と、一番多い高さ・出た高さの範囲。--detail は 8 段ごとの表。
- --compare は、機能 ore_survey の記録と、同じチャンクだけを比べる(違えば rc 1。手順は docs/ore-survey.md)。
- 人が掘った・置いた分も入る。比べるときは、作ったばかりの、誰も掘っていないワールドで数える。
"""
import argparse
import collections
import gzip
import json
import os
import re
import struct
import sys
import zlib


class Reader:
    """NBT を読む(要る欄だけでなく全部を読む。型は値に落とす)。"""

    def __init__(self, data):
        self.d = data
        self.p = 0

    def take(self, fmt, size):
        v = struct.unpack_from(fmt, self.d, self.p)[0]
        self.p += size
        return v

    def text(self):
        n = self.take('>H', 2)
        s = self.d[self.p:self.p + n].decode('utf-8', 'replace')
        self.p += n
        return s

    def array(self, code, size):
        n = self.take('>i', 4)
        v = struct.unpack_from('>%d%s' % (n, code), self.d, self.p)
        self.p += n * size
        return v

    def value(self, t):
        if t == 1:
            return self.take('>b', 1)
        if t == 2:
            return self.take('>h', 2)
        if t == 3:
            return self.take('>i', 4)
        if t == 4:
            return self.take('>q', 8)
        if t == 5:
            return self.take('>f', 4)
        if t == 6:
            return self.take('>d', 8)
        if t == 7:
            return self.array('b', 1)
        if t == 8:
            return self.text()
        if t == 9:
            et = self.take('>b', 1)
            return [self.value(et) for _ in range(self.take('>i', 4))]
        if t == 10:
            out = {}
            while True:
                et = self.take('>b', 1)
                if et == 0:
                    return out
                name = self.text()
                out[name] = self.value(et)
        if t == 11:
            return self.array('i', 4)
        if t == 12:
            return self.array('Q', 8)
        raise ValueError('知らない NBT の型: %d' % t)

    def root(self):
        t = self.take('>b', 1)
        self.text()
        return self.value(t)


def chunks(path):
    with open(path, 'rb') as f:
        data = f.read()
    for i in range(1024 if len(data) >= 8192 else 0):
        loc = struct.unpack_from('>I', data, i * 4)[0]
        if not loc:
            continue
        at = (loc >> 8) * 4096
        if at + 5 > len(data):
            continue
        size, kind = struct.unpack_from('>IB', data, at)
        body = data[at + 5:at + 4 + size]
        if kind == 1:
            body = gzip.decompress(body)
        elif kind == 2:
            body = zlib.decompress(body)
        elif kind != 3:
            raise ValueError('%s: 読めない圧縮の種類 %d(server.properties の region-file-compression を確かめる)' % (path, kind))
        yield Reader(body).root()


def tally(chunk, match, counts):
    for sec in chunk.get('sections', []):
        states = sec.get('block_states')
        if not states:
            continue
        palette = [e['Name'] for e in states['palette']]
        wanted = {i for i, n in enumerate(palette) if match.search(n)}
        if not wanted:
            continue
        base = sec['Y'] * 16
        longs = states.get('data')
        if longs is None:
            for y in range(16):
                counts[palette[0]][base + y] += 256
            continue
        bits = max(4, (len(palette) - 1).bit_length())
        per = 64 // bits
        mask = (1 << bits) - 1
        at = 0
        for word in longs:
            for _ in range(min(per, 4096 - at)):
                v = word & mask
                if v in wanted:
                    counts[palette[v]][base + (at >> 8)] += 1
                word >>= bits
                at += 1


def compare(region, record, dimension):
    """記録が数えたチャンクだけを数え、8 段ごとの数が全部同じかを見る。"""
    with open(record, encoding='utf-8') as f:
        data = json.load(f)
    if data.get('format') != 2:
        sys.exit('知らない形の記録: format=%s' % data.get('format'))
    dims = data['dimensions']
    if dimension not in dims:
        sys.exit('記録に無いディメンション: %s(在るもの: %s)' % (dimension, ', '.join(dims)))
    d = dims[dimension]
    # チャンクの場所は、下の 32 bit が x・上の 32 bit が z(どちらも符号つき)
    seen = {struct.unpack('<ii', struct.pack('<q', v)) for v in d['seen']}
    if len(seen) != d['chunks']:
        sys.exit('場所の記録を捨てた後なので比べられない(チャンク %s・場所 %d)' % (d['chunks'], len(seen)))
    # 記録に在るブロックと、鉱石らしい名前のブロック(記録から漏れたものを見つける)
    names = re.compile('^(?:%s)$|_ore$' % '|'.join(map(re.escape, d['ores'])))
    counts = collections.defaultdict(collections.Counter)
    found = full = 0
    for n in sorted(os.listdir(region)):
        if n.endswith('.mca'):
            for c in chunks(os.path.join(region, n)):
                if c.get('Status') != 'minecraft:full':
                    continue
                full += 1
                if (c.get('xPos'), c.get('zPos')) in seen:
                    found += 1
                    tally(c, names, counts)
    print('記録のチャンク %d・保存に在ったもの %d(保存の生成済みは全部で %d)' % (len(seen), found, full))
    bad = found != len(seen)
    for name in sorted(set(counts) | set(d['ores'])):
        saved = collections.Counter()
        for y, v in counts.get(name, {}).items():
            saved[y // 8] += v
        mine = {int(k): v for k, v in d['ores'].get(name, {}).items()}
        if name not in d['ores']:
            print('⚠ 記録に無い(c:ores と c:ores/<種類> のタグが無いブロックなら正しい): %s %d 個' % (name, sum(saved.values())))
        elif any(saved.get(b, 0) != mine.get(b, 0) for b in set(saved) | set(mine)):
            bad = True
            print('NG: %s 記録 %s / 保存 %s' % (name, dict(sorted(mine.items())), dict(sorted(saved.items()))))
    if bad:
        sys.exit(1)
    print('OK: 全部の段が一致した')


def main():
    ap = argparse.ArgumentParser(description=__doc__.split('\n')[0])
    ap.add_argument('region')
    ap.add_argument('--match', default=r'_ore$|^minecraft:raw_\w+_block$|ancient_debris')
    ap.add_argument('--top', type=int, default=60)
    ap.add_argument('--detail', action='append', default=[])
    ap.add_argument('--compare')
    ap.add_argument('--dimension', default='minecraft:overworld')
    a = ap.parse_args()
    if a.compare:
        compare(a.region, a.compare, a.dimension)
        return
    match = re.compile(a.match)
    counts = collections.defaultdict(collections.Counter)
    total = 0
    names = [n for n in sorted(os.listdir(a.region)) if n.endswith('.mca')]
    for n in names:
        for c in chunks(os.path.join(a.region, n)):
            if c.get('Status') != 'minecraft:full':
                continue
            total += 1
            tally(c, match, counts)
    print('chunk(生成済み): %d' % total)
    if not total:
        sys.exit('数えられる chunk が無い')
    for name, ys in sorted(counts.items(), key=lambda x: -sum(x[1].values()))[:a.top]:
        s = sum(ys.values())
        print('%-52s %9.3f /chunk  最多 Y %4d  範囲 %d..%d' % (name, s / total, max(ys, key=ys.get), min(ys), max(ys)))
    for name in a.detail:
        ys = counts.get(name, {})
        print('--- %s(8 段ごと、1 chunk あたり)' % name)
        rows = collections.Counter()
        for y, v in ys.items():
            rows[y // 8 * 8] += v
        for y in sorted(rows, reverse=True):
            print('%5d..%-5d %8.3f' % (y, y + 7, rows[y] / total))


if __name__ == '__main__':
    main()
