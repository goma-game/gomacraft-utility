# /// script
# requires-python = ">=3.11"
# dependencies = ["pillow==13.0.0", "imagequant==1.1.6"]
# ///
"""ふつうの絵文字(Unicode)の表と絵を、fabric 版の jar に同梱する形へ書き出す(#204)。

元は iamcal/emoji-data(表は MIT、絵は Twemoji の CC BY 4.0)。Emojiful と同じ元なので、名前と見え方が揃う。
日本語の名前と言い換えは Unicode CLDR の注釈(Unicode License v3)。

    uv run tools/unicode_emoji.py

書き出す先は fabric/src/main/resources/gomacraft_utility/unicode_emoji/:

- table.json: 分類(絵の 1 枚)ごとの [絵文字, 名前, …] の並び。並びの番号が、絵の中の場所(1 段 32 個)
- <分類>.png: 64 点四方の絵を並べた 1 枚(256 色)。使うときに、その分類だけを読む
- ja.json: 選び口に出す絵文字ごとの [絵文字, 日本語の名前, 言い換え, …](探すときと、絵に重ねたときに使う)
- NOTICE.txt: 出典とライセンス(手で書いたもの。この道具は触らない)

肌の色の違い(skin)と、肌の色だけの字(component)は、選び口には出さない(hidden)。
元は版と sha256 を、減色の道具は版を固定してある(同じ物を作り直せるように)。新しい Emoji の版の絵文字が要るときだけ、一緒に上げて打ち直す。
"""

import hashlib
import io
import json
import pathlib
import urllib.request
import xml.etree.ElementTree as ET

import imagequant
from PIL import Image

VERSION = "v16.0.0"
EMOJI_DATA = f"https://raw.githubusercontent.com/iamcal/emoji-data/{VERSION}/"
CLDR_VERSION = "release-49-1"
CLDR = f"https://raw.githubusercontent.com/unicode-org/cldr/{CLDR_VERSION}/common/"
SOURCES = {
    CLDR + "annotations/ja.xml": "74b6889ca7ad882b547e388a1e36a576ab4bdf00d12f59381eea286be44b15d3",
    CLDR + "annotationsDerived/ja.xml": "9e0c15fb0eeae7c7dd088cd082bcf55580a156a0e6b569f2ebc251b7b06c628f",
    EMOJI_DATA + "emoji.json": "1d602e65be88772bf8cc368ce16b855d719eeddbafe128d471b80203f494d29f",
    EMOJI_DATA + "sheets-clean/sheet_twitter_64_clean.png": "daa7711b29897de6bd811a4cfeae911d8d8baa7f7e25c97d9b64354ae425ff5c",
}
OUT = pathlib.Path(__file__).resolve().parents[1] / "fabric/src/main/resources/gomacraft_utility/unicode_emoji"
SIZE = 64
CELL = SIZE + 2  # 元の絵は 1 点ずつの余白を持つ
COLUMNS = 32
SHEETS = {
    "Smileys & Emotion": "smileys",
    "People & Body": "people",
    "Animals & Nature": "animals",
    "Food & Drink": "food",
    "Activities": "activities",
    "Travel & Places": "travel",
    "Objects": "objects",
    "Symbols": "symbols",
    "Flags": "flags",
    "Component": "component",
}
HIDDEN = {"component", "skin"}
# Emojiful が読み込むときに足す別名(元には無い)
ALIASES = {"face_with_symbols_on_mouth": ["swear"]}


def fetch(url: str) -> bytes:
    with urllib.request.urlopen(url, timeout=120) as response:
        data = response.read()
    if hashlib.sha256(data).hexdigest() != SOURCES[url]:
        raise SystemExit(f"元の sha256 が固定と違う: {url}")
    return data


def japanese() -> dict[str, list[str]]:
    """絵文字(U+FE0F を省いた形)→ [名前, 言い換え, …]。"""
    names: dict[str, str] = {}
    words: dict[str, list[str]] = {}
    for url in (CLDR + "annotations/ja.xml", CLDR + "annotationsDerived/ja.xml"):
        for node in ET.fromstring(fetch(url)).iter("annotation"):
            text = (node.text or "").strip()
            if node.get("type") == "tts":
                names[node.get("cp")] = text
            else:
                words[node.get("cp")] = [word.strip() for word in text.split("|")]
    return {
        cp: [name, *(word for word in words.get(cp, []) if word and word != name)] for cp, name in names.items()
    }


def one_per_line(rows: list) -> str:
    return ",\n".join(json.dumps(row, ensure_ascii=False) for row in rows)


def main() -> None:
    emojis = json.loads(fetch(EMOJI_DATA + "emoji.json"))
    source = Image.open(io.BytesIO(fetch(EMOJI_DATA + "sheets-clean/sheet_twitter_64_clean.png"))).convert("RGBA")
    sheets: dict[str, list[tuple[list[str], dict]]] = {key: [] for key in [*SHEETS.values(), "skin"]}
    seen: set[str] = set()
    for emoji in sorted(emojis, key=lambda e: e["sort_order"]):
        names = emoji["short_names"] + ALIASES.get(emoji["short_name"], [])
        if seen.intersection(names):
            raise SystemExit(f"名前が重なっている: {names}")
        seen.update(names)
        sheets[SHEETS[emoji["category"]]].append((names, emoji))
        # 肌の色の違いは、打つための名前を持たない(元の絵文字の名前を 1 つ目に置く)
        sheets["skin"] += [([emoji["short_name"]], v) for v in emoji.get("skin_variations", {}).values()]

    table = []
    for key, members in sheets.items():
        image = Image.new("RGBA", (COLUMNS * SIZE, -(-len(members) // COLUMNS) * SIZE))
        rows = []
        for i, (names, emoji) in enumerate(members):
            if not emoji["has_img_twitter"]:
                raise SystemExit(f"絵が無い: {names}")
            x, y = emoji["sheet_x"] * CELL + 1, emoji["sheet_y"] * CELL + 1
            image.paste(source.crop((x, y, x + SIZE, y + SIZE)), (i % COLUMNS * SIZE, i // COLUMNS * SIZE))
            rows.append(["".join(chr(int(c, 16)) for c in emoji["unified"].split("-")), *names])
        small = imagequant.quantize_pil_image(image, dithering_level=0.0, max_colors=256, min_quality=0, max_quality=100)
        small.save(OUT / f"{key}.png", "PNG", optimize=True)
        table.append({"sheet": key, "hidden": key in HIDDEN, "emojis": rows})
        print(f"{key}: {len(members)} 個 {(OUT / f'{key}.png').stat().st_size} byte")

    lines = []
    for sheet in table:
        rows = one_per_line(sheet["emojis"])
        lines.append(f'{{"sheet": "{sheet["sheet"]}", "hidden": {json.dumps(sheet["hidden"])}, "emojis": [\n{rows}\n]}}')
    text = "[\n" + ",\n".join(lines) + "\n]\n"
    assert json.loads(text) == table
    (OUT / "table.json").write_text(text, encoding="utf-8", newline="\n")

    annotations = japanese()
    shown = [row[0] for sheet in table if not sheet["hidden"] for row in sheet["emojis"]]
    named = [[emoji, *annotations[bare]] for emoji in shown if (bare := emoji.replace("\ufe0f", "")) in annotations]
    print(f"日本語の名前: {len(named)} / {len(shown)} 個")
    (OUT / "ja.json").write_text(f"[\n{one_per_line(named)}\n]\n", encoding="utf-8", newline="\n")


if __name__ == "__main__":
    main()
