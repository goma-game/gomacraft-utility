#!/usr/bin/env python3
"""公開のリポジトリに、持ち主の内部の情報が混ざっていないかを見る(build.yml の public-scan が呼ぶ)。

見るもの(規則の正は AGENTS.md「公開のリポジトリであること」):
  - 非公開のリポジトリ・org・箱・サーバの系統・ホストの名前。⚠ 名前の一覧をここに平文で書くと、一覧そのものが
    漏れになるので、語の塩付きの sha256 の頭だけを持つ(HASHES)。語は英数字と - _ の並びで、丸ごとと、- と _ で
    切った各部分の両方を照らす(`owner/repo#N` の owner と repo もここで拾う)。
  - 内部の番地の形(家の LAN・VPN の番地、VPN の名前の後ろ)と、プロファイルの共有の URL の形。
  - 運用の言い回し(PHRASES。平文で書くとこのファイル自身が当たるので、符号の位置の数で持つ)。
  ほかの Mod の出典の URL と、上流の公開のリポジトリの `owner/repo#N` は当たらない(名前で拾うので)。

⚠ 当たった語そのものは出さない(CI のログは誰でも読める。出すと、そこで漏れる)。出すのはファイル・行・規則の種類。

使い方:
  python3 check-public.py files              追跡しているファイル全部(中身とパス)
  python3 check-public.py text <file>...     与えた文(コミットのメッセージ・PR の題と本文)

語を足すとき(手元で):
  python3 -c "import hashlib;print(hashlib.sha256(('gomacraft-utility-public-scan:'+'<小文字の語>').encode()).hexdigest()[:32])"
  の出力を HASHES に足す(語は Issue・PR・コミットのメッセージにも書かない)。
"""
import hashlib
import re
import subprocess
import sys

SALT = "gomacraft-utility-public-scan:"
HASHES = {
    "5a7b61fd74d7d186c37101162121efde",
    "a5fd5e3f8299c7310ebc48b1c794494f",
    "87e8e08e3dd3ad591ea656aeb1bbb4e4",
    "be5aa5a09f7d78e5e6e9629f28eb974b",
    "750f79cebd9664161096a51dacefe704",
    "b61e066e93e584b5535fb4977ea6947a",
    "bacb8f4964317bb1882048c78be10f8a",
    "6409a994a2b6da056c169a879c38a3bc",
    "1f4dea445ed745a755539a260cc6e11d",
    "a4b5d3aa023ea12982f594eed79c50ef",
    "151b5246fa59c1fbd4cf20721b785b27",
    "c928c8dfc830be988b428867a3da6ade",
    "aaf85d297fd503f0fedab9be84238886",
    "c8527b829d36958be8560b5692956586",
    "1348c3d8880873a320beeebbbdcd6a2b",
}
SHAPES = [
    ("内部の番地", re.compile(r"(?<![\d.])(?:192\.168|10\.87)\.\d{1,3}\.\d{1,3}(?![\d])")),
    ("VPN の番地", re.compile(r"(?<![\d.])100\.(?:6[4-9]|[7-9]\d|1[01]\d|12[0-7])\.\d{1,3}\.\d{1,3}(?![\d])")),
    ("VPN の名前", re.compile(r"\.ts\.net\b", re.I)),
    ("プロファイルの共有の URL", re.compile(r"spark\.lucko\.me/", re.I)),
    # 番号だけの参照。このリポジトリの Issue は 4 桁に届いていないので、4〜5 桁は非公開の側の番号とみなす
    # (届いたら、この行の桁を上げる)。上流の Issue は owner/repo#N で書く(# の前に名前の字が付くので当たらない)。
    # 6 桁以上と、後ろに 16 進の字が続くものは色(#000000 など)とみなして通す。
    ("番号だけの Issue の参照", re.compile(r"(?<![\w/&])#\d{4,5}(?![0-9A-Za-z])")),
]
# 運用の言い回し(持ち主の決定を指す語・エージェントの役の名前)
PHRASES = ["".join(map(chr, cps)) for cps in (
    (0x30e6, 0x30fc, 0x30b6, 0x6c7a, 0x5b9a),
    (0x30aa, 0x30fc, 0x30b1, 0x30b9, 0x30c8, 0x30ec, 0x30fc, 0x30bf),
)]

# 作業場(非公開)と全部の作業リポジトリで同じ中身に揃えるファイル。ここだけで直せないので外す(扱いは作業場で決める)。
# ⚠ パスを丸ごと書く(glob にしない)。追跡から消えたら落とす(外す理由が無くなった印)。
EXEMPT = {".githooks/pre-push", ".claude/hooks/cloud-session-start.sh"}

TOKEN = re.compile(r"[A-Za-z0-9][A-Za-z0-9_-]*")


def digest(word):
    return hashlib.sha256((SALT + word).encode("utf-8")).hexdigest()[:32]


def scan(text):
    """(行, 規則の種類) の並び。当たった語は返さない。"""
    found = []
    for no, line in enumerate(text.splitlines(), 1):
        for m in TOKEN.finditer(line):
            word = m.group(0).lower()
            parts = {word, *re.split(r"[-_]", word)}
            if any(p and digest(p) in HASHES for p in parts):
                found.append((no, "非公開の名前"))
                break
        for kind, rx in SHAPES:
            if rx.search(line):
                found.append((no, kind))
        for ph in PHRASES:
            if ph in line:
                found.append((no, "運用の言い回し"))
    return found


def report(where, found):
    for no, kind in found:
        print(f"NG: {where}:{no}: {kind}(語は出さない。規則は AGENTS.md「公開のリポジトリであること」)")


def main(argv):
    if argv[:1] == ["files"] and len(argv) == 1:
        out = subprocess.run(["git", "ls-files", "-z"], check=True, capture_output=True).stdout
        paths = [p for p in out.decode("utf-8").split("\0") if p]
        if not paths:
            print("NG: 追跡しているファイルが 1 つも無い", file=sys.stderr)
            return 1
        bad = 0
        missing = EXEMPT - set(paths)
        if missing:
            print(f"NG: 外すと決めたファイルが追跡に無い(EXEMPT を直す): {sorted(missing)}")
            bad = 1
        checked = 0
        for path in paths:
            found = [(0, kind) for _, kind in scan(path)]
            if path not in EXEMPT:
                with open(path, "rb") as f:
                    data = f.read()
                if b"\0" not in data:
                    found += scan(data.decode("utf-8", errors="replace"))
                    checked += 1
            if found:
                report(path, found)
                bad = 1
        if checked == 0:
            print("NG: 中身を 1 つも読めていない", file=sys.stderr)
            return 1
        if not bad:
            print(f"OK: {checked} ファイル(外したもの {len(EXEMPT)})に内部の情報の形が無い")
        return bad
    if argv[:1] == ["text"] and len(argv) > 1:
        bad = 0
        for path in argv[1:]:
            with open(path, encoding="utf-8", errors="replace") as f:
                found = scan(f.read())
            if found:
                report(path, found)
                bad = 1
        if not bad:
            print(f"OK: {len(argv) - 1} 件の文に内部の情報の形が無い")
        return bad
    print(__doc__, file=sys.stderr)
    return 2


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
