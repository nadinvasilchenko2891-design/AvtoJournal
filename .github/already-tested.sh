#!/usr/bin/env bash
# Проходил ли этот же код робота в прошлой ЗЕЛЁНОЙ сборке v4 или main. Сравниваем всё, кроме записей,
# макетов и сервера. Любое сомнение (не ответил GitHub, нет коммита) — робот нужен.
set -u
need() { echo "tested=false" >> "$GITHUB_OUTPUT"; echo "Робот нужен: $1"; exit 0; }
[ "$GITHUB_EVENT_NAME" = push ] || need "запуск вручную"
git log -1 --format=%B | grep -qF '[shots]' && need "просили снимки экранов"
RUNS=$(gh api "repos/$GITHUB_REPOSITORY/actions/workflows/build.yml/runs?status=success&event=push&per_page=20" \
  -q '.workflow_runs[] | select(.head_branch=="v4" or .head_branch=="main") | "\(.run_number) \(.head_sha)"') || need "GitHub не ответил"
while read -r n sha; do
  [ -n "$sha" ] || continue
  git fetch -q --depth=1 origin "$sha" 2>/dev/null || continue
  if git diff --quiet "$sha" HEAD -- . ':(exclude)*.md' ':(exclude)docs/**' ':(exclude)tools/design/**' ':(exclude)server/**'; then
    echo "tested=true" >> "$GITHUB_OUTPUT"
    echo "::notice::Этот же код проверен роботом в сборке #$n — собираю только APK"
    exit 0
  fi
done <<< "$RUNS"
need "код изменился"
