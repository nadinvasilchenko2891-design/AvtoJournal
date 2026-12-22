#!/usr/bin/env python3
"""Добавить явные импорты иконок Material в Kotlin-файл (wildcard нельзя: filled.* перекрывает List/Map).

Запуск: python3 tools/addimp.py путь/Файл.kt Icon1 Icon2 AutoMirrored.List
Имя иконки не проверяется — ошибку покажет сборка.
"""
import sys


def main(path, names):
    s = open(path, encoding="utf-8").read()
    lines = s.split("\n")
    first = next(i for i, l in enumerate(lines) if l.startswith("import "))
    for n in names:
        auto = n.startswith("AutoMirrored.")
        imp = f"import androidx.compose.material.icons.{'automirrored.' if auto else ''}filled.{n.split('.')[-1]}"
        for need in ("import androidx.compose.material.icons.Icons", imp):
            if need not in lines:
                lines.insert(first, need)
                print("+", need)
    open(path, "w", encoding="utf-8").write("\n".join(lines))


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2:])
