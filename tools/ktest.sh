#!/usr/bin/env bash
# Быстрая проверка чистой логики БЕЗ Android и сети (секунды вместо CI): компилятор Kotlin и JUnit — из поставки Gradle.
# Подходит для файлов без Android/Compose/Room.  Пример:
#   tools/ktest.sh ScanParserTest data/ScanParser.kt
set -eu
cd "$(dirname "$0")/.."
G=$(ls -d /opt/gradle*/lib | head -1); T=$1; shift; O=$(mktemp -d)
printf 'package com.avtojournal.data\nconst val DAY_MS = 24L * 60 * 60 * 1000\nfun now() = System.currentTimeMillis()\n' > "$O/Stub.kt"
SRC=(); for f in "$@"; do SRC+=("app/src/main/java/com/avtojournal/$f"); done
CP="$G/kotlin-stdlib-2.0.21.jar:$(ls "$G"/junit-4*.jar):$(ls "$G"/hamcrest-core*.jar)"
java -cp "$G/*" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -nowarn -no-stdlib -no-reflect -cp "$CP" -d "$O/out" "$O/Stub.kt" "${SRC[@]}" "app/src/test/java/com/avtojournal/$T.kt"
java -cp "$O/out:$CP" org.junit.runner.JUnitCore "com.avtojournal.$T" | grep -v "^\s*at \(org.junit\|java\|jdk\)"
