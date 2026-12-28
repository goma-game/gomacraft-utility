#!/usr/bin/env python3
"""公開のリポジトリに、持ち主の内部の情報の形が混ざっていないかを見る(public-scan.yml が呼ぶ)。

見るもの(規則の正は AGENTS.md「公開のリポジトリであること」)。どれも「形」で拾う:
  - 内部の番地(家の LAN・VPN の番地、VPN の名前の後ろ)と、プロファイルの共有の URL。
  - 番号だけの 4〜5 桁の Issue の参照(このリポジトリの Issue はまだ 4 桁に届いていない)。
  - ほかのリポジトリの Issue・PR の参照(`owner/repo#N` と GitHub の issues・pull の URL)。通すのはこのリポジトリと、
    出典として書いてよい上流の公開のリポジトリ(ALLOWED_REPOS。公開の名前なので並べてよい)だけ。足すときは、
    公開のリポジトリであることを確かめてから足す。
  - 運用の言い回し(PHRASES。平文で書くとこのファイル自身が当たるので、符号の位置の数で持つ)。

⚠ 非公開の名前は、このリポジトリでは見ない(一覧を置くと、ハッシュにしても、それ自体が漏れになる)。
  持ち主の作業場の側で、push の前に照らす。

⚠ 当たった語もパスも出さない(CI のログは誰でも読める)。出すのは、中身の当たりはファイル・行・規則の種類、
  パスの当たりは数だけ。

使い方:
  python3 check-public.py files              追跡しているファイル全部(中身とパス)
  python3 check-public.py text <file>...     与えた文(コミットのメッセージ・PR の題と本文・枝の名前)
"""
import os
import re
import subprocess
import sys

SELF = "goma-game/gomacraft-utility"
# 出典として書いてよい上流の公開のリポジトリ(小文字)
ALLOWED_REPOS = {
    SELF,
    "omeranha/mekaweapons",  # Meka-Gun の専用サーバの直しの出典
    "gradle/gradle",  # Gradle の wrapper(gradlew)の中のコメント
    "renovatebot/renovate",  # Renovate が、自分の PR の本文に自分のお知らせへのリンクを載せる
    "refinedmods/refinedstorage-emi-integration",  # rs_emi_hover_fix が回り道をする上流の不具合と、写した変換の出典
}

SHAPES = [
    ("内部の番地", re.compile(r"(?<![\d.])(?:192\.168|10\.87)\.\d{1,3}\.\d{1,3}(?![\d])")),
    ("VPN の番地", re.compile(r"(?<![\d.])100\.(?:6[4-9]|[7-9]\d|1[01]\d|12[0-7])\.\d{1,3}\.\d{1,3}(?![\d])")),
    ("VPN の名前", re.compile(r"\.ts\.net\b", re.I)),
    ("プロファイルの共有の URL", re.compile(r"spark\.lucko\.me/", re.I)),
    # 番号だけの参照。4〜5 桁は非公開の側の番号とみなす(このリポジトリの Issue が届いたら、桁を上げる)。
    # ⚠ 前読みは ASCII の字だけを数える(\w は漢字・かなも含み、漢字のすぐ後ろに # と番号を書いた形を通してしまう)。
    # 上流の owner/repo#N は # の前に名前の字が付くので当たらない(そちらは下の REFS で見る)。
    # 6 桁以上と、後ろに英数字が続くものは色(#000000 など)とみなして通す。
    ("番号だけの Issue の参照", re.compile(r"(?<![A-Za-z0-9_/&])#\d{4,5}(?![0-9A-Za-z])")),
]
REFS = [
    re.compile(r"(?<![A-Za-z0-9_.-])([A-Za-z0-9][A-Za-z0-9-]*/[A-Za-z0-9_.-]+)#\d+"),
    re.compile(r"github\.com/([A-Za-z0-9][A-Za-z0-9-]*/[A-Za-z0-9_.-]+)/(?:issues|pull|discussions)/\d+", re.I),
]
# 運用の言い回し(持ち主の決定を指す語・エージェントの役の名前)
PHRASES = ["".join(map(chr, cps)) for cps in (
    (0x30e6, 0x30fc, 0x30b6, 0x6c7a, 0x5b9a),
    (0x30aa, 0x30fc, 0x30b1, 0x30b9, 0x30c8, 0x30ec, 0x30fc, 0x30bf),
)]

# 作業場(非公開)と全部の作業リポジトリで同じ中身に揃えるファイル。ここだけで直せないので外す(扱いは作業場で決める)。
# ⚠ パスを丸ごと書く(glob にしない)。追跡から消えたら落とす(外す理由が無くなった印)。
EXEMPT = {".githooks/pre-push", ".claude/hooks/cloud-session-start.sh"}


def scan(text):
    """(行, 規則の種類) の並び。当たった語は返さない。"""
    found = []
    for no, line in enumerate(text.splitlines(), 1):
        for kind, rx in SHAPES:
            if rx.search(line):
                found.append((no, kind))
        for rx in REFS:
            if any(m.group(1).lower() not in ALLOWED_REPOS for m in rx.finditer(line)):
                found.append((no, "ほかのリポジトリの参照"))
                break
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
        if EXEMPT - set(paths):
            print(f"NG: 外すと決めたファイルのうち {len(EXEMPT - set(paths))} 件が追跡に無い(EXEMPT を直す)")
            bad = 1
        checked = 0
        bad_paths = 0
        show = os.environ.get("CHECK_PUBLIC_SHOW_PATHS") == "1"  # 手元で探すときだけ(CI では付けない)
        for path in paths:
            if scan(path):
                bad_paths += 1
                if show:
                    print(f"NG(手元だけ): パス {path}")
            if path in EXEMPT:
                continue
            with open(path, "rb") as f:
                data = f.read()
            if b"\0" in data:
                continue
            checked += 1
            found = scan(data.decode("utf-8", errors="replace"))
            if found:
                report(path, found)
                bad = 1
        if bad_paths:
            # パスそのものに当たったときは、どのパスかを出さない(出すと、そこで漏れる)
            print(f"NG: ファイルのパス {bad_paths} 件に内部の情報の形がある(どれかは、手元で CHECK_PUBLIC_SHOW_PATHS=1 を付けて回す)")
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
