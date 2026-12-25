#!/usr/bin/env python3
"""Проверка APK перед Google Play: 64-битные библиотеки должны работать со страницами памяти 16 КБ.

Запуск: python3 tools/ci/check_apk.py файл.apk. Ошибка — код выхода 1 (сборка краснеет).
"""
import struct
import sys
import zipfile

PAGE = 16 * 1024


def load_align(data: bytes) -> int:
    """Наименьшее выравнивание загружаемых частей (PT_LOAD) 64-битного ELF."""
    if data[:4] != b"\x7fELF" or data[4] != 2:
        raise ValueError("не 64-битный ELF")
    off, = struct.unpack_from("<Q", data, 32)
    size, count = struct.unpack_from("<HH", data, 54)
    aligns = [struct.unpack_from("<Q", data, off + i * size + 48)[0]
              for i in range(count) if struct.unpack_from("<I", data, off + i * size)[0] == 1]
    return min(aligns)


def main(path: str) -> int:
    bad = 0
    with zipfile.ZipFile(path) as z, open(path, "rb") as raw:
        libs = [i for i in z.infolist() if i.filename.endswith(".so") and ("arm64-v8a" in i.filename or "x86_64" in i.filename)]
        for i in libs:
            align = load_align(z.read(i))
            zip_ok = True
            if i.compress_type == zipfile.ZIP_STORED:  # несжатая — грузится прямо из APK
                raw.seek(i.header_offset + 26)
                name, extra = struct.unpack("<HH", raw.read(4))
                zip_ok = (i.header_offset + 30 + name + extra) % PAGE == 0
            ok = align >= PAGE and zip_ok
            bad += not ok
            print(f"{'OK ' if ok else 'BAD'} {i.filename}: выравнивание {align}, в APK {'ровно' if zip_ok else 'НЕ ровно'}")
    print(f"64-битных библиотек: {len(libs)}, не готовы к 16 КБ: {bad}")
    if bad:
        print("::error::Есть библиотеки без поддержки 16 КБ — Google Play такое не примет")
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1]))
