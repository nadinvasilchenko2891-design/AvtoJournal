"""Мелкие картинки экранов — в лог CI (артефакты из сессии агента не скачать). Только тестовые данные."""
import base64, io, sys, tarfile
from PIL import Image

for path in sys.argv[1:]:
    theme = path.split('.')[0]
    with tarfile.open(path) as t:
        for m in sorted(t.getmembers(), key=lambda m: m.name):
            name = m.name.split('/')[-1]
            if not name.endswith('.png') or name.startswith('big_') != (theme == 'year'):
                continue
            im = Image.open(io.BytesIO(t.extractfile(m).read())).convert('RGB')
            im = im.resize((380, im.height * 380 // im.width), Image.LANCZOS)
            b = io.BytesIO()
            im.save(b, 'WEBP', quality=45)
            s = base64.b64encode(b.getvalue()).decode()
            for i in range(0, len(s), 4000):
                print(f'@@SHOT {theme}_{name[:-4]} {s[i:i + 4000]}')
