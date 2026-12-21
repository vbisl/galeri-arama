"""E1 iskeleti: modelleri indir, ONNX'e dönüştür, int8 nicemle ve PyTorch ile eşdeğerliği doğrula.

Görüntü kodlayıcı : openai/clip-vit-base-patch32 (CLIPVisionModelWithProjection)
Metin kodlayıcı   : sentence-transformers/clip-ViT-B-32-multilingual-v1
                    (DistilmBERT + mean pooling + Dense 768->512, CLIP uzayına damıtılmış)

Çalıştırma (ml klasöründen):  .venv\\Scripts\\python.exe scripts\\export_onnx.py
"""
from pathlib import Path
import json

import numpy as np
import torch
import onnxruntime as ort
from onnxruntime.quantization import quantize_dynamic, QuantType
from PIL import Image
from sentence_transformers import SentenceTransformer
from transformers import CLIPVisionModelWithProjection, CLIPImageProcessor

ML = Path(__file__).resolve().parents[1]
OUT = ML / "models"
RES = ML / "results"
OUT.mkdir(exist_ok=True)
RES.mkdir(exist_ok=True)

IMG_ID = "openai/clip-vit-base-patch32"
TXT_ID = "sentence-transformers/clip-ViT-B-32-multilingual-v1"


def export(model, args, path, input_names, output_names, dynamic_axes):
    """Önce klasik dışa aktarıcıyı dener, olmazsa dynamo tabanlı olana geçer."""
    try:
        torch.onnx.export(model, args, str(path), input_names=input_names,
                          output_names=output_names, dynamic_axes=dynamic_axes,
                          opset_version=17, dynamo=False)
    except Exception as e:  # noqa: BLE001
        print(f"  klasik dışa aktarma başarısız ({e!r}), dynamo deneniyor")
        torch.onnx.export(model, args, str(path), input_names=input_names,
                          output_names=output_names, dynamic_axes=dynamic_axes,
                          dynamo=True, external_data=False)


def cos_rows(a, b):
    a = a / np.linalg.norm(a, axis=1, keepdims=True)
    b = b / np.linalg.norm(b, axis=1, keepdims=True)
    return (a * b).sum(1)


# ---------------------------------------------------------------- metin
class TextEncoder(torch.nn.Module):
    def __init__(self, st):
        super().__init__()
        self.bert = st[0].auto_model
        self.dense = st[2].linear
        self.act = st[2].activation_function

    def forward(self, input_ids, attention_mask):
        h = self.bert(input_ids=input_ids, attention_mask=attention_mask).last_hidden_state
        m = attention_mask.unsqueeze(-1).to(h.dtype)
        pooled = (h * m).sum(1) / m.sum(1).clamp(min=1e-9)
        return self.act(self.dense(pooled))


print("[1/4] Metin kodlayıcı indiriliyor ve dışa aktarılıyor")
st = SentenceTransformer(TXT_ID, device="cpu")
print("  modüller:", [type(m).__name__ for m in st])
tok = st.tokenizer
txt = TextEncoder(st).eval()
tok.save_pretrained(OUT / "text_tokenizer")  # vocab.txt Android'e taşınacak

sentences = ["sahilde gün batımı", "kırmızı araba", "kanepede uyuyan kedi",
             "karlı dağda çadır", "doğum günü pastası", "a dog on the beach"]
enc = tok(sentences, padding=True, return_tensors="pt")
txt_onnx = OUT / "text_encoder.onnx"
with torch.no_grad():
    export(txt, (enc["input_ids"], enc["attention_mask"]), txt_onnx,
           ["input_ids", "attention_mask"], ["text_embeds"],
           {"input_ids": {0: "b", 1: "seq"}, "attention_mask": {0: "b", 1: "seq"},
            "text_embeds": {0: "b"}})

# ---------------------------------------------------------------- görüntü
class ImageEncoder(torch.nn.Module):
    def __init__(self, m):
        super().__init__()
        self.m = m

    def forward(self, pixel_values):
        return self.m(pixel_values=pixel_values).image_embeds


print("[2/4] Görüntü kodlayıcı indiriliyor ve dışa aktarılıyor")
vis = CLIPVisionModelWithProjection.from_pretrained(IMG_ID).eval()
proc = CLIPImageProcessor.from_pretrained(IMG_ID)
proc.save_pretrained(OUT / "image_processor")  # Android ön işleme parametreleri

colors = {"kırmızı": (220, 30, 30), "mavi": (30, 60, 220), "yeşil": (30, 180, 60),
          "sarı": (240, 220, 30), "siyah": (10, 10, 10)}
images = [Image.new("RGB", (320, 240), c) for c in colors.values()]
pix = proc(images=images, return_tensors="pt")["pixel_values"]
img_onnx = OUT / "image_encoder.onnx"
with torch.no_grad():
    export(ImageEncoder(vis), (pix,), img_onnx, ["pixel_values"], ["image_embeds"],
           {"pixel_values": {0: "b"}, "image_embeds": {0: "b"}})

# ---------------------------------------------------------------- int8
print("[3/4] int8 dinamik nicemleme")
txt_q = OUT / "text_encoder_int8.onnx"
img_q = OUT / "image_encoder_int8.onnx"
quantize_dynamic(str(txt_onnx), str(txt_q), weight_type=QuantType.QInt8)
quantize_dynamic(str(img_onnx), str(img_q), weight_type=QuantType.QInt8)

# ---------------------------------------------------------------- doğrulama
print("[4/4] Eşdeğerlik doğrulaması")
with torch.no_grad():
    t_ref = st.encode(sentences, convert_to_numpy=True)
    i_ref = vis(pixel_values=pix).image_embeds.numpy()

feeds_t = {"input_ids": enc["input_ids"].numpy(), "attention_mask": enc["attention_mask"].numpy()}
feeds_i = {"pixel_values": pix.numpy()}
report = {}
for name, path, feeds, ref in [
    ("text_fp32", txt_onnx, feeds_t, t_ref), ("text_int8", txt_q, feeds_t, t_ref),
    ("image_fp32", img_onnx, feeds_i, i_ref), ("image_int8", img_q, feeds_i, i_ref),
]:
    out = ort.InferenceSession(str(path), providers=["CPUExecutionProvider"]).run(None, feeds)[0]
    c = cos_rows(out, ref)
    report[name] = {"min_cos": float(c.min()), "mean_cos": float(c.mean()),
                    "size_mb": round(path.stat().st_size / 2**20, 1)}
    print(f"  {name:11s} min cos={c.min():.5f}  boyut={report[name]['size_mb']} MB")

# Küçük çapraz-modal duman testi: Türkçe renk istemi -> renk görüntüsü
t_onnx = ort.InferenceSession(str(txt_q), providers=["CPUExecutionProvider"])
i_onnx = ort.InferenceSession(str(img_q), providers=["CPUExecutionProvider"])
q = [f"{k} renkli bir fotoğraf" for k in colors]
qe = tok(q, padding=True, return_tensors="np")
T = t_onnx.run(None, {"input_ids": qe["input_ids"].astype(np.int64),
                      "attention_mask": qe["attention_mask"].astype(np.int64)})[0]
I = i_onnx.run(None, feeds_i)[0]
T /= np.linalg.norm(T, axis=1, keepdims=True)
I /= np.linalg.norm(I, axis=1, keepdims=True)
pred = (T @ I.T).argmax(1)
hits = int((pred == np.arange(len(q))).sum())
print(f"  TR renk duman testi (int8): {hits}/{len(q)} doğru")
report["tr_color_smoke_int8"] = f"{hits}/{len(q)}"

(RES / "e1_export_report.json").write_text(json.dumps(report, indent=2, ensure_ascii=False), encoding="utf-8")
print("Rapor:", RES / "e1_export_report.json")
