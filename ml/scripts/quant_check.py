"""Hızlı nicemleme sınaması: COCO 1000 görüntü (ilk 300) ve 80 kavram; fp32 gömmelerine karşı kosinüs ve süre."""
import sys, time
import numpy as np, onnxruntime as ort
from concurrent.futures import ThreadPoolExecutor
from PIL import Image
V = sys.argv[1]; sys.argv = ["", V, "-"]
from embed_eval import E, V, image_files, texts
from siglip_tokenizer import BpeTokenizer, M
from transformers import AutoImageProcessor
proc = AutoImageProcessor.from_pretrained(V / "siglip2"); tk = BpeTokenizer()
F = image_files()["coco_img"][:300]
with ThreadPoolExecutor(8) as ex:
    X = list(ex.map(lambda p: np.asarray(proc(images=Image.open(p).convert("RGB"), return_tensors="np")["pixel_values"]), F))
T = [np.array([tk.encode(t)], np.int64) for t in texts()["coco"]]
for n, inp, data, ref in (("text", "input_ids", T, "coco"), ("image", "pixel_values", X, "coco_img")):
    R = np.load(E / f"siglip2_{ref}.npy")[:len(data)]
    for p in sorted(M.glob(f"{n}_encoder*.onnx")):
        so = ort.SessionOptions(); so.intra_op_num_threads = 8
        s = ort.InferenceSession(str(p), so, providers=["CPUExecutionProvider"]); s.run(None, {inp: data[0]})
        t = time.perf_counter(); O = np.concatenate([s.run(None, {inp: x})[0] for x in data]); ms = (time.perf_counter() - t) / len(data) * 1000
        O /= np.linalg.norm(O, axis=1, keepdims=True); c = (O * R).sum(1)
        print(f"{p.name:28s} {p.stat().st_size/2**20:6.1f} MB  {ms:6.1f} ms  min {c.min():.4f} ort {c.mean():.4f}", flush=True)
