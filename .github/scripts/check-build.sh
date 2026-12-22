#!/bin/sh
# build の後に、配る jar と起動の自己検査のログを確かめる(CI と release の両方が呼ぶ)。
#
# 1. jar: build/libs に jar がちょうど 1 つ在り、名前が gomacraft_utility-<mod_version>.jar で、Mod の宣言を持ち、
#    自己検査のコード(selftest の source set)を含まない。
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
