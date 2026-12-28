"""Değerlendirme gömmeleri: python embed_eval.py <veri klasörü> <model>  (model: clip | clip_int8 | siglip2 | siglip2_<int8|nb8|nb4>)

Görüntü ve metin vektörleri <veri>/emb/<model>_*.npy olarak önbelleğe yazılır.
"""
import json
import sys
import tarfile
import zipfile
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

import numpy as np
import torch
from PIL import Image

ML = Path(__file__).resolve().parents[1]
V, name = Path(sys.argv[1]), sys.argv[2]
E = V / "emb"
E.mkdir(exist_ok=True)
unit = lambda x: x / np.linalg.norm(x, axis=1, keepdims=True)


def xm():
    """(anahtarlar, görüntü açıcı, tr altyazıları [(satır, metin)], en altyazıları)"""
    with zipfile.ZipFile(V / "xm3600/captions.zip") as z:
        rows = [json.loads(l) for l in z.read(next(n for n in z.namelist() if n.endswith("captions.jsonl"))).decode("utf8").splitlines()]
    keys = [r["image/key"] for r in rows]
    cap = lambda l: [(i, c) for i, r in enumerate(rows) for c in r.get(l, {}).get("caption", [])]
    return keys, cap("tr"), cap("en")


def tr_lower(s):
    return s.replace("İ", "i").replace("I", "ı").lower()


def lexicon():
    sys.path.insert(0, str(Path(__file__).parent))
    from prepare_android_assets import load_concepts
    return load_concepts()


def texts():
    """Tüm metin kümeleri; ad -> liste"""
    _, tr, en = xm()
    cats = [l.split("=")[1] for l in (ML / "coco_tr.txt").read_text(encoding="utf8").splitlines() if l]
    con = lexicon()
    return {"xm_tr": [tr_lower(c) if name.startswith("siglip2") else c for _, c in tr], "xm_en": [c.lower() if name.startswith("siglip2") else c for _, c in en], "coco": cats,
            "coco_foto": [f"{c} fotoğrafı" for c in cats], "coco_bir": [f"bir {c} fotoğrafı" for c in cats],
            "concept": [c[2] for c in con], "concept_foto": [f"{c[2]} fotoğrafı" for c in con]}


def image_files():
    d = V / "xm3600/img"
    if not d.exists():
        with tarfile.open(V / "xm3600/images.tgz") as t:
            t.extractall(d, filter="data")
    by = {p.stem: p for p in d.rglob("*") if p.is_file()}
    coco = json.loads((V / "coco/subset.json").read_text())["images"]
    return {"xm_img": [by[k] for k in xm()[0]], "coco_img": [V / "coco/img" / i["file"] for i in coco]}


if __name__ == "__main__":
    torch.set_num_threads(8)
    if name.startswith("clip"):
        import onnxruntime as ort
        from transformers import AutoTokenizer, CLIPImageProcessor
        M = ML / "models"
        proc = CLIPImageProcessor.from_pretrained(M / "image_processor")
        tok = AutoTokenizer.from_pretrained(M / "text_tokenizer")
        f = ("text_encoder_int8.onnx", "image_encoder_int8_matmul_pc.onnx") if name == "clip_int8" else ("text_encoder.onnx", "image_encoder.onnx")
        so = ort.SessionOptions(); so.intra_op_num_threads = 8
        ts, im = (ort.InferenceSession(str(M / x), so, providers=["CPUExecutionProvider"]) for x in f)

        def enc_t(b):
            e = tok(b, padding=True, truncation=True, max_length=128, return_tensors="np")
            return ts.run(None, {k: e[k].astype(np.int64) for k in ("input_ids", "attention_mask")})[0]
        def enc_i(b):
            return im.run(None, {"pixel_values": proc(images=b, return_tensors="np")["pixel_values"]})[0]
        bt = 1 if name == "clip_int8" else 32  # dinamik nicemlemede ölçek yığına bağlıdır; cihazdaki gibi tek tek
        bi = 1 if name == "clip_int8" else 16
    elif name.startswith("siglip2_"):
        import onnxruntime as ort
        from transformers import AutoImageProcessor
        from siglip_tokenizer import BpeTokenizer, M
        proc = AutoImageProcessor.from_pretrained(V / "siglip2")
        tk = BpeTokenizer()
        so = ort.SessionOptions(); so.intra_op_num_threads = 8
        ts, im = (ort.InferenceSession(str(M / f"{x}_encoder_{name[8:]}.onnx"), so, providers=["CPUExecutionProvider"]) for x in ("text", "image"))
        enc_t = lambda b: ts.run(None, {"input_ids": np.array([tk.encode(b[0])], np.int64)})[0]
        enc_i = lambda b: im.run(None, {"pixel_values": np.asarray(proc(images=b, return_tensors="np")["pixel_values"])})[0]
        bt = bi = 1
    else:
        from transformers import AutoImageProcessor, AutoModel, AutoTokenizer
        m = AutoModel.from_pretrained(V / name, dtype=torch.float32).eval()
        proc = AutoImageProcessor.from_pretrained(V / name)
        tok = AutoTokenizer.from_pretrained(V / name)
        np.save(E / f"{name}_logit.npy", [m.logit_scale.exp().item(), m.logit_bias.item()])
        feat = lambda o: (o if torch.is_tensor(o) else o.pooler_output).numpy()

        def enc_t(b):
            i = tok(b, padding="max_length", truncation=True, max_length=64, return_tensors="pt")["input_ids"]
            with torch.inference_mode():
                return feat(m.get_text_features(input_ids=i))
        def enc_i(b):
            with torch.inference_mode():
                return feat(m.get_image_features(**proc(images=b, return_tensors="pt")))
        bt, bi = 32, 16
    opened = lambda p: Image.open(p).convert("RGB")
    want = sys.argv[3:]  # isteğe bağlı: yalnızca şu parçalar (ör. text ya da img)
    for part, items, f, b in [(k, v, enc_t, bt) for k, v in texts().items()] + [(k, v, enc_i, bi) for k, v in image_files().items()]:
        out = E / f"{name}_{part}.npy"
        if out.exists() or (want and ("img" if part.endswith("img") else "text") not in want):
            continue
        res = []
        with ThreadPoolExecutor(8) as ex:
            for i in range(0, len(items), b):
                chunk = items[i:i + b]
                res.append(f(list(ex.map(opened, chunk)) if part.endswith("img") else chunk))
        np.save(out, unit(np.concatenate(res)).astype(np.float32))
        print(name, part, len(items), flush=True)
