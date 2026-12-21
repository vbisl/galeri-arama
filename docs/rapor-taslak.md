# Türkçe İstem ile Galeride Fotoğraf Arama: Ön Rapor Taslağı ve Kararlar

> Devir belgesi. Bu dosya, projenin planlama oturumunda alınan tüm kararları içerir.
> Yeni bir oturum bu dosyayı okuyarak kaldığı yerden (**2.1 Özgünlük**) devam edebilir.
> Son güncelleme: 2026-12-20

## Durum
| Bölüm | Ağırlık | Durum |
|---|---|---|
| 1.1.1 Literatür | ~%15 | ✅ Kararlar alındı |
| 1.1.2 Veri setleri | ~%10 | ✅ |
| 1.1.3 Deneyler | ~%15 | ✅ Plan hazır, E1 koşuldu |
| 1.2.1 Use-Case / 1.2.2 Component | ~%10 | ✅ `docs/diagrams/*.puml` (+ sequence: `sequence_uc_zaman.puml`) |
| 2.1 Özgünlük | %30 | 📝 Taslak v1; PicQuery doğrulandı, E7 açık |
| 3 Takvim | %10 | ⏳ |
| 4 Referanslar | %10 | ⏳ |

Kişisel bağlam: Uygulama Kotlin + Jetpack Compose. Ölçüm cihazı Honor 400. Kendi el ile etiketli test seti **yok**; hazır veri setleri kullanılıyor.

---

## 0. Mimari özeti
Ana ilke: **Pahalı görsel analiz yalnızca indeksleme zamanında; sorgu zamanında görüntü modeli ve ML Kit yok.**

Üç zaman:
1. **Derleme zamanı (PC):** Türkçe kavram sözlüğü (~1–5k ifade) metin kodlayıcıdan geçirilir → `concept_emb.bin` uygulamaya paketlenir.
2. **İndeksleme zamanı (cihaz, arka plan, WorkManager):** MediaStore → ön işleme (224 px) → CLIP görüntü kodlayıcı → 512-d vektör (fp16, VectorStore) + zero-shot Türkçe etiketler (görüntü vektörü × kavram vektörleri → Room FTS).
3. **Sorgu zamanı:** Türkçe normalizasyon →
   - **Yol A (sıfır ML):** kavram sözlüğü + FTS eşleme
   - **Yol B (açık sözcük):** yalnızca küçük çok dilli metin kodlayıcı → kosinüs araması (N×512 nokta çarpımı)
   - Füzyon (RRF ya da ağırlıklı α) → sıralı sonuçlar

(b) koşulunun doğru ifadesi: "sorguda hiç model yok" değil, **"sorguda görüntü analizi yok"**. Yol A'da hiç model yok, Yol B'de yalnızca metin modeli var.

---

## 1.1.1 Literatür ve seçim
Yöntem aileleri karşılaştırması:
| # | Yaklaşım | (a)/(b) | Zayıflık |
|---|---|---|---|
| A | EXIF/tarih/dosya adı | (a) zayıf | Anlamsal değil (baseline) |
| B | ML Kit Image Labeling + TR sözlük | ✓/✓ | Kapalı küme (~400 etiket), bileşik istem yok |
| C | Altyazılama (BLIP) → çeviri → metin indeksi | ✓/✓ | Cihazda çok ağır, çeviri hatası |
| D | Dual-encoder CLIP (**PicQuery**) | ✓/✓ | Türkçe yok; PicQuery ZH için aslında E'yi kullanıyor (bkz. aşağı) |
| E | Sorguyu TR→EN çevir + CLIP | (b) ✗ | Sorguda çeviri modeli (ML Kit Translate) |
| F | **Çok dilli CLIP (damıtılmış metin kodlayıcı)** | ✓/✓ | Metin modeli büyük, TR performansı ölçülmeli |
| G | Bulut API | — | Gizlilik, çevrimdışı değil |

**Seçim: F + B-benzeri hibrit (Yol A + Yol B).** Gerekçe: açık sözcük dağarcığı, doğrudan Türkçe, mobil fizibilite, gizlilik, Yol A ile açıklanabilirlik ve sıfır-ML sorgu.

PicQuery (greyovo/PicQuery, MIT; repodan doğrulandı 2026-12-20). İki kuşak var:
- **V1 (v1.1–v1.1.4, 2023-10 → 2025-02, Kotlin + Compose, Android):** OpenAI CLIP (int8 `.ort`) ya da Apple MobileCLIP (Koin modülüyle seçiliyor), ONNX Runtime Android 1.16.1 (+ LiteRT bağımlılığı), Room. Görüntüler önceden vektörleniyor, sorguda metin kodlayıcı + benzerlik + top-K. Çince desteği **Chinese-CLIP değil**: sorgu `com.google.mlkit:translate` ile İngilizceye çevriliyor. Atıf: v1.1.4, commit `4d2336c`.
- **V2 (v2.0.0 2026-10-04 → v2.1.1 2026-10-12, Flutter; Android + Windows/macOS/Linux):** MobileCLIP2-S0 (görüntü + metin ONNX, nicemlenmemiş), Çince için cihazda **zh→en çeviri modeli** (`mt_zho-eng`, ML Kit'in yerine). Görsel benzerlik araması ve artımlı indeks güncellemesi de var. Atıf: v2.1.1, commit `355497c`.

Sonuç: PicQuery her iki sürümde de çok dilliliği **yaklaşım E** (sorguyu çevir + İngilizce CLIP) ile çözüyor. Bu, E2'deki "çeviri sonrası CLIP" kolunun gerçek dünyadaki karşılığı ve H5'i doğrudan anlamlı kılıyor.

**Modeller (karar verildi):**
- Görüntü: `openai/clip-vit-base-patch32` (görüntü kolu + projeksiyon)
- Metin: `sentence-transformers/clip-ViT-B-32-multilingual-v1` (DistilmBERT + mean pooling + Dense 768→512, 50+ dil, TR dahil)
- Değerlendirilip elenen/anılan: M-CLIP (XLM-R, büyük), SigLIP/SigLIP 2 (büyük), MobileCLIP (yalnızca EN, gelecek çalışma; PicQuery V2 MobileCLIP2-S0 + çeviri modeliyle kullanıyor)
- Runtime: ONNX Runtime Android (ana), LiteRT alternatif. NNAPI Android 15'te kullanımdan kaldırıldı.
- Vektör araması: brute-force mmap fp16 (ana); HNSW / FAISS-PQ karşılaştırma için.

---

## 1.1.2 Veri setleri (rol tabanlı)
| Rol | Veri | Not |
|---|---|---|
| R1 Türkçe doğruluk (ana) | **xFlickr&CO** (IGLUE) | İnsan yazımı TR, ≤140 karakter |
| R1 | **TasvirEt** (HF `atasoglu/flickr8k-turkish`) | 6k/1k/1k, görüntü başına 2 TR altyazı; lisans sinyalleri çelişkili, doğrula |
| R1' TR↔EN | **XM3600** | 3.600 görüntü, 36 dil, aynı görüntüde TR/EN kıyası |
| Yedek | Turkish MS COCO (Bilgi Üniv.) | İnsan doğrulamalı |
| Gümüş | `atasoglu/flickr30k-turkish` | Makine çevirisi (NLLB-200), yalnızca ek kıyas |
| R2 Taban/dönüşüm | Flickr30k, COCO Karpathy 5k (EN) | Literatürle kıyas, ONNX/int8 doğrulama |
| R3\* Galeri tipi kısa istem | COCO 80 kategori + Places365 sahneleri → TR çeviri | Çok-ilgili ground truth anotasyonlardan; bileşik istemler eş-geçen nesnelerden; **morfoloji varyantları otomatik** (kedi/kediler/kedili/kedinin) |
| R4 Ölçeklenme | Etiketsiz görüntü havuzu 1k/5k/10k/50k | Yalnızca performans |
| R5 Yol A sözlüğü | R3\* ile ortak TR kavram listesi | Özgün katkı |

Notlar: İnce ayar yok (zero-shot), veri yalnızca değerlendirme için. CLIP eğitim verisi açık olmadığından sızıntı riski var → göreli karşılaştırmalara yaslan.

---

## 1.1.3 Deneyler
**Cihaz:** Honor 400 (SoC/RAM bilgisini cihazdan al). Tek cihaz telafisi: 1/2/4 thread (düşük segment yaklaşımı), CPU (XNNPACK) ana; GPU/QNN opsiyonel. MagicOS arka plan kısıtı: pil optimizasyonu muafiyeti / ön plan servisi; ayarları raporla.

**Metrikler:** Recall@1/5/10, MRR (altyazı setleri); nDCG@10, mAP, P@10 (R3\*); TR/EN oranı; morfoloji kararlılığı; sorgu p50/p95/p99 (ayrıştırılmış: normalizasyon, metin kodlama, benzerlik, top-K; soğuk/sıcak); indeks bayt/görüntü (fp32 2 KB, fp16 1 KB, int8 512 B); model/APK boyutu; tepe RAM (PSS); indeksleme görüntü/s, pil %/1k, termal.

| # | Deney | Veri | Karşılaştırma | Nerede |
|---|---|---|---|---|
| E1 | Dönüşüm doğrulaması | R2 | PyTorch fp32 / ONNX fp32 / int8 | PC (+cihaz örneklem) |
| E2 | Türkçe doğruluk | R1, R1' | Çok dilli CLIP TR, CLIP EN, çeviri sonrası CLIP | PC |
| E3 | Arama yolları | R3\* | baseline / Yol A / Yol B / hibrit | PC + cihaz |
| E4 | Morfoloji | R3\* varyant | normalizasyon açık/kapalı | PC |
| E5 | Ölçeklenme | R4 | brute fp32/fp16/int8, HNSW | Honor 400 |
| E6 | İndeksleme maliyeti | R4 | thread, CPU/GPU, tam/artımlı | Honor 400 |
| E7 | **Sorguda görüntü analizi yok** | — | Yol A / Yol B profili (Perfetto) | Honor 400 |

Protokol: uçak modu, sabit parlaklık, pil >%50, 10 ısınma + 100 sorgu × 3, medyan/p95/std, `elapsedRealtimeNanos`, `Debug.MemoryInfo`, termal dinlenme.

Hipotezler: H1 10k'da sıcak p95 <200 ms (Yol B), <50 ms (Yol A); H2 ≤1,5 KB/görüntü; H3 int8 Recall@10 kaybı <2 puan; H4 XM3600 TR/EN ≥0,85; H5 çok dilli ≈ çeviri sonrası, sorguda çeviri gerekmez; H6 hibrit > tekil yollar (nDCG@10).

### E1 ilk sonuçları (2026-12-18, `ml/results/e1_export_report.json`)
| Model | Boyut | min kosinüs (PyTorch'a göre) |
|---|---|---|
| Metin fp32 | 515,6 MB | 1,00000 |
| Metin int8 | 129,3 MB | 0,98485 |
| Görüntü fp32 | 335,3 MB | 1,00000 |
| Görüntü int8 | 84,5 MB | **0,94632** ⚠️ |
TR renk duman testi (int8, düz renkli 5 görüntü): 5/5. Bulgular: görüntü int8 kaybı belirgin → fp16 / per-channel denenecek (ertelendi). Metin modelinin büyüklüğü çoğunlukla 119k'lık çok dilli gömme tablosundan.
Yeniden üretim (2026-12-20, yeni ortam: torch 2.16 CPU, transformers 5.27, onnxruntime 1.32): tüm değerler aynı (fark <1e-6), duman testi 5/5.

---

## 1.2 Diyagramlar
Kaynaklar: `docs/diagrams/use_case.puml`, `docs/diagrams/component.puml`.
- Aktörler: Kullanıcı, MediaStore (sistem), Zamanlayıcı/WorkManager (zaman).
- UC'ler: izin, galeriyi indeksle, değişiklikleri eşitle, Türkçe istemle ara (+normalize, sırala; extend: Yol B, filtre), sonucu görüntüle, benzer fotoğraf (model çalıştırmaz), indeksi yönet.
- Component kuralı: **ImageEncoder'a yalnızca İndeksleme alt sisteminden bağımlılık.** ML Kit diyagramda yok.
- Teknik riskler: WordPiece tokenizer'ın Kotlin'e taşınması (vocab ~119k, İ/ı), ONNX grafiğinde mean pooling + Dense'in bulunması, `modelVersion` alanı.

---

## 2.1 Özgünlük (taslak v1, 2026-12-20)
Durum: metin taslağı yazıldı · sequence diyagramı `docs/diagrams/sequence_uc_zaman.puml` · PicQuery karşılaştırması repodan doğrulandı (2026-12-20) · **açık:** E7 Perfetto kanıtı (cihaz), sayısal tahminlerin E5/E6 ile teyidi, ViT-B/32 GFLOP değerinin kaynağı.

### 2.1.1 Temel fikir: görüntü analizini sorgudan ayırmak
Sistem üç zamana ayrılır (bkz. sequence diyagramı; `IndexingWorker` ve `SearchViewModel` yaşam çizgileri ayrı kutularda):
1. **Derleme zamanı (PC, bir kez):** Türkçe kavram sözlüğü çok dilli metin kodlayıcıdan geçirilir → `C ∈ R^(K×512)` (`concept_emb.bin`) APK'ya paketlenir.
2. **İndeksleme zamanı (cihaz, arka plan):** Her fotoğraf yalnızca bir kez CLIP görüntü kodlayıcıdan geçer → `v_i` (fp16, VectorStore) ve `v_i·Cᵀ` ile zero-shot Türkçe etiketler (Room FTS).
3. **Sorgu zamanı (ön plan):** Görüntü modeli **hiç yüklenmez**. Yol A'da hiç model yok (sözlük + FTS); Yol B'de yalnızca metin kodlayıcı ve N×512 nokta çarpımı.

Mimari değişmez kuralı: `ImageEncoder` bileşenine yalnızca İndeksleme alt sistemi bağımlıdır (component diyagramı). Bu kural E7'de çalışma zamanında doğrulanır.

### 2.1.2 Karmaşıklık analizi
N: fotoğraf sayısı, d = 512, K: kavram sayısı (~1–5k), m: FTS eşleşme sayısı.

| İşlem | Ne zaman | Karmaşıklık | Not |
|---|---|---|---|
| Görüntü kodlama | İndeksleme | O(N) çağrı, bir kez; artımlı eşitlemede O(ΔN) | ViT-B/32 ≈ 4,4 GFLOP/görüntü (literatür değeri, doğrulanacak) |
| Zero-shot etiketleme | İndeksleme | O(N·K·d) | K=5k → 2,56 M MAC/görüntü; görüntü kodlamanın yanında ihmal edilebilir |
| Yol A | Sorgu | O(log N + m) | Model yok; FTS indeks araması |
| Yol B metin kodlama | Sorgu | O(1) (N'den bağımsız) | Tek kısa istem, DistilmBERT 6 katman |
| Yol B benzerlik | Sorgu | O(N·d) + top-K O(N log k) | N=10k → 5,12 M MAC; fp16 vektörler 10 MB okuma → ms düzeyi beklenir (E5 ile ölçülecek) |
| Füzyon (RRF) | Sorgu | O(\|A\| + \|B\|) | |

Kıyas: sorgu zamanında görüntü analizi yapan bir tasarım, her sorguda O(N) görüntü modeli çağrısı gerektirir. Çağrı başına t ms ise sorgu gecikmesi ≈ N·t; örneğin t = 20 ms ve N = 10k için ≈ 200 s (t burada **varsayım**; Honor 400'de E6 ile ölçülen indeksleme hızıyla değiştirilecek). Önerilen tasarımda bu maliyet indekslemeye bir kez ödenir ve sorgu N ile yalnızca ucuz nokta çarpımı üzerinden ölçeklenir.

### 2.1.3 ML Kit neden sorgu zamanında kullanılmıyor
- **Kapalı küme:** Image Labeling ~400 sabit İngilizce etiket; "karlı dağda çadır" gibi bileşik/açık istemleri ifade edemez.
- **Dil:** Türkçe istemi etiketlerle eşlemek için çeviri gerekir; cihazda bu da bir model (ML Kit Translate) demektir → (b) koşulunu ihlal eder.
- **Maliyet:** Etiketler sorgu sırasında üretilirse her sorgu O(N) görüntü analizi demektir (2.1.2).
- ML Kit tamamen dışlanmaz: yalnızca indeksleme zamanında kullanılması (yaklaşım B) mümkündür; ancak bu durumda bile kapalı küme sınırı kalır. Bu nedenle tasarımda Yol A'nın etiketleri ML Kit'ten değil, CLIP zero-shot + Türkçe kavram sözlüğünden gelir.

### 2.1.4 E7: "sorguda görüntü analizi yok" kanıtı (cihazda yapılacak)
- Perfetto izi, Yol A ve Yol B sorguları sırasında: `ImageEncoder` / `OrtSession(image_encoder*)` dilimi **hiç görülmemeli**; `Trace.beginSection` ile `normalize`, `textEncode`, `similarity`, `topK`, `fusion` dilimleri işaretlenecek.
- Ek kanıt: sorgu sırasında görüntü modeli dosyasının mmap/okuma olayı yok; süreç PSS'i görüntü modeli kadar artmıyor (int8: 84,5 MB).
- Yol A izinde ONNX Runtime oturumu hiç oluşturulmamalı.

### 2.1.5 PicQuery ve benzerlerinden farklar
PicQuery sütunu repodan doğrulandı (2026-12-20; V1 = v1.1.4 `4d2336c`, V2 = v2.1.1 `355497c`). "—" ile işaretli hücreler, repoda (README, sürüm notları, V1 `build.gradle`) karşılığını **bulamadığım** özellikler; bulunmadığı kesin değildir.

| Boyut | PicQuery V1 (Kotlin) | PicQuery V2 (Flutter) | Bu çalışma |
|---|---|---|---|
| Model | OpenAI CLIP int8 ya da MobileCLIP | MobileCLIP2-S0 (fp32) | CLIP ViT-B/32 görüntü + çok dilli damıtılmış metin kodlayıcı |
| Çok dillilik | EN; ZH → **ML Kit Translate** → EN | EN; ZH → **cihazda MT modeli** → EN | Çeviri yok: Türkçe doğrudan ortak uzaya kodlanır |
| Sorgu zamanı modeller | Metin kodlayıcı (+ ZH için çeviri) | Metin kodlayıcı (+ ZH için çeviri modeli) | Yol A: **hiç model yok**; Yol B: yalnızca metin kodlayıcı |
| Sorgu yolu | Tek yol: metin vektörü + benzerlik + top-K | Tek yol (+ görselle arama) | **Yol A + Yol B** hibrit, RRF/α füzyon |
| Açıklanabilirlik | Yalnızca benzerlik skoru | Yalnızca benzerlik skoru | Yol A sonuçları Türkçe etiketle gerekçelendirilir |
| Morfoloji | — (EN/ZH için gerekmez) | — | Türkçe normalizasyon (İ/ı, ek ayırma); E4 ile ölçülür |
| Değerlendirme | — | Doğrulama testleri ("real inference" entegrasyon testleri) | Türkçe düzenek: xFlickr&CO, TasvirEt, XM3600 TR/EN, R3\* + otomatik morfoloji varyantları |
| Cihaz ölçümü | README: "8.000+ fotoğrafta <1 s" (yöntem belirtilmemiş) | — | Ayrıştırılmış gecikme (p50/p95/p99), PSS, pil/termal, E7 izi |

Çıkarım: Bu çalışmanın PicQuery'ye göre temel farkı, çok dilliliği **sorgu zamanında ek bir çeviri modeli olmadan** sağlaması ve sıfır-ML bir sorgu yolu (Yol A) eklemesidir. E2'deki "çeviri sonrası CLIP" kolu PicQuery'nin yaklaşımını temsil eder; H5 bu iki yaklaşımın doğruluk açısından denk olup olmadığını sınar.

### 2.1.6 Özgün katkıların özeti
1. Görüntü analizini sorgudan yapısal olarak ayıran üç zamanlı mimari ve bunun cihazda iz düzeyinde kanıtı (E7).
2. Türkçe kavram sözlüğü + zero-shot etiketleme ile sıfır-ML sorgu yolu (Yol A) ve açık sözcük yolu (Yol B) hibriti.
3. Türkçe morfolojiye duyarlı sorgu normalizasyonu ve bunun etkisinin ölçümü.
4. Mobil galeri araması için Türkçe değerlendirme düzeneği (hazır veri setlerinin rol tabanlı birleşimi).

## 3. Takvim / 4. Referanslar
Henüz yazılmadı. Referans kategorileri: CLIP (Radford 2021), ViT, M-CLIP (Carlsson 2022), çok dilli damıtma (Reimers & Gurevych 2020), SigLIP, MobileCLIP, Chinese-CLIP, TasvirEt (Ünal 2016), Flickr30k, COCO, XM3600 (Thapliyal 2022), IGLUE/xFlickr&CO (Bugliarello 2022), FAISS (Johnson 2019), HNSW (Malkov & Yashunin 2018), PQ (Jégou 2011), ONNX Runtime, LiteRT, ML Kit, PicQuery (greyovo/PicQuery, MIT; V1 v1.1.4 `4d2336cb797813643f78799a8c962ea3e841d484`, 2025-02-04; V2 v2.1.1 `355497cd5e3328b35b3b4a810e74d4d06304831e`, 2026-10-12; erişim 2026-12-20), MobileCLIP2, Queryable (mazzzystar, PicQuery'nin ilham kaynağı, iOS), Zemberek.

---

## Ortamın yeniden kurulumu (yeni bilgisayarda)
```powershell
cd ml
python -m venv .venv
.\.venv\Scripts\python.exe -m pip install -r requirements.txt
.\.venv\Scripts\python.exe scripts\export_onnx.py   # modelleri indirir, ONNX + int8 üretir, E1 raporu
```
Android: Android Studio + SDK; `android/` klasörüne New Project → Empty Activity (Kotlin, Compose). AMD GPU'da PyTorch hızlandırması sınırlı; betikler CPU'da çalışır, istenirse `onnxruntime-directml`.
