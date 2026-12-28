"""E2/E3: Türkçe arama isabeti. python evaluate_search.py <veri klasörü> [model ...]"""
import json
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).parent))
argv, sys.argv = sys.argv, [sys.argv[0], sys.argv[1], "-"]
from embed_eval import E, ML, V, lexicon, xm  # noqa: E402

models = argv[2:] or [m for m in ("clip", "clip_int8", "siglip2", "siglip2_int8", "siglip2_nb8") if (E / f"{m}_coco_img.npy").exists()]
L = lambda m, p: np.load(E / f"{m}_{p}.npy")
_, tr, en = xm()
sub = json.loads((V / "coco/subset.json").read_text())
col = {i["id"]: k for k, i in enumerate(sub["images"])}
row = {c["id"]: k for k, c in enumerate(sub["cats"])}
area = np.zeros((80, len(col)))
for i, c, a in sub["ann"]:
    area[row[c], col[i]] = max(area[row[c], col[i]], a)
REL, IGN = area >= 3000, (area > 0) & (area < 3000)  # ~%1'den küçük nesneler ne doğru ne yanlış sayılır
names = [l.split("=")[1] for l in (ML / "coco_tr.txt").read_text(encoding="utf8").splitlines() if l]
con = lexicon()
form = {}
for k, (n, syn, _) in enumerate(con):
    for f in [n, *syn]:
        form.setdefault(f, []).append(k)
Q = [q for q in range(80) if REL[q].sum() >= 3]


def recall(m, part, pairs):
    s = L(m, part) @ L(m, "xm_img").T
    gt = np.array([i for i, _ in pairs])
    r = (s > s[np.arange(len(gt)), gt][:, None]).sum(1)
    return {f"R@{k}": round(float((r < k).mean() * 100), 1) for k in (1, 5, 10)} | {"MRR": round(float((1 / (r + 1)).mean()), 3)}


def ap(order, q):
    o = [i for i in order if not IGN[q, i]]
    hit = np.array([REL[q, i] for i in o], float)
    n = REL[q].sum()
    p10 = hit[:10].sum() / min(10, n)
    return float((hit * (hit.cumsum() / (np.arange(len(hit)) + 1))).sum() / n), float(p10)


def path_a(tags, q):
    ids = form.get(names[q], [])
    pos = [(min((t.index(c) for c in ids if c in t), default=99), i) for i, t in enumerate(tags)]
    return [i for p, i in sorted(pos) if p < 99]


def tagger(m, part, centered):
    s = L(m, "coco_img") @ L(m, part).T
    if centered:  # kavram başına taban çizgisi (hub etkisi) XM3600 görüntülerinden
        g = L(m, "xm_img") @ L(m, part).T
        s = (s - g.mean(0)) / g.std(0)
    o = np.argsort(-s, 1)[:, :8]
    if centered:
        return [[int(k) for k in r if s[i, k] > 2.0] for i, r in enumerate(o)]
    return [[int(k) for k in r if s[i, k] >= s[i, r[0]] - 0.02] for i, r in enumerate(o)]


def rrf(lists):
    s = {}
    for l in lists:
        for r, i in enumerate(l[:200]):
            s[i] = s.get(i, 0) + 1 / (61 + r)
    return sorted(s, key=lambda i: -s[i])


def summ(orders):
    x = [ap(o, q) for q, o in zip(Q, orders)]
    return {"mAP": round(100 * np.mean([a for a, _ in x]), 1), "P@10": round(100 * np.mean([b for _, b in x]), 1)}


def threshold(m, part):
    """Tek bir genel eşik: 5 katlı sorgu bölmesiyle seçilir, ayrılan sorgularda ölçülür."""
    s = L(m, part) @ L(m, "coco_img").T
    z = {"ham": s}
    g = L(m, part) @ L(m, "xm_img").T
    z["zskor"] = (s - g.mean(1, keepdims=True)) / g.std(1, keepdims=True)
    out = {}
    for n, x in z.items():
        grid = np.quantile(x, np.linspace(.5, .9995, 300))
        def f1(q, t):
            k = (x[q] >= t) & ~IGN[q]; tp = (k & REL[q]).sum()
            p = tp / k.sum() if k.sum() else 0.0; r = tp / REL[q].sum()
            return (2 * p * r / (p + r) if tp else 0.0, p, r, k.sum())
        T = np.array([[f1(q, t) for t in grid] for q in Q])  # sorgu x eşik x (f1,p,r,n)
        folds = np.arange(len(Q)) % 5; res = []
        for f in range(5):
            b = T[folds != f, :, 0].mean(0).argmax(); res.append(T[folds == f, b])
        b = T[:, :, 0].mean(0).argmax()
        r = np.concatenate(res).mean(0)
        out[n] = {"esik": round(float(grid[b]), 4), "F1": round(r[0] * 100, 1), "kesinlik": round(r[1] * 100, 1), "duyarlilik": round(r[2] * 100, 1)}
    return out


rep = {"sorgu": len(Q), "xm_tr": len(tr)}
for m in models:
    r = rep[m] = {"xm_tr": recall(m, "xm_tr", tr), "xm_en": recall(m, "xm_en", en)}
    for p in ("coco", "coco_foto", "coco_bir"):
        s = L(m, p) @ L(m, "coco_img").T
        r[f"B_{p}"] = summ([np.argsort(-s[q]) for q in Q])
    s = L(m, "coco") @ L(m, "coco_img").T
    B = [np.argsort(-s[q]) for q in Q]
    for tag, part, c in (("eski", "concept", False), ("merkezli", "concept_foto", True)):
        t = tagger(m, part, c)
        A = [path_a(t, q) for q in Q]
        r[f"A_{tag}"] = summ(A)
        r[f"hibrit_{tag}"] = summ([rrf([a, list(b)]) for a, b in zip(A, B)])
        h = np.bincount([k for x in t for k in x], minlength=len(con))
        r[f"en_sik_etiket_{tag}"] = [(con[k][0], round(h[k] / len(t), 2)) for k in np.argsort(-h)[:4]]
    r["esik"] = {p: threshold(m, p) for p in ("coco", "coco_foto")}
rep["sozlukte_olan_sorgu"] = sum(names[q] in form for q in Q)
print(json.dumps(rep, ensure_ascii=False, indent=1))
(ML / "results" / "e2_e3_model_karsilastirma.json").write_text(json.dumps(rep, ensure_ascii=False, indent=1), encoding="utf8")
