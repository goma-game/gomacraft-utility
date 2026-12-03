"""素の Minecraft のブロックの状態の並び(状態の数の ID の割り振り)を、jar に同梱する小さな定義へ書き出す。

機能 vanilla_server_join が、NeoForge でないサーバ(素の数の ID で話す)とつないでいる間、手元の状態の通し番号を
この並びで組み直す(#161)。Mod が素のブロックに性質や値を足すと、手元の通し番号が素とずれるため。

元にするのは、素の版の data generator の報告(reports/blocks.json)。作り方:

    # 素の版のサーバの jar(公式の配布物)を手元に置いて、使い捨ての置き場で
    java -DbundlerMainClass=net.minecraft.data.Main -jar server.jar --reports --output out
    python tools/vanilla_block_states.py out/reports/blocks.json \
        src/main/resources/gomacraft_utility/vanilla_server_join/block_states_1.21.1.txt

書き出す形(1 行に 1 つのブロック、素の数の ID の順):

    <ブロックの名前(minecraft: を除く)> [<性質>=<値>,<値>,... ...]

性質は名前の順(素の StateDefinition の並び)で、先の性質ほど上の桁(最後の性質が最も速く回る)。値は素の
getPossibleValues の順。この並びの直積の順が、そのブロックの状態の数の ID の順になる。書き出す前に、報告の数の ID が
この規則と全部一致することを確かめ、合わなければ書かずに止める。
"""

import itertools
import json
import sys


def main(src, dst):
    with open(src, encoding="utf-8") as f:
        blocks = json.load(f)
    rows = sorted(blocks.items(), key=lambda kv: min(s["id"] for s in kv[1]["states"]))
    lines = []
    next_id = 0
    for name, block in rows:
        if not name.startswith("minecraft:"):
            raise SystemExit(f"素の名前空間でない: {name}")
        props = block.get("properties", {})
        keys = sorted(props)
        states = sorted(block["states"], key=lambda s: s["id"])
        if [s["id"] for s in states] != list(range(next_id, next_id + len(states))):
            raise SystemExit(f"数の ID が続いていない: {name} は {states[0]['id']} から(期待 {next_id} から {len(states)} 個続く)")
        expected = list(itertools.product(*[props[k] for k in keys])) if keys else [()]
        got = [tuple(s.get("properties", {}).get(k) for k in keys) for s in states]
        if expected != got:
            raise SystemExit(f"状態の並びが規則と合わない: {name}")
        next_id += len(states)
        for k in keys:
            for v in props[k]:
                if not v or any(c in v for c in " =,"):
                    raise SystemExit(f"書けない値: {name} {k}={v}")
        parts = [name[len("minecraft:"):]] + [f"{k}={','.join(props[k])}" for k in keys]
        lines.append(" ".join(parts))
    header = [
        "# 素の Minecraft のブロックの状態の並び。tools/vanilla_block_states.py が data generator の報告から書き出す(手で直さない)。",
        f"# states {next_id}",
    ]
    with open(dst, "w", encoding="utf-8", newline="\n") as f:
        f.write("\n".join(header + lines) + "\n")
    print(f"blocks {len(lines)} states {next_id} -> {dst}")


if __name__ == "__main__":
    if len(sys.argv) != 3:
        raise SystemExit("使い方: python tools/vanilla_block_states.py <reports/blocks.json> <出力>")
    main(sys.argv[1], sys.argv[2])
