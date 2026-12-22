<!-- Bu dosya docs/build/make.sh ile üretilir; düzenleme için docs/build/src.md -->

# 1. Kullanılması Planlanan Algoritmalar ve Yazılım Mimarileri

Projenin amacı, Android galerisindeki fotoğrafların Türkçe doğal dil istemleriyle ("sahilde köpekler", "karlı dağda çadır") tamamen cihaz üzerinde ve çevrimdışı aranmasıdır. Önerilen çözümün temel ilkesi, **pahalı görsel analizin yalnızca indeksleme zamanında yapılması**, sorgu zamanında ise hiçbir görüntü modelinin ve ML Kit gibi bir servisin çalıştırılmamasıdır. Sistem üç zamana ayrılır:

1. **Derleme zamanı (PC, bir kez):** ~1–5 bin ifadelik Türkçe kavram sözlüğü çok dilli metin kodlayıcıdan geçirilir; elde edilen kavram vektörleri (`concept_emb.bin`, K×512, fp16) uygulamaya paketlenir.
2. **İndeksleme zamanı (cihaz, arka plan):** Her fotoğraf bir kez CLIP görüntü kodlayıcısından geçirilir; 512 boyutlu vektörü fp16 olarak saklanır ve kavram vektörleriyle çarpılarak zero-shot Türkçe etiketler üretilir.
3. **Sorgu zamanı (ön plan):** İstem Türkçe normalizasyondan geçer. **Yol A** kavram sözlüğü ve tam metin araması (FTS) ile hiç model çalıştırmadan sonuç üretir; **Yol B** yalnızca istemi metin kodlayıcıyla vektöre çevirip saklı vektörlerle kosinüs benzerliği hesaplar. İki listenin sıralaması füzyonla birleştirilir.

## 1.1. Önerilen Yöntemin Geliştirilmesi/Yeniden Kullanımı

### 1.1.1. Literatür Taraması ve Aday Yöntemler

Galeride içerik tabanlı arama için yedi yaklaşım ailesi incelenmiştir. Tablo 1 bunları şablonda verilen iki özgünlük ölçütüne göre karşılaştırır: **(a)** fotoğrafların önceden analiz edilip Türkçe istemlerle eşleşebilen bir indeks oluşturulması, **(b)** arama sırasında ML Kit gibi araçların dinamik kullanımına ihtiyaç duyulmaması.

Table: **Tablo 1.** Aday yöntemlerin karşılaştırılması

| # | Yaklaşım | (a) | (b) | Zayıflık |
|---|---|---|---|---|
| A | EXIF, tarih, dosya adı | ✗ | ✓ | İçerik analizi yok; yalnızca taban çizgisi |
| B | ML Kit Image Labeling [1] + Türkçe sözlük | ✓ | ✓\* | ~400 sabit İngilizce etiket; bileşik istem yok |
| C | Altyazı üretimi (BLIP [2]) → çeviri → metin indeksi | ✓ | ✓ | Cihazda çok ağır; hatalar birikir |
| D | İkili kodlayıcı CLIP [3] (PicQuery [4]) | ✓ | ~ | Türkçe yok; Çince için sorguda çeviri modeli |
| E | Sorguyu TR→EN çevir + İngilizce CLIP | ✓ | ✗ | Sorguda ayrı bir çeviri modeli gerekir |
| F | Çok dilli CLIP (damıtılmış metin kodlayıcı) [5, 6] | ✓ | ~ | Sorguda metin modeli çalışır; Türkçe başarımı ölçülmeli |
| G | Bulut API | ✗ | ✗ | Gizlilik; çevrimdışı değil |

\* Yalnızca ML Kit indeksleme zamanında çalıştırılırsa. ~ : sorguda görüntü analizi yok, yalnızca istemi kodlayan bir metin modeli var.

**CLIP ve çok dilli genişletmeleri.** CLIP [3], 400 milyon görüntü–metin çifti üzerinde karşıtsal öğrenmeyle eğitilmiş, görüntü ve metni ortak bir vektör uzayına eşleyen ikili kodlayıcı bir modeldir; görüntü kolu Vision Transformer [7] mimarisindedir. İngilizce metin kolu Türkçe istemleri anlamlı biçimde kodlayamaz. Reimers ve Gurevych [5], İngilizce bir öğretmen modelin cümle vektörlerini çok dilli bir öğrenciye bilgi damıtma yoluyla aktarmayı önermiştir; `clip-ViT-B-32-multilingual-v1` modeli bu yöntemle CLIP ViT-B/32 metin uzayına hizalanmış, Türkçe dahil 50'den fazla dili destekleyen bir DistilmBERT [8] öğrencisidir. M-CLIP [6] aynı fikri daha büyük XLM-R ile uygular; SigLIP [9] ve SigLIP 2 [10] güçlü çok dilli seçenekler sunar ancak mobil bütçe için büyüktür; MobileCLIP [11] ve MobileCLIP2 [12] mobil için optimize edilmiştir ancak yalnızca İngilizcedir.

**PicQuery.** Şablonda referans gösterilen PicQuery [4] (MIT lisansı) depodan incelenmiştir. V1 (v1.1.4, Kotlin + Compose) OpenAI CLIP (int8) ya da MobileCLIP'i ONNX Runtime ile çalıştırır; görüntüleri önceden vektörler, sorguda metin kodlayıcı + benzerlik + top-K uygular; Çince istemleri **ML Kit Translate** ile İngilizceye çevirir. V2 (v2.1.1, Flutter) MobileCLIP2-S0 kullanır ve Çince için cihazda ayrı bir çeviri modeli çalıştırır. Yani PicQuery çok dilliliği yaklaşım E ile çözer; iOS'taki Queryable [13] de aynı ön-indeksleme fikrine dayanır.

**Seçim: F + B-benzeri hibrit (Yol A + Yol B).** Gerekçeler: açık sözcük dağarcığı, Türkçenin çeviri olmadan doğrudan desteklenmesi, mobil uygulanabilirlik, gizlilik ve Yol A sayesinde sıfır-ML, açıklanabilir bir sorgu yolu. Seçilen bileşenler:

- **Görüntü kodlayıcı:** `openai/clip-vit-base-patch32` (görüntü kolu + projeksiyon).
- **Metin kodlayıcı:** `sentence-transformers/clip-ViT-B-32-multilingual-v1` (DistilmBERT + ortalama havuzlama + Dense 768→512).
- **Çalışma zamanı:** ONNX Runtime Android [14] (CPU/XNNPACK), alternatif LiteRT [15]. NNAPI Android 15'te kullanımdan kaldırıldığı için [16] kullanılmayacaktır.
- **Vektör araması:** mmap fp16 vektörler üzerinde kaba kuvvet arama; HNSW [17] ve FAISS [18] karşılaştırma için.
- **Füzyon:** Reciprocal Rank Fusion (RRF) [19] ve ağırlıklı (α) skor birleştirme.
- **Türkçe normalizasyon:** İ/ı ve büyük–küçük harf dönüşümü, ek ayırma; gerekirse Zemberek [20].

**Yeniden kullanım.** Modeller ince ayar yapılmadan (zero-shot) yeniden kullanılır. Modeller ONNX'e dışa aktarılmış ve dinamik int8 nicemleme [21] uygulanmıştır. Dönüşüm doğrulaması (E1) yapılmıştır; ONNX çıktıları PyTorch çıktılarıyla kosinüs benzerliği üzerinden karşılaştırılmıştır (Tablo 2).

Table: **Tablo 2.** E1 dönüşüm doğrulaması (PC; Python 3.11.9, onnxruntime 1.32)

| Model | Boyut | En düşük kosinüs | Ortalama kosinüs |
|---|---|---|---|
| Metin fp32 | 515,6 MB | 1,00000 | 1,00000 |
| Metin int8 | 129,3 MB | 0,98485 | 0,99404 |
| Görüntü fp32 | 335,3 MB | 1,00000 | 1,00000 |
| Görüntü int8 | 84,5 MB | 0,94632 | 0,96416 |

fp32 dönüşümü kayıpsızdır. Metin kodlayıcının int8 sürümü 4 kat küçülmeyle yüksek benzerliği korur. Görüntü kodlayıcıda int8 kaybı belirgindir; görüntü modeli yalnızca indekslemede çalıştığından burada fp16 ve kanal başına nicemleme denenecek, sıralama doğruluğuna etkisi E2/E3'te ölçülecektir.

### 1.1.2. Veri Setleri

Hiçbir modelde ince ayar yapılmayacağından veriler yalnızca değerlendirme içindir. Veri setleri rollerine göre seçilmiştir (Tablo 3); bunların tamamının kullanılması zorunlu değildir, R1 ve R3\* asgari settir.

Table: **Tablo 3.** Değerlendirilen veri setleri ve seçilme nedenleri

| Rol | Veri seti | Seçilme nedeni |
|---|---|---|
| R1 Türkçe doğruluk | xFlickr&CO (IGLUE) [22] | İnsan yazımı Türkçe altyazılar; standart kıyas |
| R1 | TasvirEt [23] (Flickr8k [24]) | Görüntü başına 2 Türkçe altyazı; 6k/1k/1k bölme |
| R1' TR↔EN | XM3600 [25] | 3.600 görüntü, 36 dil; aynı görüntüde TR/EN kıyası |
| Yedek | Türkçe MS COCO [26, 27] | İnsan doğrulamalı Türkçe COCO altyazıları |
| Gümüş | flickr30k-turkish | NLLB-200 [28] makine çevirisi; yalnızca ek kıyas |
| R2 Taban | Flickr30k [29], COCO [30] Karpathy 5k [31] | Literatürle kıyas, ONNX/int8 doğrulaması |
| R3\* Galeri istemi | COCO 80 kategori + Places365 [32] → Türkçe | Kısa, çok-ilgili sorgular; otomatik morfoloji varyantları (kedi/kediler/kedili) |
| R4 Ölçeklenme | Etiketsiz havuz: 1k/5k/10k/50k görüntü | Yalnızca hız ve bellek ölçümü |

Altyazı setleri "bir altyazı → bir doğru görüntü" yapısındadır; galeri aramasındaki kısa ve çok-ilgili sorguları temsil etmedikleri için R3\* kurgulanmıştır. CLIP'in eğitim verisi açık olmadığından test görüntülerinin eğitimde görülmüş olma riski vardır; bu nedenle yorumlar aynı model üzerindeki göreli karşılaştırmalara dayandırılacaktır. TasvirEt'in lisansı kullanım öncesinde doğrulanacaktır.

### 1.1.3. Deneyler ve Performans Ölçüm Yöntemleri

PC deneyleri Python/ONNX Runtime ile, cihaz deneyleri Honor 400 üzerinde yapılacaktır. Tek cihazın sınırlılığını telafi etmek için 1/2/4 iş parçacığıyla ölçüm alınacaktır. Deneyler Tablo 4'te özetlenmiştir.

Table: **Tablo 4.** Deney planı

| # | Deney | Veri | Karşılaştırma | Ortam |
|---|---|---|---|---|
| E1 | Dönüşüm doğrulaması (yapıldı) | R2 | PyTorch / ONNX fp32 / int8 | PC |
| E2 | Türkçe doğruluk | R1, R1' | Çok dilli CLIP (TR), CLIP (EN), çeviri sonrası CLIP | PC |
| E3 | Arama yolları | R3\* | Taban / Yol A / Yol B / hibrit | PC + cihaz |
| E4 | Morfoloji | R3\* varyant | Normalizasyon açık / kapalı | PC |
| E5 | Ölçeklenme | R4 | Kaba kuvvet fp32/fp16/int8, HNSW | Cihaz |
| E6 | İndeksleme maliyeti | R4 | Thread sayısı, tam / artımlı | Cihaz |
| E7 | Sorguda görüntü analizi yok | — | Yol A / Yol B izleri (Perfetto) | Cihaz |

**Metrikler.** Doğruluk: Recall@1/5/10 ve MRR (altyazı setleri); nDCG@10 [33], mAP ve P@10 (R3\*); Türkçe/İngilizce başarım oranı. Hız: sorgu gecikmesinin p50/p95/p99 değerleri; normalizasyon, metin kodlama, benzerlik ve top-K adımlarına ayrıştırılmış, soğuk ve sıcak başlangıç ayrı. Kaynak: görüntü başına indeks boyutu (fp16 için 1 KB), model/APK boyutu, tepe RAM (PSS), indeksleme hızı (görüntü/s), 1.000 görüntü başına pil tüketimi.

**Protokol.** Uçak modu, sabit parlaklık, pil %50'nin üzerinde; 10 ısınma sorgusu ardından 100 sorgu × 3 tekrar. Zaman `SystemClock.elapsedRealtimeNanos()`, bellek `Debug.MemoryInfo` ile ölçülür.

**Hipotezler.** H1: 10 bin fotoğrafta sıcak sorgu p95 gecikmesi Yol B için <200 ms, Yol A için <50 ms. H2: indeks ≤1,5 KB/görüntü. H3: int8 nicemleme Recall@10'da <2 puan kayıp. H4: XM3600'de TR/EN Recall oranı ≥0,85. H5: çok dilli kodlayıcı, çeviri sonrası CLIP ile benzer doğruluk verir. H6: hibrit arama, tekil yollardan yüksek nDCG@10 verir.

## 1.2. Yazılım Çözümü

### 1.2.1. Kullanım (Use-Case) Çizeneği

![](diagrams/use_case.png){width=15.5cm}

**Şekil 1.** Use-case çizeneği

Birincil aktör *Kullanıcı*dır. *MediaStore* (sistem aktörü) galerideki ekleme/silme değişikliklerini bildirir; *Zamanlayıcı/WorkManager* (zaman aktörü) indekslemeyi cihaz şarjda ve boştayken tetikler. **İndeksleme** paketindeki *Galeriyi indeksle* ve *Değişiklikleri eşitle* durumları *Görüntüyü vektörle* durumunu içerir; tam indeksleme ayrıca *Türkçe etiket ata* durumunu içerir. **Arama** paketinde *Türkçe istemle ara* her zaman *İstemi normalize et* ve *Benzerliğe göre sırala* durumlarını içerir; *Sözlük dışı istemi kodla (Yol B)*, *Tarih/albüm filtrele* ve *Sonucu görüntüle/paylaş* bu durumu koşullu genişletir. *Benzer fotoğraf bul*, seçilen fotoğrafın indeksteki vektörünü sorgu olarak kullandığı için model çalıştırmaz. Test sürecinde E3–E7 deneyleri bu kullanım durumları üzerinden yürütülür. Çizeneğin temel mesajı, görüntü analizi içeren durumların yalnızca indeksleme paketinde bulunmasıdır.

### 1.2.2. Yazılım Bileşen (Component) Çizeneği

![](diagrams/component.png){width=16cm}

**Şekil 2.** Kullanılan teknolojileri içeren bileşen çizeneği

Uygulama Kotlin ile yazılacaktır. **UI** katmanı Jetpack Compose, **Sunum** katmanı AndroidX ViewModel ve Kotlin Flow kullanır; `SearchViewModel` sorgu akışını yönetir. **Sorgu alt sistemi** `TurkishQueryNormalizer`, Yol A için `ConceptMatcher`, Yol B için `TextEncoder` (ONNX Runtime) ve `WordPieceTokenizer`, `VectorSearcher`, `MetadataFilter` ve `ResultFusion` bileşenlerinden oluşur. **İndeksleme alt sistemi** WorkManager [34] üzerinde çalışan `IndexingWorker`, MediaStore API'sini kullanan `MediaScanner`, `ImagePreprocessor`, `ImageEncoder` (ONNX Runtime, CLIP ViT-B/32) ve `ZeroShotTagger` bileşenlerini içerir. **Veri** katmanı Room + FTS4 [35] veritabanı, mmap fp16 `VectorStore` ve model/sözlük dosyalarından oluşur.

**Mimari değişmez kuralı:** `ImageEncoder` bileşenine yalnızca İndeksleme alt sistemi bağımlıdır; Sorgu alt sisteminden ona giden hiçbir ok yoktur ve ML Kit çizenekte yer almaz. Başlıca teknik riskler: WordPiece tokenizer'ın (~119 bin girdilik sözlük, İ/ı dahil) Kotlin'e birebir taşınması; ONNX grafiğinin havuzlama ve Dense katmanını içerdiğinin doğrulanması; model değiştiğinde eski vektörleri geçersiz kılmak için indekse `modelVersion` alanı eklenmesi.

# 2. Özgünlük

## 2.1. Çözüm için Geliştirilen Yöntemler ve Özgünlüğe Katkısı

**Ölçüt (a): önceden analiz edilmiş, Türkçe istemle eşleşen indeks.** Her fotoğraf indeksleme zamanında bir kez analiz edilir ve indekste iki ayrı temsil oluşturulur: (i) Türkçe istemlerin doğrudan kodlandığı ortak uzayda 512 boyutlu bir görüntü vektörü; (ii) görüntü vektörünün Türkçe kavram vektörleriyle çarpılmasıyla (`v_i · Cᵀ`, eşik/top-k) üretilen **Türkçe etiketler**, Room FTS tablosunda. Böylece indeks iki yoldan Türkçe istemle eşleşir: etiketler üzerinden kelime düzeyinde (Yol A), vektörler üzerinden anlam düzeyinde (Yol B). Artımlı eşitleme yalnızca yeni ya da değişen fotoğrafları işler.

**Ölçüt (b): aramada ML Kit gibi araçların dinamik kullanılmaması.** Sorgu sırasında hiçbir fotoğraf bir görüntü modelinden ya da ML Kit'ten geçirilmez. Yol A'da hiç model çalışmaz: istem normalize edilir, sözlük kavramlarıyla eşlenir ve FTS sorgusu yapılır. Yol B'de çalışan tek model, istemi vektöre çeviren metin kodlayıcıdır. Bu ölçütle çelişmez, çünkü (1) fotoğrafları değil yalnızca istemi işler ve maliyeti galerinin boyutundan bağımsız olarak sorgu başına tek çağrıdır; (2) ML Kit gibi harici ya da dinamik indirilen bir servis değil, uygulamaya gömülü sabit bir modeldir; (3) isteğe bağlıdır: uygulama, ölçütün en katı yorumu için **yalnızca Yol A** ile çalışan bir "katı mod" sunacaktır. ML Kit'in sorguda kullanılmamasının üç nedeni vardır: kapalı kümesi (~400 sabit İngilizce etiket) bileşik istemleri ifade edemez; Türkçe istemi bu etiketlerle eşlemek ayrı bir çeviri modeli gerektirir; etiketler sorguda üretilirse her sorgu N fotoğrafın analizini gerektirir.

**Karmaşıklık.** N fotoğraf sayısı, d = 512 olmak üzere ViT-B/32 görüntü kodlaması görüntü başına ~4,4 GMAC (~8,8 GFLOP) [36] tutar ve indekslemede bir kez, O(N) olarak ödenir. Zero-shot etiketleme K = 5 bin kavram için görüntü başına 2,56 M MAC'tir (kodlamanın ~%0,06'sı). Sorguda Yol A O(log N + m) FTS araması, Yol B ise tek metin kodlaması + O(N·d) nokta çarpımıdır: N = 10 bin için 5,12 M MAC, yani tek bir görüntü kodlamasının yaklaşık binde biri. Görüntü analizini sorguda yapan bir tasarımda ise gecikme ≈ N·t olur (t: görüntü başına kodlama süresi; t = 20 ms varsayımıyla 10 bin fotoğrafta ≈ 200 s). t'nin Honor 400'deki gerçek değeri E6 ile ölçülecektir.

**İz düzeyinde kanıt (E7).** Ölçüt (b) yalnızca tasarım düzeyinde iddia edilmeyecek, cihazda kanıtlanacaktır. Yol A ve Yol B sorguları sırasında Perfetto [37] izi alınacak ve `Trace.beginSection` ile `normalize`, `textEncode`, `similarity`, `topK`, `fusion` dilimleri işaretlenecektir. İzde görüntü modeline ait bir ONNX Runtime oturumu hiç görülmemeli, görüntü modeli dosyası okunmamalı ve süreç belleği görüntü modeli boyutu kadar artmamalıdır; Yol A izinde hiçbir ONNX oturumu oluşturulmamalıdır.

Table: **Tablo 5.** PicQuery [4] ile karşılaştırma

| Boyut | PicQuery V1 / V2 | Bu çalışma |
|---|---|---|
| Çok dillilik | ZH → çeviri (ML Kit Translate / cihazda MT modeli) → EN | Çeviri yok; Türkçe doğrudan ortak uzaya kodlanır |
| Sorguda çalışan modeller | Metin kodlayıcı (+ çeviri modeli) | Yol A: hiç model yok; Yol B: yalnızca metin kodlayıcı |
| Sorgu yolu | Tek yol: vektör + top-K | Yol A + Yol B hibrit, RRF/α füzyonu |
| Açıklanabilirlik | Yalnızca benzerlik skoru | Yol A sonuçları Türkçe etiketlerle gerekçelendirilir |
| Türkçe morfoloji | Gerekmez (EN/ZH) | Normalizasyon (İ/ı, ek ayırma); E4 ile ölçülür |
| Değerlendirme | Yöntemi belirtilmemiş hız iddiası | Ayrıştırılmış gecikme, bellek, pil, E7 izi; Türkçe test düzeneği |

**Özgün katkılar.** (1) Görüntü analizini sorgudan yapısal olarak ayıran üç zamanlı mimari ve bunun cihazda iz düzeyinde kanıtı; (2) Türkçe kavram sözlüğü + zero-shot etiketleme ile sıfır-ML sorgu yolu ve açık sözcük yolunun hibriti; (3) Türkçe morfolojiye duyarlı sorgu normalizasyonu ve etkisinin ölçümü; (4) mobil galeri araması için hazır veri setlerinin rol tabanlı birleşiminden oluşan Türkçe değerlendirme düzeneği. E2'deki "çeviri sonrası CLIP" kolu PicQuery'nin yaklaşımını temsil eder; H5 iki yaklaşımın doğrulukta denk olup olmadığını sınar.

# 3. Proje Takvimi

## 3.1. Kilometre Taşları ve Tarihleri

Proje vize yerine geçmektedir; ön rapordan sonra kaynak kodlar savunma tarihine kadar GitHub'a yüklenecek ve proje savunmada sunulacaktır. Savunma tarihi henüz kesinleşmemiştir; takvim 29 Aralık 2026 tahminine göre hazırlanmıştır. Önce uçtan uca çalışan bir sürüm (MVP) çıkarılacak, deneyler bu sürüm üzerinde koşulacaktır.

Table: **Tablo 6.** Kilometre taşları

| # | Tarih | Kilometre taşı | Doğrulama ölçütü |
|---|---|---|---|
| K0 | 21.12.2026 | Ön rapor; model dönüşümü (E1) | 4 ONNX modeli doğrulandı |
| K1 | 23.12.2026 | **MVP:** Android iskeleti, ONNX Runtime, Kotlin tokenizer, indeksleme ve sorgu alt sistemleri | Uçtan uca Türkçe arama; cihazdaki metin vektörü PC ile aynı (kosinüs > 0,999) |
| K2 | 24.12.2026 | PC doğruluk deneyleri (E2–E4) | Recall/mAP/nDCG tabloları |
| K3 | 26.12.2026 | Telefonda kurulum ve cihaz deneyleri (E5–E7) | Gecikme, bellek, pil ölçümleri; sorguda görüntü modeli çağrısı yok |
| K4 | 28.12.2026 | Kaynak kodların GitHub'a yüklenmesi; README, demo videosu, sunum | Kod, README ve demo GitHub'da |
| K5 | ~29.12.2026 | Proje savunması (tarih kesinleşmedi) | Canlı demo ve deney sonuçları |

Başlıca riskler ve önlemler: tokenizer taşıma hatasına karşı PC ile token düzeyinde birim testleri; görüntü int8 doğruluk kaybına karşı fp16 görüntü modeli; MagicOS arka plan kısıtlarına karşı ön plan servisi ve pil optimizasyonu muafiyeti.

# 4. Referanslar

::: {custom-style="Referans"}
[1] ML Kit Image Labeling, Google. https://developers.google.com/ml-kit/vision/image-labeling (erişim: 20.12.2026).
:::

::: {custom-style="Referans"}
[2] J. Li, D. Li, C. Xiong, S. Hoi, "BLIP: Bootstrapping Language-Image Pre-training for Unified Vision-Language Understanding and Generation," *Proc. ICML*, PMLR 162, pp. 12888–12900, 2022.
:::

::: {custom-style="Referans"}
[3] A. Radford, J. W. Kim, C. Hallacy, A. Ramesh, G. Goh, S. Agarwal, G. Sastry, A. Askell, P. Mishkin, J. Clark, G. Krueger, I. Sutskever, "Learning Transferable Visual Models From Natural Language Supervision," *Proc. ICML*, PMLR 139, pp. 8748–8763, 2021.
:::

::: {custom-style="Referans"}
[4] greyovo, *PicQuery* (MIT lisansı). https://github.com/greyovo/PicQuery — V1: v1.1.4, commit 4d2336c (04.02.2025); V2: v2.1.1, commit 355497c (12.10.2026) (erişim: 20.12.2026).
:::

::: {custom-style="Referans"}
[5] N. Reimers, I. Gurevych, "Making Monolingual Sentence Embeddings Multilingual using Knowledge Distillation," *Proc. EMNLP*, pp. 4512–4525, 2020.
:::

::: {custom-style="Referans"}
[6] F. Carlsson, P. Eisen, F. Rekathati, M. Sahlgren, "Cross-lingual and Multilingual CLIP," *Proc. LREC*, pp. 6848–6854, 2022.
:::

::: {custom-style="Referans"}
[7] A. Dosovitskiy vd., "An Image is Worth 16x16 Words: Transformers for Image Recognition at Scale," *Proc. ICLR*, 2021.
:::

::: {custom-style="Referans"}
[8] V. Sanh, L. Debut, J. Chaumond, T. Wolf, "DistilBERT, a Distilled Version of BERT: Smaller, Faster, Cheaper and Lighter," arXiv:1910.01108, 2019.
:::

::: {custom-style="Referans"}
[9] X. Zhai, B. Mustafa, A. Kolesnikov, L. Beyer, "Sigmoid Loss for Language Image Pre-Training," *Proc. ICCV*, pp. 11975–11986, 2023.
:::

::: {custom-style="Referans"}
[10] M. Tschannen vd., "SigLIP 2: Multilingual Vision-Language Encoders with Improved Semantic Understanding, Localization, and Dense Features," arXiv:2502.14786, 2025.
:::

::: {custom-style="Referans"}
[11] P. K. A. Vasu, H. Pouransari, F. Faghri, R. Vemulapalli, O. Tuzel, "MobileCLIP: Fast Image-Text Models through Multi-Modal Reinforced Training," *Proc. CVPR*, pp. 15963–15974, 2024.
:::

::: {custom-style="Referans"}
[12] F. Faghri, P. K. A. Vasu, C. Koc, V. Shankar, A. T. Toshev, O. Tuzel, H. Pouransari, "MobileCLIP2: Improving Multi-Modal Reinforced Training," *Transactions on Machine Learning Research*, 2025.
:::

::: {custom-style="Referans"}
[13] mazzzystar, *Queryable* (iOS). https://github.com/mazzzystar/Queryable (erişim: 20.12.2026).
:::

::: {custom-style="Referans"}
[14] ONNX Runtime, Microsoft. https://onnxruntime.ai (erişim: 20.12.2026).
:::

::: {custom-style="Referans"}
[15] LiteRT, Google AI Edge. https://ai.google.dev/edge/litert (erişim: 20.12.2026).
:::

::: {custom-style="Referans"}
[16] Android Developers, "NNAPI Migration Guide." https://developer.android.com/ndk/guides/neuralnetworks/migration-guide (erişim: 21.12.2026).
:::

::: {custom-style="Referans"}
[17] Y. A. Malkov, D. A. Yashunin, "Efficient and Robust Approximate Nearest Neighbor Search Using Hierarchical Navigable Small World Graphs," *IEEE TPAMI*, c. 42, s. 4, pp. 824–836, 2020.
:::

::: {custom-style="Referans"}
[18] J. Johnson, M. Douze, H. Jégou, "Billion-Scale Similarity Search with GPUs," *IEEE Transactions on Big Data*, c. 7, s. 3, pp. 535–547, 2021.
:::

::: {custom-style="Referans"}
[19] G. V. Cormack, C. L. A. Clarke, S. Büttcher, "Reciprocal Rank Fusion Outperforms Condorcet and Individual Rank Learning Methods," *Proc. SIGIR*, pp. 758–759, 2009.
:::

::: {custom-style="Referans"}
[20] A. A. Akın, M. D. Akın, "Zemberek, an Open Source NLP Framework for Turkic Languages," 2007. https://github.com/ahmetaa/zemberek-nlp
:::

::: {custom-style="Referans"}
[21] B. Jacob vd., "Quantization and Training of Neural Networks for Efficient Integer-Arithmetic-Only Inference," *Proc. CVPR*, pp. 2704–2713, 2018.
:::

::: {custom-style="Referans"}
[22] E. Bugliarello, F. Liu, J. Pfeiffer, S. Reddy, D. Elliott, E. M. Ponti, I. Vulić, "IGLUE: A Benchmark for Transfer Learning across Modalities, Tasks, and Languages," *Proc. ICML*, PMLR 162, pp. 2370–2392, 2022.
:::

::: {custom-style="Referans"}
[23] M. E. Ünal, B. Çıtamak, S. Yağcıoğlu, A. Erdem, E. Erdem, N. İkizler Cinbiş, R. Çakıcı, "TasvirEt: Görüntülerden Otomatik Türkçe Açıklama Oluşturma İçin Bir Denektaşı Veri Kümesi," *24. Sinyal İşleme ve İletişim Uygulamaları Kurultayı (SIU)*, pp. 1977–1980, 2016.
:::

::: {custom-style="Referans"}
[24] M. Hodosh, P. Young, J. Hockenmaier, "Framing Image Description as a Ranking Task: Data, Models and Evaluation Metrics," *Journal of Artificial Intelligence Research*, c. 47, pp. 853–899, 2013.
:::

::: {custom-style="Referans"}
[25] A. V. Thapliyal, J. Pont-Tuset, X. Chen, R. Soricut, "Crossmodal-3600: A Massively Multilingual Multimodal Evaluation Dataset," *Proc. EMNLP*, pp. 715–729, 2022.
:::

::: {custom-style="Referans"}
[26] T. Dalyan, E. B. Sönmez, B. D. Yılmaz, A. E. Demir, "Türkçe Dilinde Görüntü Altyazısı: Veritabanı ve Model," *Gazi Üniv. Müh. Mim. Fak. Dergisi*, c. 35, s. 4, pp. 2089–2100, 2020.
:::

::: {custom-style="Referans"}
[27] S. B. Golech, S. B. Karacan, E. B. Sönmez, H. Ayral, "A Complete Human Verified Turkish Caption Dataset for MS COCO and Performance Evaluation with Well-Known Image Caption Models Trained Against It," *Proc. ICECCME*, pp. 1–6, 2022.
:::

::: {custom-style="Referans"}
[28] NLLB Team, M. R. Costa-jussà vd., "No Language Left Behind: Scaling Human-Centered Machine Translation," arXiv:2207.04672, 2022.
:::

::: {custom-style="Referans"}
[29] P. Young, A. Lai, M. Hodosh, J. Hockenmaier, "From Image Descriptions to Visual Denotations," *Transactions of the ACL*, c. 2, pp. 67–78, 2014.
:::

::: {custom-style="Referans"}
[30] T.-Y. Lin vd., "Microsoft COCO: Common Objects in Context," *Proc. ECCV*, pp. 740–755, 2014.
:::

::: {custom-style="Referans"}
[31] A. Karpathy, L. Fei-Fei, "Deep Visual-Semantic Alignments for Generating Image Descriptions," *Proc. CVPR*, pp. 3128–3137, 2015.
:::

::: {custom-style="Referans"}
[32] B. Zhou, A. Lapedriza, A. Khosla, A. Oliva, A. Torralba, "Places: A 10 Million Image Database for Scene Recognition," *IEEE TPAMI*, c. 40, s. 6, pp. 1452–1464, 2018.
:::

::: {custom-style="Referans"}
[33] K. Järvelin, J. Kekäläinen, "Cumulated Gain-Based Evaluation of IR Techniques," *ACM TOIS*, c. 20, s. 4, pp. 422–446, 2002.
:::

::: {custom-style="Referans"}
[34] Android Developers, "WorkManager." https://developer.android.com/topic/libraries/architecture/workmanager (erişim: 22.12.2026).
:::

::: {custom-style="Referans"}
[35] Android Developers, "Room" ve SQLite FTS4. https://developer.android.com/training/data-storage/room (erişim: 22.12.2026).
:::

::: {custom-style="Referans"}
[36] PyTorch Image Models (timm), "vit_base_patch32_clip_224.openai" model kartı. https://huggingface.co/timm/vit_base_patch32_clip_224.openai_ft_in1k (erişim: 21.12.2026).
:::

::: {custom-style="Referans"}
[37] Perfetto: System profiling, app tracing and trace analysis. https://perfetto.dev (erişim: 20.12.2026).
:::

