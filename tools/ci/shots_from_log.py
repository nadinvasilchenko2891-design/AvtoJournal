"""Достать картинки экранов из лога CI: gh run view --job=ID --log > лог; python3 tools/ci/shots_from_log.py лог папка"""
import base64, collections, os, re, sys

parts = collections.OrderedDict()
for line in open(sys.argv[1], errors='replace'):
    m = re.search(r'@@SHOT (.+?) (\S+)$', line)
    if m:
        parts.setdefault(m[1], []).append(m[2])
os.makedirs(sys.argv[2], exist_ok=True)
for name, chunks in parts.items():
    open(os.path.join(sys.argv[2], re.sub(r'[^\w-]', '_', name) + '.webp'), 'wb').write(base64.b64decode(''.join(chunks)))
print(len(parts), list(parts))
