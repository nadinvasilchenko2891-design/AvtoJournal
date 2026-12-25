#!/bin/bash
# Шрифт Inter (лицензия OFL, docs/licenses/Inter-OFL.txt): оставляем латиницу, кириллицу, валюты и знаки — 5 начертаний.
# Нужны: fonttools и системный пакет fonts-inter.
set -e
cd "$(dirname "$0")/../.."
U="U+0020-007E,U+00A0-017F,U+0400-045F,U+0490-0491,U+2010-2015,U+2018-201E,U+2020-2022,U+2026,U+202F,U+2030,U+2039-203A,U+20A0-20BF,U+2116,U+2122,U+2190-2193,U+2212,U+2248,U+2260,U+2264-2265"
for p in Regular:regular Medium:medium SemiBold:semibold Bold:bold ExtraBold:extrabold; do
  pyftsubset /usr/share/fonts/opentype/inter/Inter-${p%%:*}.otf --unicodes="$U" --layout-features=kern,mark,mkmk,ccmp,locl,tnum \
    --desubroutinize --output-file=app/src/main/res/font/inter_${p##*:}.otf
done
ls -la app/src/main/res/font
