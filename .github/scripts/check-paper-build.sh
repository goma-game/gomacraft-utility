#!/bin/sh
# Paper 版(paper/)の build の後に、配る jar と、forge 版からの写しを確かめる(build-paper と release-paper が呼ぶ)。
# check-fabric-build.sh の対。cwd は paper/ にして呼ぶ。
#
# 1. jar: build/libs に jar がちょうど 1 つ在り、名前が gomacraft_utility-paper-<mod_version>.jar で、plugin.yml の
#    名前と版が合う。⚠ jar の名前とプラグインの名前(設定の置き場 plugins/gomacraft_utility/ になる)は配布側との約束。
# 2. 写し: Paper 版だけのコード(gomacraft/utility/paper/)のほかは全部、forge 版から直さずに写したファイルで、
#    中身が同じままか。切符の形や設定の読み方が forge 版だけで変わり、Paper のサーバだけ黙って投稿を断られるのを止める。
#    一覧は持たない(写しを足したときに書き忘れても、検査から漏れない)。build-paper.yml は forge 版の src/** の変更でも回る。
#
# 使い方(paper/ で): sh ../.github/scripts/check-paper-build.sh jar
#                    sh ../.github/scripts/check-paper-build.sh copies
set -eu

case "${1:-}" in
  copies)
    bad=0
    copies=$(find src/main/java -type f ! -path 'src/main/java/gomacraft/utility/paper/*')
    [ -n "$copies" ] || { echo "NG: 写しが 1 つも無い(置き場が変わった)" >&2; exit 1; }
    for path in $copies; do
      if ! cmp "../$path" "$path"; then
        echo "NG: forge 版と中身が違うか、片方が無い: $path(同じ PR で揃える)" >&2
        bad=1
      fi
    done
    [ "$bad" -eq 0 ] || exit 1
    echo "OK: 写しは forge 版と同じ"
    ;;
  jar)
    version=$(sed -n 's/^mod_version=//p' gradle.properties)
    [ -n "$version" ] || { echo "NG: gradle.properties に mod_version が無い" >&2; exit 1; }
    set -- build/libs/*.jar
    [ "$#" -eq 1 ] && [ -f "$1" ] || { echo "NG: build/libs の jar が 1 つでない: $*" >&2; exit 1; }
    [ "$1" = "build/libs/gomacraft_utility-paper-$version.jar" ] \
      || { echo "NG: jar の名前が gomacraft_utility-paper-$version.jar でない: $1" >&2; exit 1; }
    manifest=$(unzip -p "$1" plugin.yml)
    for line in "name: gomacraft_utility" "version: '$version'"; do
      printf '%s\n' "$manifest" | grep -qxF "$line" || { echo "NG: $1 の plugin.yml に「$line」が無い" >&2; exit 1; }
    done
    echo "OK: $1"
    ;;
  *)
    echo "使い方: $0 jar | copies" >&2
    exit 2
    ;;
esac
