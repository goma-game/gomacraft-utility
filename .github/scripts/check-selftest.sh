#!/bin/sh
# 起動の自己検査のログの判定(check-build.sh と check-fabric-build.sh の selftest が呼ぶ。両方の版で同じ)。
#
# - 状態の行が在り、全部の行が約束の文法に合う(理由の括弧が空・空白だけの行も断る)
# - わざと壊した 3 つの機能が、最初の 1 行で理由の付いた FAILED になっている
# - ほかの機能は、どの行でも FAILED になっていない(理由の括弧の中の文字は見ない)
set -eu

log=${1:?自己検査のログのパスが要る}
[ -f "$log" ] || { echo "NG: ログが無い: $log" >&2; exit 1; }
if ! lines=$(grep -o 'gomacraft_utility: features .*$' "$log"); then
  echo "NG: 機能ごとの状態の行が無い($log)" >&2
  exit 1
fi
printf '%s\n' "$lines"
token='[a-z0-9_]+=(on|off|FAILED)(\([^()]*[^()[:space:]][^()]*\))?'
# grep の rc: 0 = 合わない行が在る / 1 = 全部合う / それ以外 = 読めない(どれも黙って通さない)
set +e
bad=$(printf '%s\n' "$lines" | sed 's/^gomacraft_utility: features //' | grep -Evx "none|$token( $token)*")
rc=$?
set -e
case $rc in
  1) ;;
  0) echo "NG: 文法に合わない行: $bad" >&2; exit 1 ;;
  *) echo "NG: 行を読めない(grep rc=$rc)" >&2; exit 1 ;;
esac
if ! printf '%s\n' "$lines" | awk '
  {
    sub(/^gomacraft_utility: features /, "")
    gsub(/\([^()]*\)/, "(reason)")
    for (i = 1; i <= NF; i++) {
      split($i, a, "=")
      if (a[2] !~ /^FAILED(\(reason\))?$/) continue
      if (a[1] != "selftest_broken" && a[1] != "selftest_at" && a[1] != "selftest_missing_class") {
        print "NG: 自己検査で想定外に FAILED になった機能: " a[1]
        failed = 1
      }
      if (NR == 1 && a[2] == "FAILED(reason)") first[a[1]] = 1
    }
  }
  END {
    if (!first["selftest_broken"] || !first["selftest_at"] || !first["selftest_missing_class"]) {
      print "NG: 最初の 1 行で、わざと壊した 3 機能すべてが理由付き FAILED でない"
      failed = 1
    }
    exit failed
  }
'; then
  exit 1
fi
echo "OK: 壊れた機能だけが止まり、起動は続いた"
