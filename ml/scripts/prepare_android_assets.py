"""Android varlıklarını hazırlar -> ml/models/android (git dışı; Gradle bu klasörü asset olarak okur).

Çıktılar: modeller, vocab.txt, concepts.tsv, concept_emb.bin (K x 768, fp16, L2 normlu),
parity.json (PC'deki fp32 metin vektörleri; cihazdaki öz sınama için).
"""
import json
import os
import shutil
from pathlib import Path

import numpy as np

ML = Path(__file__).resolve().parents[1]
M = ML / "models"
S = M / "siglip2"
OUT = M / "android"
OUT.mkdir(exist_ok=True)


def link(src, name):
    dst = OUT / name
    if dst.exists():
        if dst.stat().st_mtime == src.stat().st_mtime and dst.stat().st_size == src.stat().st_size:
            return
        dst.unlink()
    try:
        os.link(src, dst)
    except OSError:
        shutil.copy2(src, dst)


def encoder():
    import onnxruntime as ort
    from siglip_tokenizer import BpeTokenizer
    tok = BpeTokenizer()
    sess = ort.InferenceSession(str(S / "text_encoder.onnx"), providers=["CPUExecutionProvider"])

    def encode(texts):
        v = np.concatenate([sess.run(None, {"input_ids": np.array([tok.encode(t)], np.int64)})[0] for t in texts])
        return (v / np.linalg.norm(v, axis=1, keepdims=True)).astype(np.float32)
    return tok, encode


def load_concepts():
    rows = []
    for line in (ML / "concepts_tr.txt").read_text(encoding="utf-8").splitlines():
        if not line.strip() or line.startswith("#"):
            continue
        p = [x.strip() for x in line.split("|")] + ["", ""]
        rows.append((p[0], [s.strip() for s in p[1].split(",") if s.strip()], p[2] or p[0]))
    names = [r[0] for r in rows]
    assert len(names) == len(set(names)), [n for n in names if names.count(n) > 1]
    return rows


if __name__ == "__main__":
    tok, encode = encoder()
    for n in ("text", "image"):
        link(S / f"{n}_encoder_nb8.onnx", f"{n}_encoder.onnx")
    inv = sorted(tok.vocab, key=tok.vocab.get)
    assert not any("\n" in t for t in inv)
    (OUT / "vocab.txt").write_text("\n".join(inv), encoding="utf-8", newline="\n")

    concepts = load_concepts()
    (OUT / "concepts.tsv").write_text("\n".join(f"{n}\t{','.join(s)}" for n, s, _ in concepts),
                                      encoding="utf-8", newline="\n")
    encode([p for *_, p in concepts]).astype("<f2").tofile(OUT / "concept_emb.bin")

    qs = ["sahilde gün batımı", "kırmızı araba", "kanepede uyuyan kedi", "karlı dağda çadır",
          "doğum günü pastası", "istanbul'da vapur", "ışıklı şehir manzarası, gece"]
    (OUT / "parity.json").write_text(json.dumps([
        {"text": q, "ids": tok.encode(q), "emb": [round(float(x), 6) for x in v]}
        for q, v in zip(qs, encode(qs))], ensure_ascii=False), encoding="utf-8")
    print(len(concepts), "kavram;", {p.name: round(p.stat().st_size / 2**20, 1) for p in OUT.iterdir()})
