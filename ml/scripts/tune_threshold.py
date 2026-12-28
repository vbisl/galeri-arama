"""Benzerlik eşiği, etiket eşiği ve Hibrit ağırlığı. python tune_threshold.py <veri> [model]"""
import json
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).parent))
m = sys.argv[2] if len(sys.argv) > 2 else "siglip2_nb8"
sys.argv = ["", sys.argv[1], m]
import contextlib, io  # noqa: E402
with contextlib.redirect_stdout(io.StringIO()):
    keep = (Path(__file__).resolve().parents[1] / "results/e2_e3_model_karsilastirma.json")
    old = keep.read_text(encoding="utf8") if keep.exists() else None
    from evaluate_search import *  # noqa: F403
    if old: keep.write_text(old, encoding="utf8")

S = L(m, "coco") @ L(m, "coco_img").T
gt = (L(m, "xm_tr") * L(m, "xm_img")[[i for i, _ in tr]]).sum(1)
rep = {"model": m, "esik": []}
for t in np.arange(.04, .1001, .005):
    p, r, empty, extra = [], [], [], []
    for q in Q:
        k = (S[q] >= t) & ~IGN[q]; tp = (k & REL[q]).sum()
        if k.sum(): p.append(tp / k.sum())
        r.append(tp / REL[q].sum())
        absent = ((S[q] >= t) & (area[q] == 0)).sum()  # galeride o nesne hiç olmasaydı kaç sonuç çıkardı
        empty.append(absent == 0); extra.append(absent)
    rep["esik"].append({"t": round(float(t), 3), "kesinlik": round(100 * np.mean(p), 1), "duyarlilik": round(100 * np.mean(r), 1),
                        "yokken_bos_donen": round(100 * np.mean(empty), 1), "yokken_sonuc_medyan": float(np.median(extra)),
                        "uzun_istemde_dogru_foto_esigi_gecen": round(100 * float((gt >= t).mean()), 1)})
B = [np.argsort(-S[q]) for q in Q]
rep["B"] = summ(B)
C = L(m, "coco_img") @ L(m, "concept").T
rep["etiket"] = []
inlex = [k for k, q in enumerate(Q) if names[q] in form]
for tt in (0, .05, .06, .07, .08):
    o = np.argsort(-C, 1)[:, :8]
    tags = [[int(k) for k in r if C[i, k] >= tt] for i, r in enumerate(o)]
    A = [path_a(tags, q) for q in Q]
    pr = [(REL[Q[k]][A[k]].mean() if A[k] else np.nan) for k in inlex]
    row_ = {"t": tt, "foto_basina_etiket": round(np.mean([len(x) for x in tags]), 1), "A_kesinlik": round(100 * np.nanmean(pr), 1),
            "A_mAP": summ(A)["mAP"]}
    for w in (1, .5, .25):
        def fuse(a, b):
            s = {}
            for l, ww in ((a, w), (b, 1)):
                for r, i in enumerate(l[:200]): s[i] = s.get(i, 0) + ww / (61 + r)
            return sorted(s, key=lambda i: -s[i])
        row_[f"hibrit_w{w}"] = summ([fuse(a, list(b)) for a, b in zip(A, B)])
    rep["etiket"].append(row_)
(ML / "results" / "e3_esik_ve_fuzyon.json").write_text(json.dumps(rep, ensure_ascii=False, indent=1), encoding="utf8")
for k in ("esik", "etiket"):
    for x in rep[k]: print(x)
print(rep["B"])
