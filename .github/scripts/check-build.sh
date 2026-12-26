#!/bin/sh
# build の後に、配る jar と起動の自己検査のログを確かめる(CI と release の両方が呼ぶ)。
#
# 1. jar: build/libs に jar がちょうど 1 つ在り、名前が gomacraft_utility-<mod_version>.jar で、Mod の宣言を持ち、
#    自己検査のコード(selftest の source set)を含まない。許諾の文と、LGPL の部分のソースを過不足なく持つ。
#    ⚠ 名前は 配布側との約束(サーバの mods/ のファイル名と、起動の検証の「入っているか」の判定がこの名前で読む)。
# 2. 自己検査のログ(gradlew runGameTestServer の後): 機能ごとの状態の行が在り、全部の行が約束の文法に合い、想定外の FAILED が無く、
#    わざと壊した機能(当て先のメソッドが無い・@At が合わない・当て先のクラスが無い)が、⚠ 最初の 1 行で
#    全部 FAILED になっている(= 壊れた mixin がその機能だけを止め、起動は続いた。遅れて読まれるクラスの
#    当て損ねも、起動時の 1 行に間に合った)。
#    文法の正は src/main/java/gomacraft/utility/feature/StatusLine.java(配布側の起動の検証も同じ形を読む)。
#
# 使い方: sh .github/scripts/check-build.sh jar
#         sh .github/scripts/check-build.sh selftest <latest.log>
set -eu

case "${1:-}" in
  jar)
    version=$(sed -n 's/^mod_version=//p' gradle.properties)
    [ -n "$version" ] || { echo "NG: gradle.properties に mod_version が無い" >&2; exit 1; }
    set -- build/libs/*.jar
    [ "$#" -eq 1 ] && [ -f "$1" ] || { echo "NG: build/libs の jar が 1 つでない: $*" >&2; exit 1; }
    jar=$1
    [ "$jar" = "build/libs/gomacraft_utility-$version.jar" ] \
      || { echo "NG: jar の名前が gomacraft_utility-$version.jar でない: $jar" >&2; exit 1; }
    listing=$(unzip -Z1 "$jar")
    printf '%s\n' "$listing" | grep -qx 'META-INF/neoforge.mods.toml' || { echo "NG: $jar に neoforge.mods.toml が無い" >&2; exit 1; }
    printf '%s\n' "$listing" | grep -qx 'gomacraft_utility.mixins.json' || { echo "NG: $jar に mixin の設定が無い" >&2; exit 1; }
    if printf '%s\n' "$listing" | grep -E '^(gomacraft/utility/selftest/|data/)'; then
      echo "NG: $jar に自己検査のコードかワールドのデータが入っている(上の行)" >&2
      exit 1
    fi
    for f in NOTICE.txt LGPL-3.0.txt GPL-3.0.txt LICENSE_gomacraft_utility \
      lgpl-source/BUILD.txt lgpl-source/build.gradle lgpl-source/settings.gradle lgpl-source/gradle.properties \
      lgpl-source/gradle-wrapper.properties; do
      printf '%s\n' "$listing" | grep -qxF "META-INF/licenses/$f" || { echo "NG: $jar に META-INF/licenses/$f が無い" >&2; exit 1; }
    done
    # AE2 から移植した部分は、下の 3 ファイルに置く(名前で持つ: 印だけで数えると、印を消したファイルが要るものからも
    # jar からも一緒に消えて、緑のまま抜ける)。札を描く部品(影の色・高さ)を使うほかのファイルにも、LGPL の印が要る。
    # ⚠ 限界: どちらの部品も印も使わない新しい写しは拾えない(写すときに印を付ける —— AGENTS.md「作りの原則」)
    want=$({
      printf 'gomacraft/utility/emiae/%s.java\n' BadgeLayout SlotAmounts client/BadgeText
      grep -rlE 'SPDX-License-Identifier: LGPL-|\b(COLOR_SHADOW|Z_OFFSET)\b' src/main/java | sed 's|^src/main/java/||'
    } | LC_ALL=C sort -u)
    got=$(printf '%s\n' "$listing" | sed -n 's|^META-INF/licenses/lgpl-source/\(.*\.java\)$|\1|p' | LC_ALL=C sort)
    if [ -z "$want" ] || [ "$want" != "$got" ]; then
      echo "NG: $jar の lgpl-source が、LGPL の部分のソースと合わない(印の付け忘れか、組み立ての漏れ)" >&2
      printf '要るもの:\n%s\n入っているもの:\n%s\n' "$want" "$got" >&2
      exit 1
    fi
    echo "OK: $jar"
    ;;
  selftest)
    exec sh "$(dirname "$0")/check-selftest.sh" "${2:?自己検査のログのパスが要る}"
    ;;
  *)
    echo "使い方: $0 jar | selftest <latest.log>" >&2
    exit 2
    ;;
esac
