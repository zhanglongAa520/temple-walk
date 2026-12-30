#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
command -v javac >/dev/null || { echo "需要 JDK 21 或更新版本" >&2; exit 1; }
mkdir -p out
find out -name '*.class' -delete
javac -encoding UTF-8 -cp "lib/*" -d out $(find src/main/java -name '*.java')
echo "后端编译完成 → out/"
