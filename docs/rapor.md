# Türkçe İstem ile Galeride Fotoğraf Arama: Ön Rapor

**Ders:** Mobil Programlama · **Platform:** Android (Kotlin + Jetpack Compose) · **Ölçüm cihazı:** Honor 400
**Tarih:** 21 Aralık 2026

---

## Özet

Bu proje, Android galerisindeki fotoğrafların **Türkçe doğal dil istemleriyle** ("sahilde köpekler", "karlı dağda çadır") tamamen cihaz üzerinde ve çevrimdışı aranmasını hedefler. Önerilen sistem görüntü analizini **sorgu zamanından ayırır**: her fotoğraf yalnızca bir kez, arka planda indekslenirken CLIP görüntü kodlayıcısından geçirilir; sorgu sırasında hiçbir görüntü modeli yüklenmez. Sorgu iki yoldan yanıtlanır: hiç model çalıştırmayan bir **Türkçe kavram sözlüğü + tam metin arama** yolu (Yol A) ve yalnızca küçük, çok dilli bir **metin kodlayıcı** kullanan açık sözcük dağarcıklı bir vektör araması yolu (Yol B). İki yolun sonuçları sıralama füzyonuyla birleştirilir. Literatürdeki en yakın açık kaynak uygulama olan PicQuery çok dilliliği sorguyu İngilizceye çevirerek sağlarken, bu çalışma Türkçeyi çeviri modeli olmadan doğrudan ortak görüntü–metin uzayına kodlar. Model dönüşüm deneyi (E1) tamamlanmıştır: dört ONNX modeli PyTorch çıktılarıyla doğrulanmış, metin kodlayıcının int8 sürümünde kosinüs benzerliği en az 0,985, görüntü kodlayıcının int8 sürümünde ise en az 0,946 bulunmuştur.

## Problem tanımı ve koşullar

Akıllı telefon galerileri binlerce fotoğraf içerir; kullanıcılar fotoğrafları tarih ya da albüm yerine içerikle ("annemle denizde çektiğimiz") aramak ister. Bu çalışmada sistemin sağlaması gereken iki koşul şöyle ele alınmıştır:

- **(a) Türkçe anlamsal arama:** Kullanıcı Türkçe, serbest biçimli ve kısa bir istem yazar; sistem içerik olarak en ilgili fotoğrafları sıralı döndürür.
- **(b) Sorguda görüntü analizi yok:** Sorgu anında hiçbir fotoğraf görüntü modelinden (ya da ML Kit gibi bir görüntü etiketleme servisinden) geçirilmez. Bu koşulun doğru ifadesi "sorguda hiç model yok" değil, **"sorguda görüntü analizi yok"** biçimindedir: Yol A'da hiç model çalışmaz, Yol B'de yalnızca metin modeli çalışır.

Ek tasarım hedefleri: tamamen çevrimdışı çalışma (gizlilik), 10.000 fotoğraflık bir galeride etkileşimli gecikme, düşük indeks boyutu ve kabul edilebilir indeksleme maliyeti (pil, ısı).

---

## 1. Teknik yaklaşım

### Mimari özeti

Sistem üç zamana ayrılır (ayrıntı: Bölüm 2.1.1 ve Şekil 3):

1. **Derleme zamanı (PC, bir kez):** ~1–5 bin ifadelik Türkçe kavram sözlüğü çok dilli metin kodlayıcıdan geçirilir; elde edilen `concept_emb.bin` (K×512, fp16) uygulamaya paketlenir.
2. **İndeksleme zamanı (cihaz, arka plan, WorkManager):** MediaStore'dan gelen her fotoğraf 224 px'e ön işlenir, CLIP görüntü kodlayıcısından geçirilir ve 512 boyutlu vektörü fp16 olarak VectorStore'a yazılır. Aynı vektör kavram vektörleriyle çarpılarak zero-shot Türkçe etiketler üretilir ve Room FTS tablosuna eklenir.
3. **Sorgu zamanı (ön plan):** İstem Türkçe normalizasyondan geçer; **Yol A** kavram sözlüğü + FTS eşlemesi yapar (sıfır ML), **Yol B** istemi metin kodlayıcıyla vektöre çevirip N×512 nokta çarpımıyla kosinüs araması yapar. Sonuçlar RRF ya da ağırlıklı (α) füzyonla birleştirilir.

### 1.1.1 Literatür taraması ve yöntem seçimi

Galeride içerik tabanlı arama için literatürde ve uygulamada yedi yaklaşım ailesi öne çıkmaktadır. Tablo 1 bunları iki koşula göre karşılaştırır.

**Tablo 1.** Yöntem aileleri

| # | Yaklaşım | (a) / (b) | Zayıflık |
|---|---|---|---|
| A | EXIF, tarih, dosya adı araması | (a) zayıf / ✓ | Anlamsal değildir; yalnızca taban çizgisi (baseline) olarak kullanılır |
| B | ML Kit Image Labeling + Türkçe sözlük [21] | ✓ / ✓ | Kapalı küme (~400 İngilizce etiket); bileşik istemleri ifade edemez |
| C | Altyazı üretimi (ör. BLIP) → çeviri → metin indeksi | ✓ / ✓ | Cihazda çok ağır; altyazı ve çeviri hataları birikir |
| D | İkili kodlayıcı (dual-encoder) CLIP [1], ör. PicQuery [24] | ✓ / ✓ | Türkçe desteği yok |
| E | Sorguyu TR→EN çevir + İngilizce CLIP | ✓ / ✗ | Sorgu anında ayrı bir çeviri modeli gerekir |
| F | **Çok dilli CLIP (damıtılmış metin kodlayıcı)** [3, 4] | ✓ / ✓ | Metin modeli büyük; Türkçe başarımı ölçülmelidir |
| G | Bulut API | ✓ / — | Gizlilik sorunu; çevrimdışı çalışmaz |

**CLIP ve çok dilli genişletmeleri.** CLIP [1], 400 milyon görüntü–metin çifti üzerinde karşıtsal (contrastive) öğrenmeyle eğitilmiş, görüntü ve metni ortak bir vektör uzayına eşleyen ikili kodlayıcı bir modeldir; görüntü kolu Vision Transformer (ViT) [2] mimarisindedir. İngilizce metin kodlayıcısı Türkçe istemleri anlamlı biçimde kodlayamaz. Reimers ve Gurevych [4], bir öğretmen modelin İngilizce cümle vektörlerini çok dilli bir öğrenci modele **bilgi damıtma** (knowledge distillation) yoluyla aktarmayı önermiştir; `clip-ViT-B-32-multilingual-v1` modeli bu yöntemle CLIP ViT-B/32 metin uzayına hizalanmış DistilmBERT [17] tabanlı bir öğrencidir ve Türkçe dahil 50'den fazla dili destekler. M-CLIP [3] aynı fikri XLM-R ile uygular ancak model daha büyüktür. SigLIP [5] ve SigLIP 2 [6] daha güçlü çok dilli seçenekler sunar ama mobil bütçe için büyüktür. MobileCLIP [7] ve MobileCLIP2 [8] mobil için optimize edilmiştir ancak yalnızca İngilizcedir. Chinese-CLIP [9] ise dile özel yeniden eğitimin bir örneğidir.

**Mobil uygulamalar.** En yakın açık kaynak çalışma PicQuery'dir [24] (MIT lisansı; depo 20 Aralık 2026'da incelendi). İki kuşağı vardır:

- **V1** (v1.1–v1.1.4, Kotlin + Compose): OpenAI CLIP (int8) ya da Apple MobileCLIP, ONNX Runtime Android ve Room kullanır. Görüntüler önceden vektörlenir; sorguda metin kodlayıcı + benzerlik + top-K çalışır. Çince istemler **ML Kit Translate** ile İngilizceye çevrilir.
- **V2** (v2.0.0–v2.1.1, Flutter; Android ve masaüstü): MobileCLIP2-S0 kullanır; Çince için cihazda ayrı bir zh→en çeviri modeli çalıştırır. Görselle arama ve artımlı indeks güncellemesi de içerir.

Yani PicQuery her iki sürümde de çok dilliliği **yaklaşım E** (sorguyu çevir + İngilizce CLIP) ile çözer. iOS tarafında Queryable [25] aynı ön-indeksleme fikrini kullanır.

**Seçim: F + B-benzeri hibrit (Yol A + Yol B).** Gerekçeler: açık sözcük dağarcığı, Türkçenin çeviri olmadan doğrudan desteklenmesi, mobilde uygulanabilirlik, gizlilik, Yol A ile sonuçların Türkçe etiketlerle açıklanabilmesi ve sıfır-ML bir sorgu yolu.

**Seçilen bileşenler:**

- **Görüntü kodlayıcı:** `openai/clip-vit-base-patch32` (yalnızca görüntü kolu + projeksiyon katmanı) [1, 2].
- **Metin kodlayıcı:** `sentence-transformers/clip-ViT-B-32-multilingual-v1` (DistilmBERT + ortalama havuzlama + Dense 768→512) [4].
- **Değerlendirilip elenenler:** M-CLIP [3] (XLM-R, büyük), SigLIP / SigLIP 2 [5, 6] (büyük), MobileCLIP / MobileCLIP2 [7, 8] (yalnızca İngilizce; gelecek çalışma olarak not edildi).
- **Çalışma zamanı:** ONNX Runtime Android [19] (ana; CPU/XNNPACK), LiteRT [20] alternatif. NNAPI Android 15'te kullanımdan kaldırıldığı için [22] kullanılmayacaktır.
- **Vektör araması:** Bellek eşlemeli (mmap) fp16 vektörler üzerinde kaba kuvvet (brute-force) arama ana yöntemdir. HNSW [12] ve FAISS [11] / ürün nicemleme (PQ) [13] karşılaştırma amacıyla denenecektir.
- **Füzyon:** Reciprocal Rank Fusion (RRF) [14] ve ağırlıklı skor birleştirme (α).
- **Türkçe normalizasyon:** İ/ı ve büyük–küçük harf dönüşümü, ek ayırma; gerekirse Zemberek [26] gibi bir morfolojik çözümleyiciden yararlanılacaktır.

### 1.1.2 Veri setleri

Projede el ile etiketlenmiş özel bir test seti yoktur; hazır veri setleri **rollerine göre** birleştirilir. Hiçbir modelde ince ayar yapılmaz (zero-shot); veriler yalnızca değerlendirme içindir.

**Tablo 2.** Rol tabanlı veri planı

| Rol | Veri seti | Açıklama |
|---|---|---|
| R1 – Türkçe doğruluk (ana) | **xFlickr&CO** (IGLUE) [15] | İnsan tarafından yazılmış Türkçe altyazılar |
| R1 | **TasvirEt** [16] (HF: `atasoglu/flickr8k-turkish`) | Flickr8k [27] görüntüleri; 6k/1k/1k bölme, görüntü başına 2 Türkçe altyazı |
| R1' – TR↔EN kıyası | **XM3600** [10] | 3.600 görüntü, 36 dil; aynı görüntüde Türkçe ve İngilizce altyazı |
| Yedek | Türkçe MS COCO [28, 29] | Kitle kaynaklı, insan doğrulamalı Türkçe COCO altyazıları |
| Gümüş | `atasoglu/flickr30k-turkish` | NLLB-200 [30] ile makine çevirisi; yalnızca ek kıyas |
| R2 – Taban / dönüşüm | Flickr30k [31], COCO [32] Karpathy 5k [33] (İngilizce) | Literatürle kıyas; ONNX/int8 doğrulaması |
| R3\* – Galeri tipi kısa istem | COCO 80 kategori + Places365 [34] sahneleri → Türkçe | Çok-ilgili doğru cevaplar anotasyonlardan; bileşik istemler birlikte görülen nesnelerden; **morfoloji varyantları otomatik** (kedi / kediler / kedili / kedinin) |
| R4 – Ölçeklenme | Etiketsiz görüntü havuzu: 1k / 5k / 10k / 50k | Yalnızca başarım (hız, bellek) ölçümü |
| R5 – Yol A sözlüğü | R3\* ile ortak Türkçe kavram listesi | Özgün katkı |

**Notlar.** (i) Altyazı setleri (R1, R2) "bir altyazı → bir doğru görüntü" yapısındadır ve Recall@K ile ölçülür; galeri aramasındaki kısa, çok-ilgili sorguları temsil etmedikleri için R3\* kurgulanmıştır. (ii) CLIP'in eğitim verisi açık olmadığından test görüntülerinin eğitimde görülmüş olma (sızıntı) riski vardır; bu nedenle yorumlar mutlak değerlere değil, aynı model üzerindeki **göreli karşılaştırmalara** dayandırılacaktır. (iii) TasvirEt için lisans bilgileri kaynaklar arasında çelişkilidir; kullanım öncesinde doğrulanacaktır.

### 1.1.3 Deney tasarımı

**Cihaz ve ortam.** Tüm cihaz ölçümleri Honor 400 üzerinde yapılacaktır. Tek cihazla çalışmanın sınırlılığını telafi etmek için 1/2/4 iş parçacığı (thread) ile ölçüm alınacak, düşük thread sayısı düşük segment cihazların yaklaşık bir temsili olarak raporlanacaktır. Ana hızlandırıcı CPU (XNNPACK) olup GPU/QNN isteğe bağlıdır. MagicOS'un agresif arka plan kısıtlarına karşı pil optimizasyonu muafiyeti ya da ön plan servisi kullanılacak, kullanılan ayarlar raporlanacaktır. PC tarafındaki deneyler Python 3.11.9 sanal ortamında (torch 2.16 CPU, transformers 5.27, onnxruntime 1.32) yürütülmektedir.

**Metrikler.**

- *Doğruluk:* Recall@1/5/10 ve MRR (altyazı setleri); nDCG@10 [35], mAP ve P@10 (R3\*); Türkçe/İngilizce başarım oranı; morfolojik varyantlar arasında sıralama kararlılığı.
- *Gecikme:* Sorgu p50/p95/p99; normalizasyon, metin kodlama, benzerlik ve top-K adımlarına ayrıştırılmış; soğuk ve sıcak başlangıç ayrı.
- *Kaynak:* Görüntü başına indeks boyutu (fp32 2 KB, fp16 1 KB, int8 512 B), model ve APK boyutu, tepe RAM (PSS), indeksleme hızı (görüntü/s), 1.000 görüntü başına pil yüzdesi ve ısınma.

**Tablo 3.** Deneyler

| # | Deney | Veri | Karşılaştırma | Ortam |
|---|---|---|---|---|
| E1 | Dönüşüm doğrulaması | R2 | PyTorch fp32 / ONNX fp32 / ONNX int8 | PC (+ cihaz örneklemi) |
| E2 | Türkçe doğruluk | R1, R1' | Çok dilli CLIP (TR), CLIP (EN), çeviri sonrası CLIP | PC |
| E3 | Arama yolları | R3\* | Taban / Yol A / Yol B / hibrit | PC + cihaz |
| E4 | Morfoloji | R3\* varyantları | Normalizasyon açık / kapalı | PC |
| E5 | Ölçeklenme | R4 | Kaba kuvvet fp32 / fp16 / int8, HNSW | Honor 400 |
| E6 | İndeksleme maliyeti | R4 | Thread sayısı, CPU/GPU, tam / artımlı | Honor 400 |
| E7 | Sorguda görüntü analizi yok | — | Yol A / Yol B profili (Perfetto) | Honor 400 |

**Ölçüm protokolü.** Uçak modu, sabit ekran parlaklığı, pil %50'nin üzerinde; 10 ısınma sorgusu ardından 100 sorgu × 3 tekrar; medyan, p95 ve standart sapma raporlanır. Zaman `SystemClock.elapsedRealtimeNanos()`, bellek `Debug.MemoryInfo` ile ölçülür; tekrarlar arasında cihazın soğuması beklenir.

**Hipotezler.**

- **H1:** 10.000 fotoğrafta sıcak sorgu p95 gecikmesi Yol B için <200 ms, Yol A için <50 ms'dir.
- **H2:** İndeks boyutu görüntü başına ≤1,5 KB'tır.
- **H3:** int8 nicemleme Recall@10'da 2 puandan az kayba yol açar.
- **H4:** XM3600'de Türkçe/İngilizce Recall oranı ≥0,85'tir.
- **H5:** Çok dilli metin kodlayıcı, çeviri sonrası CLIP ile benzer doğruluk verir; dolayısıyla sorguda çeviri modeli gerekmez.
- **H6:** Hibrit arama, tekil yollardan daha yüksek nDCG@10 verir.

**E1 ön sonuçları (18 Aralık 2026; 20 Aralık 2026'da yeni ortamda yeniden üretildi).** Modeller ONNX'e dışa aktarılmış ve dinamik int8 nicemleme [18] uygulanmıştır. Her ONNX modelinin çıktısı aynı girdiler için PyTorch çıktısıyla kosinüs benzerliği üzerinden karşılaştırılmıştır.

**Tablo 4.** E1 dönüşüm doğrulaması (`ml/results/e1_export_report.json`)

| Model | Boyut | En düşük kosinüs | Ortalama kosinüs |
|---|---|---|---|
| Metin fp32 | 515,6 MB | 1,00000 | 1,00000 |
| Metin int8 | 129,3 MB | 0,98485 | 0,99404 |
| Görüntü fp32 | 335,3 MB | 1,00000 | 1,00000 |
| Görüntü int8 | 84,5 MB | **0,94632** | 0,96416 |

Türkçe renk duman testinde (int8 modeller, düz renkli 5 görüntü, Türkçe renk adlarıyla eşleştirme) 5/5 doğru sonuç alınmıştır. Yeni ortamda yeniden üretimde tüm değerler 1e-6'dan küçük farkla aynı çıkmıştır.

**Yorum.** fp32 dönüşümü kayıpsızdır. Metin kodlayıcının int8 sürümü 4 kat küçülmeyle yüksek benzerliği korur; model boyutunun büyük kısmı 119 bin girdilik çok dilli kelime gömme tablosundan gelmektedir. Görüntü kodlayıcıda int8 kaybı belirgindir (en düşük 0,946). Bu nedenle görüntü modeli için fp16 ve kanal başına (per-channel) nicemleme denenecek; sıralama doğruluğuna etkisi E2/E3'te Recall@10 üzerinden ölçülecektir (H3). Görüntü kodlayıcısı yalnızca indekslemede çalıştığından, burada boyut yerine doğruluk öncelikli tercih yapılabilir.

### 1.2 Tasarım diyagramları

Diyagramların PlantUML kaynakları `docs/diagrams/` klasöründedir; aşağıdaki görseller bu kaynaklardan üretilmiştir.

#### 1.2.1 Use-case diyagramı

![Şekil 1. Use-case diyagramı](diagrams/use_case.png)

**Şekil 1.** Use-case diyagramı (kaynak: [`diagrams/use_case.puml`](diagrams/use_case.puml))

**Aktörler.** *Kullanıcı* (birincil aktör); *MediaStore* (sistem aktörü: galeriye eklenen, değişen ya da silinen fotoğrafları bildirir); *Zamanlayıcı / WorkManager* (zaman aktörü: indekslemeyi şarjda ve boştayken tetikler).

**Kullanım durumları.**

- **Medya izni ver:** Uygulama `READ_MEDIA_IMAGES` iznini ister; izin olmadan indeksleme başlamaz.
- **İndeksleme paketi (çevrimdışı):** *Galeriyi indeksle* ve *Değişiklikleri eşitle*, her ikisi de *Görüntüyü vektörle* durumunu içerir (`<<include>>`); tam indeksleme ayrıca *Türkçe etiket ata* durumunu içerir. Eşitleme yalnızca yeni ya da değişen fotoğrafları işler (artımlı, O(ΔN)).
- **Arama paketi (sorgu zamanı):** *Türkçe istemle ara* her zaman *İstemi normalize et* ve *Benzerliğe göre sırala* durumlarını içerir. *Sözlük dışı istemi kodla (Yol B)*, *Tarih/albüm filtrele* ve *Sonucu görüntüle/paylaş* bu durumu koşullu olarak genişletir (`<<extend>>`). *Benzer fotoğraf bul*, seçilen fotoğrafın indekste kayıtlı vektörünü sorgu olarak kullanır; bu nedenle hiçbir model çalıştırmaz.
- **İndeksi yönet:** İndeksleme durumunu izleme, yeniden başlatma ve indeksi silme.

Diyagramın temel mesajı, görüntü analizini içeren durumların (*Görüntüyü vektörle*, *Türkçe etiket ata*) yalnızca indeksleme paketinde yer almasıdır; arama paketindeki hiçbir durum bunları içermez.

#### 1.2.2 Component diyagramı

![Şekil 2. Component diyagramı](diagrams/component.png)

**Şekil 2.** Component diyagramı (kaynak: [`diagrams/component.puml`](diagrams/component.puml))

Sistem beş katmandan oluşur:

- **UI (Compose):** `SearchScreen` istemi alır, `ResultsGrid` sonuçları gösterir.
- **Sunum:** `SearchViewModel` sorgu akışını, `IndexStatusViewModel` indeksleme durumunu yönetir.
- **Sorgu alt sistemi:** `TurkishQueryNormalizer` → `ConceptMatcher` (Yol A, Room FTS üzerinde) ve `TextEncoder` (Yol B, ONNX) → `VectorSearcher` (VectorStore üzerinde kosinüs + top-K) → `ResultFusion` (RRF / α).
- **İndeksleme alt sistemi:** `IndexingWorker` (WorkManager), `MediaScanner` (MediaStore sorguları), `ImagePreprocessor` (çözme, 224 px, normalizasyon), `ImageEncoder` (ONNX CLIP ViT-B/32), `ZeroShotTagger` (görüntü vektörü × kavram vektörleri → Türkçe etiketler).
- **Veri:** Room veritabanı (`photos`, `tags_fts`), `VectorStore` (mmap fp16 dosyası) ve uygulama varlıkları (modeller, `concept_emb.bin`).

**Mimari değişmez kuralı:** `ImageEncoder` bileşenine **yalnızca İndeksleme alt sisteminden** bağımlılık vardır; Sorgu alt sisteminden ona giden hiçbir ok yoktur. ML Kit diyagramda bulunmaz. Bu kural çalışma zamanında E7 ile doğrulanacaktır (Bölüm 2.1.4).

**Teknik riskler.** (i) Metin kodlayıcının WordPiece tokenizer'ının (yaklaşık 119 bin girdilik sözlük, Türkçe İ/ı dönüşümü dahil) Kotlin'e birebir taşınması; (ii) ONNX grafiğinin ortalama havuzlama ve Dense katmanını içerdiğinin doğrulanması; (iii) model değiştiğinde eski vektörlerin geçersiz sayılması için indekse `modelVersion` alanı eklenmesi.

---

## 2. Özgünlük

### 2.1.1 Temel fikir: görüntü analizini sorgudan ayırmak

![Şekil 3. Üç zaman sequence diyagramı](diagrams/sequence_uc_zaman.png)

**Şekil 3.** Derleme, indeksleme ve sorgu zamanları (kaynak: [`diagrams/sequence_uc_zaman.puml`](diagrams/sequence_uc_zaman.puml)). `IndexingWorker` ve `SearchViewModel` yaşam çizgileri ayrı kutulardadır; `ImageEncoder` sorgu bölümünde hiçbir mesaja katılmaz.

Sistem üç zamana ayrılır:

1. **Derleme zamanı (PC, bir kez):** Türkçe kavram sözlüğü çok dilli metin kodlayıcıdan geçirilir ve `C ∈ ℝ^(K×512)` matrisi (`concept_emb.bin`) APK'ya paketlenir.
2. **İndeksleme zamanı (cihaz, arka plan):** Her fotoğraf yalnızca bir kez CLIP görüntü kodlayıcısından geçer. Elde edilen `v_i` vektörü fp16 olarak VectorStore'a yazılır; `v_i · Cᵀ` hesaplanarak eşik ya da top-k ile zero-shot Türkçe etiketler üretilir ve Room FTS'e eklenir.
3. **Sorgu zamanı (ön plan):** Görüntü modeli **hiç yüklenmez**. Yol A'da hiç model çalışmaz (sözlük + FTS). Yol B'de yalnızca metin kodlayıcı ve N×512 nokta çarpımı çalışır.

### 2.1.2 Karmaşıklık analizi

N: fotoğraf sayısı, d = 512, K: kavram sayısı (~1–5 bin), m: FTS eşleşme sayısı.

**Tablo 5.** İşlem maliyetleri

| İşlem | Ne zaman | Karmaşıklık | Not |
|---|---|---|---|
| Görüntü kodlama | İndeksleme | O(N) model çağrısı, bir kez; artımlı eşitlemede O(ΔN) | ViT-B/32 (224 px) ≈ 4,4 GMAC ≈ 8,8 GFLOP / görüntü [36] |
| Zero-shot etiketleme | İndeksleme | O(N·K·d) | K = 5 bin için 2,56 M MAC / görüntü; görüntü kodlamanın ~%0,06'sı |
| Yol A | Sorgu | O(log N + m) | Model yok; FTS indeks araması |
| Yol B metin kodlama | Sorgu | O(1) (N'den bağımsız) | Tek kısa istem; DistilmBERT, 6 katman |
| Yol B benzerlik | Sorgu | O(N·d) + top-K için O(N log k) | N = 10 bin için 5,12 M MAC; fp16 vektörler için ~10 MB okuma |
| Füzyon (RRF) | Sorgu | O(\|A\| + \|B\|) | |

**Kıyas.** Sorgu zamanında görüntü analizi yapan bir tasarım her sorguda O(N) görüntü modeli çağrısı gerektirir. Çağrı başına süre t ms ise sorgu gecikmesi yaklaşık N·t olur; örneğin t = 20 ms ve N = 10 bin için ≈ 200 saniye. (t burada bir **varsayımdır**; Honor 400'de E6 ile ölçülen indeksleme hızıyla güncellenecektir.) Önerilen tasarımda bu maliyet indekslemede bir kez ödenir ve sorgu maliyeti N ile yalnızca ucuz nokta çarpımları üzerinden ölçeklenir: 10 bin fotoğraf için Yol B benzerlik adımı, tek bir görüntü kodlamasının yaklaşık binde biri kadar işlem gerektirir (5,12 M / 4,4 G MAC).

### 2.1.3 ML Kit neden sorgu zamanında kullanılmıyor

- **Kapalı küme:** ML Kit Image Labeling [21] yaklaşık 400 sabit İngilizce etiket üretir; "karlı dağda çadır" gibi bileşik ya da açık istemleri ifade edemez.
- **Dil:** Türkçe istemi bu etiketlerle eşlemek için çeviri gerekir; cihazda bu da ayrı bir model (ML Kit Translate) demektir.
- **Maliyet:** Etiketler sorgu sırasında üretilirse her sorgu O(N) görüntü analizi anlamına gelir (Bölüm 2.1.2) ve (b) koşulu ihlal edilir.
- ML Kit tamamen dışlanmaz: yalnızca indeksleme zamanında kullanılması (yaklaşım B) mümkündür, ancak kapalı küme sınırı yine kalır. Bu nedenle Yol A'nın etiketleri ML Kit'ten değil, CLIP zero-shot + Türkçe kavram sözlüğünden gelir.

### 2.1.4 E7: "sorguda görüntü analizi yok" kanıtı

Koşul (b) yalnızca tasarım düzeyinde iddia edilmeyecek, cihazda **iz (trace) düzeyinde** kanıtlanacaktır:

- Yol A ve Yol B sorguları sırasında Perfetto [23] izi alınacak; `Trace.beginSection` ile `normalize`, `textEncode`, `similarity`, `topK` ve `fusion` dilimleri işaretlenecektir. İzde `ImageEncoder` ya da görüntü modeline ait ONNX Runtime oturumu dilimi **hiç görülmemelidir**.
- Ek kanıt: sorgu sırasında görüntü modeli dosyasına ait bir mmap ya da okuma olayı olmamalı; süreç PSS değeri görüntü modelinin boyutu kadar (int8 için 84,5 MB) artmamalıdır.
- Yol A izinde hiçbir ONNX Runtime oturumu oluşturulmamalıdır.

### 2.1.5 PicQuery ve benzerlerinden farklar

PicQuery sütunları depodan doğrulanmıştır (20 Aralık 2026; V1 = v1.1.4, V2 = v2.1.1) [24]. "—" ile işaretli hücreler, depoda (README, sürüm notları, V1 derleme dosyası) karşılığı bulunamayan özelliklerdir; bulunmadıkları kesin değildir.

**Tablo 6.** PicQuery ile karşılaştırma

| Boyut | PicQuery V1 (Kotlin) | PicQuery V2 (Flutter) | Bu çalışma |
|---|---|---|---|
| Model | OpenAI CLIP int8 ya da MobileCLIP | MobileCLIP2-S0 (fp32) | CLIP ViT-B/32 görüntü + çok dilli damıtılmış metin kodlayıcı |
| Çok dillilik | EN; ZH → ML Kit Translate → EN | EN; ZH → cihazda çeviri modeli → EN | Çeviri yok: Türkçe doğrudan ortak uzaya kodlanır |
| Sorgu zamanı modeller | Metin kodlayıcı (+ ZH için çeviri) | Metin kodlayıcı (+ ZH için çeviri modeli) | Yol A: **hiç model yok**; Yol B: yalnızca metin kodlayıcı |
| Sorgu yolu | Tek yol: metin vektörü + benzerlik + top-K | Tek yol (+ görselle arama) | **Yol A + Yol B** hibrit, RRF / α füzyonu |
| Açıklanabilirlik | Yalnızca benzerlik skoru | Yalnızca benzerlik skoru | Yol A sonuçları Türkçe etiketlerle gerekçelendirilir |
| Morfoloji | — (EN/ZH için gerekmez) | — | Türkçe normalizasyon (İ/ı, ek ayırma); E4 ile ölçülür |
| Değerlendirme | — | Gerçek çıkarım içeren entegrasyon testleri | Türkçe değerlendirme düzeneği: xFlickr&CO, TasvirEt, XM3600 TR/EN, R3\* + otomatik morfoloji varyantları |
| Cihaz ölçümü | README: "8.000+ fotoğrafta <1 s" (yöntem belirtilmemiş) | — | Ayrıştırılmış gecikme (p50/p95/p99), PSS, pil/ısı, E7 izi |

Bu çalışmanın PicQuery'ye göre temel farkı, çok dilliliği **sorgu zamanında ek bir çeviri modeli olmadan** sağlaması ve sıfır-ML bir sorgu yolu (Yol A) eklemesidir. E2'deki "çeviri sonrası CLIP" kolu PicQuery'nin yaklaşımını temsil eder; H5 bu iki yaklaşımın doğruluk açısından denk olup olmadığını sınar.

### 2.1.6 Özgün katkıların özeti

1. Görüntü analizini sorgudan yapısal olarak ayıran **üç zamanlı mimari** ve bunun cihazda iz düzeyinde kanıtı (E7).
2. Türkçe kavram sözlüğü + zero-shot etiketleme ile **sıfır-ML sorgu yolu** (Yol A) ve açık sözcük yolu (Yol B) **hibriti**.
3. **Türkçe morfolojiye duyarlı sorgu normalizasyonu** ve etkisinin ölçümü (E4).
4. Mobil galeri araması için **Türkçe değerlendirme düzeneği**: hazır veri setlerinin rol tabanlı birleşimi ve otomatik morfoloji varyantları.

---

## 3. Takvim

Takvim, ön rapor tesliminin ardından 22 Aralık 2026'da başlayan **10 haftalık** bir plan olarak hazırlanmıştır. Önce çalışan bir uçtan uca sürüm (MVP) çıkarılacak, ardından deneyler bu sürüm üzerinde koşulacaktır; böylece süre kısalırsa son haftalardaki iyileştirmeler kırpılabilir.

**Tablo 7.** İş planı

| Hafta | Tarih | İş paketi | Çıktı |
|---|---|---|---|
| 1 | 22–28 Ara 2026 | Android proje iskeleti (Compose, Room, WorkManager); ONNX Runtime entegrasyonu; WordPiece tokenizer'ın Kotlin'e taşınması | Cihazda metin vektörü = PC vektörü (kosinüs > 0,999) |
| 2 | 29 Ara – 4 Oca 2027 | E1 tamamlama: görüntü modeli için fp16 / per-channel int8; cihazda örneklem doğrulaması | Güncellenmiş E1 raporu |
| 3 | 5–11 Oca | Veri hazırlığı: xFlickr&CO, TasvirEt (lisans doğrulaması), XM3600; R3\* ve morfoloji varyantlarının üretimi; Türkçe kavram sözlüğü ve `concept_emb.bin` | Değerlendirme setleri, sözlük |
| 4 | 12–18 Oca | İndeksleme alt sistemi: MediaScanner, ImagePreprocessor, ImageEncoder, VectorStore, ZeroShotTagger, artımlı eşitleme | Arka planda indeksleyen uygulama |
| 5 | 19–25 Oca | Sorgu alt sistemi: Türkçe normalizasyon, Yol A, Yol B, füzyon; arama ekranı | **MVP:** uçtan uca Türkçe arama |
| 6 | 26 Oca – 1 Şub | E2 (Türkçe doğruluk) ve E4 (morfoloji) — PC | Doğruluk tabloları (H4, H5) |
| 7 | 2–8 Şub | E3 (arama yolları) — PC + cihaz; füzyon parametresinin (α / RRF k) ayarı | nDCG@10 karşılaştırması (H6) |
| 8 | 9–15 Şub | E5 (ölçeklenme) ve E6 (indeksleme maliyeti) — Honor 400 | Gecikme, bellek, pil ölçümleri (H1–H3) |
| 9 | 16–22 Şub | E7 (Perfetto kanıtı); benzer fotoğraf, filtre ve indeks yönetimi ekranları | İz kayıtları, tamamlanmış uygulama |
| 10 | 23 Şub – 1 Mar | Sonuçların analizi, final raporu, demo videosu ve sunum | Final teslimi |

**Kilometre taşları:** K1 (1. hafta sonu) cihazda metin kodlayıcı çalışıyor · K2 (5. hafta sonu) MVP · K3 (8. hafta sonu) tüm cihaz ölçümleri tamam · K4 (10. hafta) final teslimi.

**Riskler ve önlemler.** Tokenizer taşıma hatası → PC ile token düzeyinde birim testleri. Görüntü int8 doğruluk kaybı → fp16 görüntü modeli (yalnızca indekslemede çalıştığı için boyut ikincil). MagicOS arka plan kısıtları → ön plan servisi ve pil optimizasyonu muafiyeti. Metin modelinin büyük boyutu (int8 129 MB) → kelime gömme tablosunun Türkçe + İngilizce alt kümesine budanması gelecek çalışma olarak değerlendirilecektir.

---

## 4. Referanslar

[1] A. Radford, J. W. Kim, C. Hallacy, A. Ramesh, G. Goh, S. Agarwal, G. Sastry, A. Askell, P. Mishkin, J. Clark, G. Krueger, I. Sutskever, "Learning Transferable Visual Models From Natural Language Supervision," *Proc. ICML*, PMLR 139, pp. 8748–8763, 2021.

[2] A. Dosovitskiy, L. Beyer, A. Kolesnikov, D. Weissenborn, X. Zhai, T. Unterthiner, M. Dehghani, M. Minderer, G. Heigold, S. Gelly, J. Uszkoreit, N. Houlsby, "An Image is Worth 16x16 Words: Transformers for Image Recognition at Scale," *Proc. ICLR*, 2021.

[3] F. Carlsson, P. Eisen, F. Rekathati, M. Sahlgren, "Cross-lingual and Multilingual CLIP," *Proc. LREC*, pp. 6848–6854, 2022.

[4] N. Reimers, I. Gurevych, "Making Monolingual Sentence Embeddings Multilingual using Knowledge Distillation," *Proc. EMNLP*, pp. 4512–4525, 2020.

[5] X. Zhai, B. Mustafa, A. Kolesnikov, L. Beyer, "Sigmoid Loss for Language Image Pre-Training," *Proc. ICCV*, pp. 11975–11986, 2023.

[6] M. Tschannen et al., "SigLIP 2: Multilingual Vision-Language Encoders with Improved Semantic Understanding, Localization, and Dense Features," arXiv:2502.14786, 2025.

[7] P. K. A. Vasu, H. Pouransari, F. Faghri, R. Vemulapalli, O. Tuzel, "MobileCLIP: Fast Image-Text Models through Multi-Modal Reinforced Training," *Proc. CVPR*, pp. 15963–15974, 2024.

[8] F. Faghri, P. K. A. Vasu, C. Koc, V. Shankar, A. T. Toshev, O. Tuzel, H. Pouransari, "MobileCLIP2: Improving Multi-Modal Reinforced Training," *Transactions on Machine Learning Research*, 2025.

[9] A. Yang, J. Pan, J. Lin, R. Men, Y. Zhang, J. Zhou, C. Zhou, "Chinese CLIP: Contrastive Vision-Language Pretraining in Chinese," arXiv:2211.01335, 2022.

[10] A. V. Thapliyal, J. Pont-Tuset, X. Chen, R. Soricut, "Crossmodal-3600: A Massively Multilingual Multimodal Evaluation Dataset," *Proc. EMNLP*, pp. 715–729, 2022.

[11] J. Johnson, M. Douze, H. Jégou, "Billion-Scale Similarity Search with GPUs," *IEEE Transactions on Big Data*, vol. 7, no. 3, pp. 535–547, 2021.

[12] Y. A. Malkov, D. A. Yashunin, "Efficient and Robust Approximate Nearest Neighbor Search Using Hierarchical Navigable Small World Graphs," *IEEE TPAMI*, vol. 42, no. 4, pp. 824–836, 2020.

[13] H. Jégou, M. Douze, C. Schmid, "Product Quantization for Nearest Neighbor Search," *IEEE TPAMI*, vol. 33, no. 1, pp. 117–128, 2011.

[14] G. V. Cormack, C. L. A. Clarke, S. Büttcher, "Reciprocal Rank Fusion Outperforms Condorcet and Individual Rank Learning Methods," *Proc. SIGIR*, pp. 758–759, 2009.

[15] E. Bugliarello, F. Liu, J. Pfeiffer, S. Reddy, D. Elliott, E. M. Ponti, I. Vulić, "IGLUE: A Benchmark for Transfer Learning across Modalities, Tasks, and Languages," *Proc. ICML*, PMLR 162, pp. 2370–2392, 2022.

[16] M. E. Ünal, B. Çıtamak, S. Yağcıoğlu, A. Erdem, E. Erdem, N. İkizler Cinbiş, R. Çakıcı, "TasvirEt: Görüntülerden Otomatik Türkçe Açıklama Oluşturma İçin Bir Denektaşı Veri Kümesi (TasvirEt: A Benchmark Dataset for Automatic Turkish Description Generation from Images)," *24. Sinyal İşleme ve İletişim Uygulamaları Kurultayı (SIU)*, Zonguldak, pp. 1977–1980, 2016.

[17] V. Sanh, L. Debut, J. Chaumond, T. Wolf, "DistilBERT, a Distilled Version of BERT: Smaller, Faster, Cheaper and Lighter," arXiv:1910.01108, 2019.

[18] B. Jacob, S. Kligys, B. Chen, M. Zhu, M. Tang, A. Howard, H. Adam, D. Kalenichenko, "Quantization and Training of Neural Networks for Efficient Integer-Arithmetic-Only Inference," *Proc. CVPR*, pp. 2704–2713, 2018.

[19] ONNX Runtime, Microsoft. https://onnxruntime.ai (erişim: 20.12.2026).

[20] LiteRT (eski adıyla TensorFlow Lite), Google AI Edge. https://ai.google.dev/edge/litert (erişim: 20.12.2026).

[21] ML Kit Image Labeling, Google. https://developers.google.com/ml-kit/vision/image-labeling (erişim: 20.12.2026).

[22] Android Developers, "NNAPI Migration Guide." https://developer.android.com/ndk/guides/neuralnetworks/migration-guide (erişim: 21.12.2026).

[23] Perfetto: System profiling, app tracing and trace analysis. https://perfetto.dev (erişim: 20.12.2026).

[24] greyovo, *PicQuery* (MIT lisansı), GitHub: https://github.com/greyovo/PicQuery. V1: v1.1.4, commit `4d2336cb797813643f78799a8c962ea3e841d484` (04.02.2025); V2: v2.1.1, commit `355497cd5e3328b35b3b4a810e74d4d06304831e` (12.10.2026). Erişim: 20.12.2026.

[25] mazzzystar, *Queryable* (iOS), GitHub: https://github.com/mazzzystar/Queryable (erişim: 20.12.2026).

[26] A. A. Akın, M. D. Akın, "Zemberek, an Open Source NLP Framework for Turkic Languages," *Structure*, vol. 10, pp. 1–5, 2007.

[27] M. Hodosh, P. Young, J. Hockenmaier, "Framing Image Description as a Ranking Task: Data, Models and Evaluation Metrics," *Journal of Artificial Intelligence Research*, vol. 47, pp. 853–899, 2013.

[28] T. Dalyan, E. B. Sönmez, B. D. Yılmaz, A. E. Demir, "Türkçe Dilinde Görüntü Altyazısı: Veritabanı ve Model," *Gazi Üniversitesi Mühendislik Mimarlık Fakültesi Dergisi*, vol. 35, no. 4, pp. 2089–2100, 2020. doi:10.17341/gazimmfd.597089

[29] S. B. Golech, S. B. Karacan, E. B. Sönmez, H. Ayral, "A Complete Human Verified Turkish Caption Dataset for MS COCO and Performance Evaluation with Well-Known Image Caption Models Trained Against It," *Proc. ICECCME*, pp. 1–6, 2022. doi:10.1109/ICECCME55909.2022.9988025

[30] NLLB Team, M. R. Costa-jussà et al., "No Language Left Behind: Scaling Human-Centered Machine Translation," arXiv:2207.04672, 2022.

[31] P. Young, A. Lai, M. Hodosh, J. Hockenmaier, "From Image Descriptions to Visual Denotations: New Similarity Metrics for Semantic Inference over Event Descriptions," *Transactions of the ACL*, vol. 2, pp. 67–78, 2014.

[32] T.-Y. Lin, M. Maire, S. Belongie, J. Hays, P. Perona, D. Ramanan, P. Dollár, C. L. Zitnick, "Microsoft COCO: Common Objects in Context," *Proc. ECCV*, pp. 740–755, 2014.

[33] A. Karpathy, L. Fei-Fei, "Deep Visual-Semantic Alignments for Generating Image Descriptions," *Proc. CVPR*, pp. 3128–3137, 2015.

[34] B. Zhou, A. Lapedriza, A. Khosla, A. Oliva, A. Torralba, "Places: A 10 Million Image Database for Scene Recognition," *IEEE TPAMI*, vol. 40, no. 6, pp. 1452–1464, 2018.

[35] K. Järvelin, J. Kekäläinen, "Cumulated Gain-Based Evaluation of IR Techniques," *ACM Transactions on Information Systems*, vol. 20, no. 4, pp. 422–446, 2002.

[36] PyTorch Image Models (timm), "vit_base_patch32_clip_224.openai" model kartı: 88,2 M parametre, 4,4 GMAC, 224×224. https://huggingface.co/timm/vit_base_patch32_clip_224.openai_ft_in1k (erişim: 21.12.2026).
