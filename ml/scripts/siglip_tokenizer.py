"""Budanmış sözlükle Gemma BPE'nin yalın karşılığı; Kotlin sürümünün (BpeTokenizer) referansı."""
import json
from pathlib import Path

M = Path(__file__).resolve().parents[1] / "models" / "siglip2"


class BpeTokenizer:
    def __init__(self, length=64):
        self.vocab = {t: k for k, (t, _) in enumerate(json.loads((M / "vocab.json").read_text(encoding="utf8")))}
        self.old = [i for _, i in json.loads((M / "vocab.json").read_text(encoding="utf8"))]
        self.length = length

    def encode(self, text):
        """[length] uzunluğunda, <pad>=0 dolgulu. Öncelik: sözlükteki en küçük kimlik = en erken birleştirme."""
        v = self.vocab
        s = list(text.replace(" ", "▁"))
        s = [x for c in s for x in ([c] if c in v else [f"<0x{b:02X}>" for b in c.encode("utf8")])]
        while len(s) > 1:
            best = min(((v.get(a + b, 1 << 30), i) for i, (a, b) in enumerate(zip(s, s[1:])) if a[0] != "<" or len(a) != 6), default=None)
            if best is None or best[0] == 1 << 30:
                break
            i = best[1]
            s[i:i + 2] = [s[i] + s[i + 1]]
        ids = [v[x] for x in s][:self.length - 1] + [v["<eos>"]]
        return ids + [v["<pad>"]] * (self.length - len(ids))


if __name__ == "__main__":
    import sys
    from transformers import AutoTokenizer
    V = sys.argv[1]
    sys.argv = ["", V, "-"]
    from embed_eval import texts
    hf, me = AutoTokenizer.from_pretrained(Path(V) / "siglip2"), BpeTokenizer()
    T = [x.lower() for v in texts().values() for x in v]
    ref = hf(T, padding="max_length", truncation=True, max_length=64)["input_ids"]
    bad = [(t, r, m) for t, r in zip(T, ref) if (m := [me.old[k] for k in me.encode(t)]) != r]
    print(len(T), "metin, farklı:", len(bad))
    for t, r, m in bad[:12]:
        print(repr(t), [a for a, b in zip(r, m) if a != b][:6], [b for a, b in zip(r, m) if a != b][:6])
