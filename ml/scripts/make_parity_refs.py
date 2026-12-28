"""Android birim testleri için PC referansları -> ml/data/parity (token kimlikleri ve SigLIP 2 ön işleme tensörleri)."""
import sys
from pathlib import Path

import numpy as np
from PIL import Image
from transformers import AutoImageProcessor, AutoTokenizer

sys.path.insert(0, str(Path(__file__).parent))
from prepare_android_assets import ML, load_concepts  # noqa: E402

out = ML / "data" / "parity"
out.mkdir(parents=True, exist_ok=True)
src = Path(sys.argv[1])
from siglip_tokenizer import BpeTokenizer  # noqa: E402
new = {o: k for k, o in enumerate(BpeTokenizer().old)}
tok = AutoTokenizer.from_pretrained(src)
texts = [p for *_, p in load_concepts()] + [s for _, syn, _ in load_concepts() for s in syn] + [
    "istanbul'da kırmızı araba", "ağaç, çiçek!", "ışıklı şehir (gece) 2024", "ığdır’da güneş…", "kedi🙂köpek", "e-posta @ev #tatil", "日本 yemeği",
    "denizde " * 30 + "gemi"]
rows = tok(texts, padding="max_length", truncation=True, max_length=64)["input_ids"]
keep = [(t, [new[i] for i in r]) for t, r in zip(texts, rows) if all(i in new for i in r)]  # budanan yazı sistemleri hariç
(out / "tokens.tsv").write_text("\n".join(f"{t}\t{' '.join(map(str, r))}" for t, r in keep), encoding="utf-8", newline="\n")
print("atlanan:", [t for t, r in zip(texts, rows) if not all(i in new for i in r)])
proc = AutoImageProcessor.from_pretrained(src, use_fast=False)
for i, f in enumerate(sys.argv[2:]):
    im = Image.open(f).convert("RGB")
    im.thumbnail((1200, 1200))
    if i % 2:
        im = im.rotate(90, expand=True)
    im.save(out / f"{i}.png")
    np.asarray(proc(images=im, return_tensors="np")["pixel_values"])[0].astype("<f4").tofile(out / f"{i}.f32")
print(len(keep), "metin")
