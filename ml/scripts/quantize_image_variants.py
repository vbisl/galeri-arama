"""E1 devamı: görüntü kodlayıcı için int8 seçenekleri (gerçek fotoğraflarla PyTorch'a denk fp32 ONNX'e karşı).

Kullanım: python scripts/quantize_image_variants.py <fotoğraf klasörü>
"""
import json
import sys
import time
from pathlib import Path

import numpy as np
import onnxruntime as ort
from onnxruntime.quantization import QuantType, quantize_dynamic
from PIL import Image
from transformers import CLIPImageProcessor

ML = Path(__file__).resolve().parents[1]
M = ML / "models"
src = M / "image_encoder.onnx"
variants = {
    "int8_matmul": dict(op_types_to_quantize=["MatMul", "Gemm"]),
    "int8_matmul_pc": dict(op_types_to_quantize=["MatMul", "Gemm"], per_channel=True),
}
for n, kw in variants.items():
    p = M / f"image_encoder_{n}.onnx"
    if not p.exists():
        quantize_dynamic(str(src), str(p), weight_type=QuantType.QInt8, **kw)

files = sorted(p for p in Path(sys.argv[1]).rglob("*") if p.suffix.lower() in (".jpg", ".jpeg", ".png"))
proc = CLIPImageProcessor.from_pretrained(M / "image_processor")
X = [proc(images=Image.open(f).convert("RGB"), return_tensors="np")["pixel_values"] for f in files]


def run(p):
    s = ort.InferenceSession(str(p), providers=["CPUExecutionProvider"])
    s.run(None, {"pixel_values": X[0]})
    t = time.perf_counter()
    o = np.concatenate([s.run(None, {"pixel_values": x})[0] for x in X])
    dt = (time.perf_counter() - t) / len(X) * 1000
    return o / np.linalg.norm(o, axis=1, keepdims=True), dt


ref, ms = run(src)
rep = {"n_images": len(X), "fp32": {"ms_pc": round(ms, 1), "size_mb": round(src.stat().st_size / 2**20, 1)}}
for n in ["int8", *variants]:
    p = M / f"image_encoder_{n}.onnx"
    o, ms = run(p)
    c = (o * ref).sum(1)
    rep[n] = {"min_cos": round(float(c.min()), 4), "mean_cos": round(float(c.mean()), 4),
              "ms_pc": round(ms, 1), "size_mb": round(p.stat().st_size / 2**20, 1)}
(ML / "results" / "e1_image_quant_variants.json").write_text(json.dumps(rep, indent=2), encoding="utf-8")
print(json.dumps(rep, indent=2))
