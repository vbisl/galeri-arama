"""SigLIP 2 base/16-224 -> ONNX (Latin alfabesine kayıpsız budanmış sözcük tablosu) + int8.

python scripts/export_siglip2.py <siglip2 klasörü>
Budama: BPE belirteçleri yalnızca metindeki karakterlerden oluşur; bu yüzden izinli karakterlerin dışına çıkan
belirteçleri atmak, izinli karakterlerden oluşan her metin için birebir aynı belirteçlemeyi korur.
"""
import json
import sys
from pathlib import Path

import numpy as np
import torch
import onnx
from onnxruntime.quantization.matmul_nbits_quantizer import MatMulNBitsQuantizer
from tokenizers import Tokenizer
from transformers import AutoModel

ML = Path(__file__).resolve().parents[1]
OUT = ML / "models" / "siglip2"
OUT.mkdir(parents=True, exist_ok=True)
src = Path(sys.argv[1])

ALLOWED = set("▁ abcdefghijklmnopqrstuvwxyzçğıöşüâîûéèêáàäåæëíìïñóòôõøúùýßœ0123456789"
              "!\"#$%&'()*+,-./:;<=>?@[\\]^_`{|}~’‘“”…–—·°€₺£§«»")


class RowInt8(torch.nn.Module):
    """Satır başına ölçekli int8 gömme tablosu (4 kat küçük, kayıp ihmal edilebilir)."""

    def __init__(self, w):
        super().__init__()
        scale = w.abs().amax(1, keepdim=True) / 127
        self.register_buffer("w", (w / scale).round().to(torch.int8))
        self.register_buffer("scale", scale)

    def forward(self, ids):
        return self.w[ids].float() * self.scale[ids]


def main():
    tj = json.loads(Tokenizer.from_file(str(src / "tokenizer.json")).to_str())
    vocab = tj["model"]["vocab"]
    special = {t["content"] for t in tj["added_tokens"] if t["special"]}
    keep = sorted(i for t, i in vocab.items()
                  if t in ("<pad>", "<eos>", "<bos>", "<unk>") or (t.startswith("<0x") and len(t) == 6)
                  or (t not in special and set(t) <= ALLOWED))
    inv = {i: t for t, i in vocab.items()}
    print("belirteç:", len(vocab), "->", len(keep))
    (OUT / "vocab.json").write_text(json.dumps([[inv[i], i] for i in keep], ensure_ascii=False), encoding="utf8")

    m = AutoModel.from_pretrained(src, dtype=torch.float32, attn_implementation="eager").eval().requires_grad_(False)
    emb = m.text_model.embeddings.token_embedding
    m.text_model.embeddings.token_embedding = RowInt8(emb.weight[keep])

    class Base(torch.nn.Module):
        def __init__(self):
            super().__init__()
            self.m = m

    class T(Base):
        def forward(self, input_ids):
            o = m.get_text_features(input_ids=input_ids)
            return o if torch.is_tensor(o) else o.pooler_output

    class I(Base):
        def forward(self, pixel_values):
            o = m.get_image_features(pixel_values=pixel_values)
            return o if torch.is_tensor(o) else o.pooler_output

    for mod, x, n, i, o in ((T(), torch.zeros(1, 64, dtype=torch.long), "text", "input_ids", "text_embeds"),
                            (I(), torch.zeros(1, 3, 224, 224), "image", "pixel_values", "image_embeds")):
        p = OUT / f"{n}_encoder.onnx"
        with torch.no_grad():
            torch.onnx.export(mod, (x,), str(p), input_names=[i], output_names=[o], opset_version=17, dynamo=False)
        # Klasik dinamik int8 aktivasyonları tensör başına nicemler ve SigLIP 2'yi bozar (bkz. sonuçlar);
        # MatMulNBits ağırlıkları 32'lik bloklarla nicemler.
        for bits in (8, 4):
            q = MatMulNBitsQuantizer(onnx.load(str(p)), bits=bits, block_size=32, is_symmetric=True, accuracy_level=4)
            q.process()
            q.model.save_model_to_file(str(OUT / f"{n}_encoder_nb{bits}.onnx"))
    print({p.name: round(p.stat().st_size / 2**20, 1) for p in OUT.iterdir()})


if __name__ == "__main__":
    main()
