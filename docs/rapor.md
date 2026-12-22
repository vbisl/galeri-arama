<!-- Bu dosya docs/build/make.sh ile üretilir; düzenleme için docs/build/src.md -->

# 1. Kullanılması Planlanan Algoritmalar ve Yazılım Mimarileri

Projenin amacı, Android galerisindeki fotoğrafların Türkçe doğal dil istemleriyle ("sahilde köpekler", "karlı dağda çadır") tamamen cihaz üzerinde ve çevrimdışı aranmasıdır. Çözümün temel ilkesi, **pahalı görsel analizin yalnızca indeksleme zamanında yapılması**, sorgu zamanında ise hiçbir görüntü modelinin ve ML Kit gibi bir servisin çalıştırılmamasıdır. Sistem üç zamana ayrılır:

1. **Derleme zamanı (PC, bir kez):** 420 kavramlık Türkçe kavram sözlüğü metin kodlayıcıdan geçirilir; kavram vektörleri (`concept_emb.bin`, 420×768, fp16) uygulamaya paketlenir.
2. **İndeksleme zamanı (cihaz, arka plan):** Her fotoğraf bir kez SigLIP 2 görüntü kodlayıcısından geçirilir; 768 boyutlu vektörü fp16 olarak saklanır ve kavram vektörleriyle çarpılarak en fazla 8 Türkçe etiket üretilir.
3. **Sorgu zamanı (ön plan):** İstem Türkçe normalizasyondan geçer. **Yol A** kavram sözlüğü ve tam metin araması (FTS) ile hiç model çalıştırmadan sonuç üretir; **Yol B** yalnızca istemi metin kodlayıcıyla vektöre çevirip saklı vektörlerle kosinüs benzerliği hesaplar. **Hibrit** mod iki listeyi ağırlıklı füzyonla birleştirir.

Bu yöntem Kotlin ile bir Android uygulaması olarak gerçeklenmiş (sürüm 0.5) ve Honor 400 telefonda ölçülmüştür. Aşağıda yapılmış deneyler **ölçüldü**, henüz yapılmamış olanlar **planlandı** olarak ayrıca belirtilmiştir.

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
| F | Damıtılmış çok dilli metin kodlayıcı + CLIP [5, 6] | ✓ | ~ | Türkçe başarımı zayıf çıktı (Tablo 4) |
| F' | Doğrudan çok dilli eğitilmiş SigLIP 2 [7] | ✓ | ~ | Modeller büyük; nicemleme şart |
| G | Bulut API | ✗ | ✗ | Gizlilik; çevrimdışı değil |

\* Yalnızca ML Kit indeksleme zamanında çalıştırılırsa. ~ : sorguda görüntü analizi yok, yalnızca istemi kodlayan bir metin modeli var.

**İkili kodlayıcılar.** CLIP [3], görüntü ve metni karşıtsal öğrenmeyle ortak bir vektör uzayına eşleyen, görüntü kolu Vision Transformer [8] olan bir modeldir; İngilizce metin kolu Türkçe istemleri kodlayamaz. Reimers ve Gurevych [5] İngilizce bir öğretmenin cümle vektörlerini çok dilli bir öğrenciye bilgi damıtmayla aktarmıştır; `clip-ViT-B-32-multilingual-v1` bu yöntemle CLIP metin uzayına hizalanmış bir DistilmBERT [9] öğrencisidir. M-CLIP [6] aynı fikri XLM-R ile uygular. SigLIP [10] karşıtsal kaybı sigmoid kaybıyla değiştirir; SigLIP 2 [7] çok dilli veriyle eğitilmiştir ve Türkçeyi doğrudan destekler. MobileCLIP [11] ve MobileCLIP2 [12] mobil için optimize edilmiştir ancak yalnızca İngilizcedir.

**PicQuery.** Şablonda referans gösterilen PicQuery [4] (MIT lisansı) depodan incelenmiştir. V1 (Kotlin + Compose) OpenAI CLIP ya da MobileCLIP'i ONNX Runtime ile çalıştırır, görüntüleri önceden vektörler, sorguda metin kodlayıcı + benzerlik + top-K uygular ve Çince istemleri **ML Kit Translate** ile İngilizceye çevirir. V2 (Flutter) MobileCLIP2-S0 ve cihazda ayrı bir çeviri modeli kullanır. Yani PicQuery çok dilliliği yaklaşım E ile çözer; iOS'taki Queryable [13] de aynı ön-indeksleme fikrine dayanır.

**Seçim ve gerekçe.** Başlangıçta F (CLIP ViT-B/32 + damıtılmış metin kodlayıcı) seçilmiş, ancak Türkçe karşılaştırmada (Tablo 4) zayıf kalınca F' (SigLIP 2 base/16-224 [14]) yaklaşımına geçilmiştir. Yöntem, F' ile B-benzeri bir sözlük yolunun hibritidir (Yol A + Yol B). Bileşenler:

- **Model:** SigLIP 2 base/16-224, görüntü ve metin kodlayıcı ayrı ONNX dosyaları, 768 boyutlu ortak uzay.
- **Çalışma zamanı:** ONNX Runtime Android 1.32 [15] (CPU). NNAPI Android 15'te kullanımdan kaldırıldığı için [16] kullanılmadı. ONNX Runtime'ın telemetrisi kapatıldı, uygulamadan internet izni kaldırıldı.
- **Belirteçleyici:** SigLIP 2'nin 256.000 belirteçlik sözlüğü Kotlin'e taşındı ve Latin harfli belirteçlere (115.931) budandı; Latin harfli metinlerde belirteçleme değişmez.
- **Vektör araması:** mmap fp16 vektörler üzerinde kaba kuvvet kosinüs + yığın tabanlı top-K; HNSW [17] ve FAISS [18] gerekmedi (bkz. 1.1.3).
- **Füzyon:** ağırlıklı Reciprocal Rank Fusion (RRF) [19].
- **Türkçe normalizasyon:** İ/ı'ya duyarlı küçük harf, kesme işaretinden sonraki ekin atılması, sözlük kılavuzlu ek ayırma (çoğul, iyelik, durum, -lı/-sız; ünsüz yumuşaması ve ünlü uyumu denetimi).

**Yeniden kullanım ve nicemleme.** Model ince ayar yapılmadan (zero-shot) yeniden kullanılır. Klasik dinamik int8 nicemleme [20] SigLIP 2'yi bozmuş (Türkçe R@10 77,1 → 30,5); ağırlıkların 32'lik bloklar hâlinde 8 bit nicemlenmesi ise kaybı neredeyse sıfırlamıştır (76,9). Uygulamadaki modeller 180 MB (metin) + 104 MB (görüntü) boyutundadır; APK 345 MiB'dir.

### 1.1.2. Veri Setleri

Hiçbir modelde ince ayar yapılmadığından veriler yalnızca değerlendirme içindir. Değerlendirilen setler Tablo 2'de verilmiştir; deneylerde **kullanılanlar** XM3600 ve COCO'dur.

Table: **Tablo 2.** Değerlendirilen veri setleri ve seçilme nedenleri

| Veri seti | Durum | Seçilme nedeni |
|---|---|---|
| XM3600 [21] | Kullanıldı | 3.600 fotoğraf; aynı fotoğrafa insan yazımı Türkçe (7.233) ve İngilizce (7.200) açıklama, TR/EN kıyası |
| COCO val2017 [22] → Türkçe | Kullanıldı | Rastgele 1.000 fotoğraf; en az 3 ilgili fotoğrafı olan 75 Türkçe nesne adı; galeri tipi kısa, çok-ilgili sorgu |
| Etiketsiz havuz 1k–50k | Kullanıldı | Yalnızca hız ölçümü (ölçeklenme) |
| xFlickr&CO [23], TasvirEt [24] | Yedek | İnsan yazımı Türkçe altyazılar; XM3600 yeterli olduğundan kullanılmadı |
| Türkçe MS COCO [25, 26] | Yedek | İnsan doğrulamalı Türkçe COCO altyazıları |

COCO sorgu setinde kategori adlarının Türkçe karşılıkları elle yazılmış, 3.000 pikselden (fotoğrafın ~%1'i) küçük nesneler ilgili sayılmamıştır. 75 istemin 53'ü Yol A sözlüğünde bulunmaktadır. Altyazı setleri "bir açıklama → bir doğru fotoğraf" yapısındadır ve Recall@K ile ölçülür; COCO seti ise galerideki kısa ve çok-ilgili sorguları temsil eder. CLIP ve SigLIP'in eğitim verisi açık olmadığından sızıntı riski vardır; yorumlar göreli karşılaştırmalara dayandırılmıştır.

### 1.1.3. Deneyler ve Performans Ölçüm Yöntemleri

**Metrikler.** Doğruluk: Recall@1/10 (XM3600), mAP ve P@10 [27] (COCO); kesinlik/duyarlılık (eşik). Hız: sorgu gecikmesinin p50/p95/p99 değerleri, normalizasyon, metin kodlama, benzerlik, top-K ve füzyon adımlarına ayrıştırılmış. Kaynak: indeks bayt/fotoğraf, model/APK boyutu, PSS bellek, indeksleme hızı, pil ve termal durum. Cihaz ölçümleri uygulamadaki ölçüm ekranından JSON olarak dışa aktarılır; zaman `elapsedRealtimeNanos()`, bellek `Debug.MemoryInfo` ile ölçülür.

Table: **Tablo 3.** Deneyler ve durumları

| # | Deney | Durum |
|---|---|---|
| E1 | ONNX dönüşümü ve nicemleme doğrulaması | Ölçüldü (PC) |
| E2 | Türkçe doğruluk, model karşılaştırması (XM3600, COCO) | Ölçüldü (PC) |
| E3 | Arama yolları, benzerlik eşiği ve füzyon ağırlığı (COCO) | Ölçüldü (PC) |
| E4 | Türkçe morfoloji normalizasyonunun etkisi | Planlandı |
| E5 | Ölçeklenme (1k–50k vektör) | Ölçüldü (Honor 400) |
| E6 | İndeksleme maliyeti (hız, pil, ısı) | Hız ölçüldü (Honor 400); pil ölçülemedi |
| E7 | Sorguda görüntü analizi yok | Ölçüldü (Honor 400 + emülatör) |

Table: **Tablo 4.** E2: model karşılaştırması (PC, ince ayar yok)

| Model | Boyut (metin + görüntü) | TR R@1 | TR R@10 | EN R@10 | mAP | P@10 |
|---|---|---|---|---|---|---|
| CLIP B/32 + çok dilli metin, fp32 | 516 + 335 MB | 21,1 | 53,8 | 70,3 | 36,3 | 42,5 |
| Aynısı, int8 (uyg. 0.1) | 129 + 92 MB | 19,0 | 49,9 | 68,5 | 30,9 | 35,7 |
| SigLIP 2 base/16, fp32 | 1.501 MB | 44,4 | 77,1 | 89,0 | 69,3 | 75,6 |
| SigLIP 2, dinamik int8 | 168 + 92 MB | 10,6 | 30,5 | 68,0 | 28,1 | 33,4 |
| **SigLIP 2, 8 bit blok (uyg. 0.2+)** | 180 + 104 MB | **44,3** | **76,9** | **89,0** | **69,1** | **75,4** |

**E2 sonuçları.** R@K: XM3600; mAP ve P@10: COCO. SigLIP 2, Türkçe R@10'da CLIP tabanlı çözümü 23 puan, COCO mAP'de 33 puan geçmiştir. Türkçe/İngilizce R@10 oranı SigLIP 2'de 0,86, CLIP'te 0,77'dir.

**E3 sonuçları.** Yalnızca vektör araması (Yol B) mAP 69,1'dir. Yol A tek başına zayıftır (fotoğraf başına 4,6 etiket, etiket kesinliği %64,0, mAP 35,9); Hibrit (Yol A ağırlığı 0,5) mAP 68,2 ile Yol B'ye denktir. CLIP'te ise Hibrit Yol B'yi geçmişti (36,9'a karşı 36,3). Benzerlik eşiği 0,075 seçilmiştir: kesinlik %69,9, duyarlılık %53,3; aranan nesne galeride yokken 1.000 fotoğrafta medyan 1 yanlış sonuç döner. "Daha az benzeyenleri göster" seçeneği eşiği 0,05'e indirir (kesinlik %37,7, duyarlılık %75,0). Eşik aynı 75 istemde seçilmiş, bağımsız bir sette sınanmamıştır.

**Cihaz deneyleri (E5–E7).** Ölçümler Honor 400 (Qualcomm SM7550, 8 çekirdek, Android 16, sistemin bildirdiği 7.398 MB RAM) üzerinde, uygulama sürümü 0.5 ile yapılmıştır (Tablo 5). Galeride 1.824 fotoğraf indekslidir; sorgu ölçümleri seçili albümlerdeki 400 fotoğraf üzerinde, her yol için 300 sorguyla yapılmıştır. Ölçeklenme satırı yalnızca benzerlik + top-K adımını 1.000–50.000 sentetik vektörde ölçer; uçtan uca sorgu süresi için buna metin kodlaması eklenir. İndeksleme değerleri 233 fotoğraflık bir artımlı tura aittir. Tur 62 saniye sürdüğünden pil göstergesi değişmemiştir (%58); bu, 1.000 fotoğraf başına pil tüketiminin ölçüldüğü anlamına gelmez. İndeksleme sırasındaki tepe bellek ölçülmemiştir.

Table: **Tablo 5.** Honor 400 ölçümleri (sürüm 0.5)

| Ölçüm | Değer |
|---|---|
| Yol A sorgu p50 / p95 / p99 | 2,8 / 5,8 / 8,1 ms |
| Yol B sorgu p50 / p95 (sıcak); metin kodlama medyanı | 62,0 / 75,6 ms; 61,3 ms |
| Yol B ilk sorgu (model açılışı dahil) | 632 ms |
| Hibrit sorgu p50 / p95 | 66,2 / 76,8 ms |
| Benzerlik + top-K, 1.000 / 10.000 / 50.000 vektör (p50) | 1,0 / 9,0 / 44,2 ms |
| İndeksleme hızı; görüntü kodlama ortalaması | 3,8 fotoğraf/s; 251 ms/fotoğraf |
| İndeks boyutu | 2.803.200 B / 1.824 fotoğraf ≈ 1.536 B (768 × fp16) |
| PSS bellek: metin modeli yokken / yüklüyken | 286 / 459 MB |
| Sorgularda görüntü modeli açılışı / çağrısı (900 sorgu) | 0 / 0 |
| Uygulamadaki metin modeli ile PC fp32 (7 istem) | Belirteçler aynı, kosinüs ≥ 0,99995 |

**Hipotezler.** H1 (10 bin fotoğrafta sıcak p95: Yol B <200 ms, Yol A <50 ms): Yol B için karşılanıyor; ayrı ölçülen iki adımdan tahminle metin kodlama p95 (~76 ms) + 10 bin vektörde benzerlik p95 (9,5 ms) ≈ 85 ms. Yol A yalnızca 400 fotoğrafta ölçülmüştür (p95 5,8 ms); 10 bin fotoğrafta doğrudan ölçülmemiştir. H2 (≤1,5 KB/fotoğraf): 1,5 KiB (1.536 B) olarak karşılandı; 1,5 KB = 1.500 B okunursa 36 B aşılır. H3 (nicemleme kaybı R@10'da <2 puan): blok nicemlemeyle karşılandı (−0,2), dinamik int8 ile karşılanmadı. H4 (TR/EN ≥0,85): SigLIP 2 ile karşılandı (0,86). H5 (çok dilli kodlayıcı ≈ çeviri sonrası CLIP): çeviri kolu kurulmadığından sınanmadı. H6 (Hibrit > tekil yollar): SigLIP 2'de desteklenmedi.

## 1.2. Yazılım Çözümü

### 1.2.1. Kullanım (Use-Case) Çizeneği

![](diagrams/use_case.png){width=15cm}

**Şekil 1.** Use-case çizeneği (sürüm 0.5)

Birincil aktör *Kullanıcı*dır; *WorkManager* (zaman aktörü) ve *MediaStore* (sistem aktörü) indekslemeyi tetikler. Kullanıcı önce medya izni verir ve taranacak *albümleri seçer*; tarama ve arama yalnızca seçili albümlerde yapılır, seçimden çıkan fotoğrafların vektörleri silinmez. *Galeriyi indeksle* artımlıdır ve *Görüntüyü vektörle* ile *Türkçe etiket ata* durumlarını içerir. *Türkçe istemle ara* her zaman normalizasyon ve eşiğe göre sıralama içerir; kullanıcı arama yolunu (Hibrit, Yol A, Yol B) seçebilir ve eşiği gevşetebilir. Sonuç tam ekran görüntülenir, paylaşılır ya da galeride açılır; buradan *Benzer fotoğrafları bul* kayıtlı vektörü sorgu olarak kullanır ve hiçbir model çalıştırmaz. Test sürecinde *Ölçüm özetini al* E5–E7 ölçümlerini çalıştırıp JSON olarak paylaşır.

### 1.2.2. Yazılım Bileşen (Component) Çizeneği

![](diagrams/component.png){width=16cm}

**Şekil 2.** Kullanılan teknolojileri içeren bileşen çizeneği (sürüm 0.5)

**UI** katmanı Jetpack Compose ve Material 3 ile yazılmıştır (arama, tam ekran görüntüleyici, albüm seçimi, ölçüm ekranı). **Sunum** katmanında tek bir `MainViewModel` (AndroidX ViewModel + Kotlin Flow) vardır. **Sorgu alt sistemi**nin merkezinde, üç arama yolunu ve benzer fotoğraf aramasını yöneten `SearchEngine` bulunur; normalizasyon, kavram sözlüğü, SigLIP 2 metin kodlayıcı (ONNX Runtime) ve BPE belirteçleyici, vektör araması ve füzyon ayrı bileşenlerdir. **İndeksleme alt sistemi** WorkManager [28] üzerinde ön plan servisi olarak çalışan `IndexingWorker`, MediaStore API'sini kullanan `MediaScanner`, ön işleme, SigLIP 2 görüntü kodlayıcı (ONNX Runtime) ve `ZeroShotTagger`dan oluşur. **Veri** katmanı Room + FTS4 [29], yalnızca sona eklenen fp16 vektör dosyası, model/sözlük dosyaları ve ayarlardan oluşur.

**Mimari değişmez kuralı:** `ImageEncoder` bileşenine yalnızca İndeksleme alt sistemi bağımlıdır; `SearchEngine`'in bulunduğu paket görüntü modelini içe aktarmaz ve ML Kit kullanılmaz. Ölçüm bileşeni yalnızca görüntü modelinin açılış ve çağrı sayaçlarını okur. Model değiştiğinde (`modelVersion`) eski indeks bütünüyle geçersiz sayılıp yeniden oluşturulur.

# 2. Özgünlük

## 2.1. Çözüm için Geliştirilen Yöntemler ve Özgünlüğe Katkısı

**Ölçüt (a): önceden analiz edilmiş, Türkçe istemle eşleşen indeks.** Her fotoğraf indeksleme zamanında bir kez analiz edilir ve indekste iki temsil oluşturulur: (i) Türkçe istemlerin doğrudan kodlandığı ortak uzayda 768 boyutlu bir vektör; (ii) vektörün 420 Türkçe kavram vektörüyle çarpılmasıyla (`v_i · Cᵀ`, eşik 0,07, en fazla 8) üretilen **Türkçe etiketler**, Room FTS tablosunda. İndeks Türkçe istemle iki yoldan eşleşir: etiketler üzerinden kelime düzeyinde (Yol A) ve vektörler üzerinden anlam düzeyinde (Yol B). İndeksleme artımlıdır; yalnızca yeni ya da değişen fotoğraflar kodlanır.

**Ölçüt (b): aramada ML Kit gibi araçların dinamik kullanılmaması.** Sorgu sırasında hiçbir fotoğraf bir görüntü modelinden ya da ML Kit'ten geçirilmez. Yol A'da hiç model çalışmaz: istem normalize edilir, sözlükle eşlenir ve FTS sorgusu yapılır; Honor 400 ölçümünde Yol A sorgularından sonra metin modeli belleğe hiç yüklenmemiştir. Yol B'de çalışan tek model, istemi vektöre çeviren metin kodlayıcıdır. Bu ölçütle çelişmez, çünkü (1) fotoğrafları değil yalnızca istemi işler ve maliyeti galerinin boyutundan bağımsız olarak sorgu başına tek çağrıdır; (2) ML Kit gibi harici ya da dinamik indirilen bir servis değil, uygulamaya gömülü sabit bir modeldir; (3) isteğe bağlıdır: kullanıcı ölçütün en katı yorumu için **Yol A** modunu seçebilir. ML Kit sorguda kullanılmaz, çünkü kapalı kümesi (~400 İngilizce etiket) bileşik istemleri ifade edemez, Türkçe istemi bu etiketlerle eşlemek bir çeviri modeli gerektirir ve etiketler sorguda üretilirse her sorgu N fotoğrafın analizini gerektirir.

**Karmaşıklık.** N fotoğraf sayısı, d = 768 olmak üzere SigLIP 2 base/16 görüntü kodlaması 224 piksellik girişte yaklaşık 17 GMAC tutar (ViT-B/16 değeri [30]) ve indekslemede bir kez, O(N) olarak ödenir. Zero-shot etiketleme 420 kavram için görüntü başına 0,32 M MAC'tir (kodlamanın ~%0,002'si). Sorguda Yol A, O(log N + m) bir FTS aramasıdır; Yol B tek metin kodlaması + O(N·d) nokta çarpımıdır: N = 10 bin için 7,7 M MAC, yani tek bir görüntü kodlamasının ~%0,05'i. Görüntü analizini sorguda yapan bir tasarımda gecikme ≈ N·t olur (t: fotoğraf başına kodlama süresi). Honor 400'de t ≈ 251 ms ölçülmüştür; böyle bir tasarımda 10 bin fotoğraflık tek bir sorgu ~42 dakika sürerdi. Önerilen tasarımda aynı maliyet indekslemede bir kez ödenir ve sorgu p95 süresi ~76 ms'dir.

**Çalışma zamanı kanıtı (E7).** Ölçüt (b) yalnızca tasarımla iddia edilmemiş, ölçülmüştür. `ImageEncoder` her açılışta ve her çağrıda bir sayaç artırır; ölçüm ekranı tüm sorgu ölçümlerinden önce ve sonra bu sayaçları okur. Honor 400'de 900 sorguda (her yoldan 300) görüntü modeli **0 kez açılmış, 0 kez çağrılmıştır**; Yol A sorgularından sonra metin modeli de belleğe yüklenmemiştir. Telefon bilgisayara bağlanamadığından iz kaydı telefonda alınamamıştır; sorgu adımları `Trace.beginSection` ile işaretlidir ve emülatörde alınan Perfetto [31] izinde 5 fotoğraf indekslenirken 5 görüntü kodlaması, ardından 2 sorguda 0 görüntü ve 2 metin kodlaması görülmüştür.

Table: **Tablo 6.** PicQuery [4] ile karşılaştırma

| Boyut | PicQuery V1 / V2 | Bu çalışma |
|---|---|---|
| Çok dillilik | ZH → çeviri (ML Kit Translate / cihazda MT modeli) → EN | Çeviri yok; Türkçe doğrudan ortak uzaya kodlanır |
| Sorguda çalışan modeller | Metin kodlayıcı (+ çeviri modeli) | Yol A: hiç model yok; Yol B: yalnızca metin kodlayıcı |
| Sorgu yolu | Tek yol: vektör + top-K | Yol A, Yol B ve Hibrit; benzerlik eşiği |
| Açıklanabilirlik | Yalnızca benzerlik skoru | Yol A sonuçları Türkçe etiketlerle gerekçelendirilir |
| Türkçe morfoloji | Gerekmez (EN/ZH) | Sözlük kılavuzlu ek ayırma |
| Kanıt | Yöntemi belirtilmemiş hız iddiası | Ayrıştırılmış gecikme, bellek, model çağrı sayaçları; Türkçe doğruluk ölçümü |

**Özgün katkılar.** (1) Görüntü analizini sorgudan yapısal olarak ayıran üç zamanlı mimari ve bunun çalışma zamanı sayaçlarıyla kanıtı; (2) Türkçe kavram sözlüğü + zero-shot etiketlemeyle sıfır-ML sorgu yolu ve açık sözcük yolunun hibriti; (3) Türkçe galeri araması için model seçiminin ölçüme dayandırılması: damıtılmış çok dilli CLIP yerine SigLIP 2 ve doğruluğu koruyan blok nicemleme; (4) Türkçe morfolojiye duyarlı sorgu normalizasyonu.

**Bilinen zayıflıklar.** "İnsanlar" gibi genel etiketler alt sıralara alakasız fotoğraf karıştırabilmektedir; galeride bulunmayan bir nesne (ör. "denizaltı") için boş liste yerine birkaç yanlış sonuç dönebilmektedir. Hibrit, SigLIP 2'de Yol B'ye üstünlük sağlamamıştır; Yol A'nın değeri doğruluktan çok hız, açıklanabilirlik ve modelsiz çalışmasındadır. Başka yazı sistemleri ve emoji desteklenmemektedir.

# 3. Proje Takvimi

## 3.1. Kilometre Taşları ve Tarihleri

Proje vize yerine geçmektedir; ön rapordan sonra kaynak kodlar savunma tarihine kadar GitHub'a yüklenecek ve proje savunmada sunulacaktır. Savunma tarihi kesinleşmemiştir (tahmini 29 Aralık 2026).

Table: **Tablo 7.** Kilometre taşları

| # | Tarih | Kilometre taşı | Durum |
|---|---|---|---|
| K0 | 21.12.2026 | Ön rapor; CLIP modellerinin ONNX dönüşümü | Tamamlandı |
| K1 | 22.12.2026 | MVP: indeksleme, Yol A/B/Hibrit, emülatörde çalışma (0.1–0.3) | Tamamlandı |
| K2 | 22.12.2026 | Model karşılaştırması, SigLIP 2'ye geçiş, eşik ve füzyon (E1–E3) | Tamamlandı |
| K3 | 22.12.2026 | Albüm seçimi, yeni arayüz, benzer fotoğraf (0.4–0.5); telefonda deneme | Tamamlandı |
| K4 | 22.12.2026 | Honor 400 ölçümleri (E5–E7) | Tamamlandı |
| K4' | 26.12.2026 | Morfoloji deneyi (E4) | Planlandı |
| K5 | 28.12.2026 | Kaynak kodların GitHub'a yüklenmesi, README, demo | Planlandı |
| K6 | ~29.12.2026 | Proje savunması | Planlandı |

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
[7] M. Tschannen vd., "SigLIP 2: Multilingual Vision-Language Encoders with Improved Semantic Understanding, Localization, and Dense Features," arXiv:2502.14786, 2025.
:::

::: {custom-style="Referans"}
[8] A. Dosovitskiy vd., "An Image is Worth 16x16 Words: Transformers for Image Recognition at Scale," *Proc. ICLR*, 2021.
:::

::: {custom-style="Referans"}
[9] V. Sanh, L. Debut, J. Chaumond, T. Wolf, "DistilBERT, a Distilled Version of BERT: Smaller, Faster, Cheaper and Lighter," arXiv:1910.01108, 2019.
:::

::: {custom-style="Referans"}
[10] X. Zhai, B. Mustafa, A. Kolesnikov, L. Beyer, "Sigmoid Loss for Language Image Pre-Training," *Proc. ICCV*, pp. 11975–11986, 2023.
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
[14] Google, "google/siglip2-base-patch16-224" model kartı, Hugging Face. https://huggingface.co/google/siglip2-base-patch16-224 (erişim: 22.12.2026).
:::

::: {custom-style="Referans"}
[15] ONNX Runtime, Microsoft. https://onnxruntime.ai (erişim: 20.12.2026).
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
[20] B. Jacob vd., "Quantization and Training of Neural Networks for Efficient Integer-Arithmetic-Only Inference," *Proc. CVPR*, pp. 2704–2713, 2018.
:::

::: {custom-style="Referans"}
[21] A. V. Thapliyal, J. Pont-Tuset, X. Chen, R. Soricut, "Crossmodal-3600: A Massively Multilingual Multimodal Evaluation Dataset," *Proc. EMNLP*, pp. 715–729, 2022.
:::

::: {custom-style="Referans"}
[22] T.-Y. Lin vd., "Microsoft COCO: Common Objects in Context," *Proc. ECCV*, pp. 740–755, 2014.
:::

::: {custom-style="Referans"}
[23] E. Bugliarello, F. Liu, J. Pfeiffer, S. Reddy, D. Elliott, E. M. Ponti, I. Vulić, "IGLUE: A Benchmark for Transfer Learning across Modalities, Tasks, and Languages," *Proc. ICML*, PMLR 162, pp. 2370–2392, 2022.
:::

::: {custom-style="Referans"}
[24] M. E. Ünal, B. Çıtamak, S. Yağcıoğlu, A. Erdem, E. Erdem, N. İkizler Cinbiş, R. Çakıcı, "TasvirEt: Görüntülerden Otomatik Türkçe Açıklama Oluşturma İçin Bir Denektaşı Veri Kümesi," *24. Sinyal İşleme ve İletişim Uygulamaları Kurultayı (SIU)*, pp. 1977–1980, 2016.
:::

::: {custom-style="Referans"}
[25] T. Dalyan, E. B. Sönmez, B. D. Yılmaz, A. E. Demir, "Türkçe Dilinde Görüntü Altyazısı: Veritabanı ve Model," *Gazi Üniv. Müh. Mim. Fak. Dergisi*, c. 35, s. 4, pp. 2089–2100, 2020.
:::

::: {custom-style="Referans"}
[26] S. B. Golech, S. B. Karacan, E. B. Sönmez, H. Ayral, "A Complete Human Verified Turkish Caption Dataset for MS COCO and Performance Evaluation with Well-Known Image Caption Models Trained Against It," *Proc. ICECCME*, pp. 1–6, 2022.
:::

::: {custom-style="Referans"}
[27] K. Järvelin, J. Kekäläinen, "Cumulated Gain-Based Evaluation of IR Techniques," *ACM TOIS*, c. 20, s. 4, pp. 422–446, 2002.
:::

::: {custom-style="Referans"}
[28] Android Developers, "WorkManager." https://developer.android.com/topic/libraries/architecture/workmanager (erişim: 22.12.2026).
:::

::: {custom-style="Referans"}
[29] Android Developers, "Room" ve SQLite FTS4. https://developer.android.com/training/data-storage/room (erişim: 22.12.2026).
:::

::: {custom-style="Referans"}
[30] PyTorch Image Models (timm), "vit_base_patch16_224" model kartı: 86,6 M parametre, 16,9 GMAC, 224×224. https://huggingface.co/timm/vit_base_patch16_224.augreg2_in21k_ft_in1k (erişim: 22.12.2026).
:::

::: {custom-style="Referans"}
[31] Perfetto: System profiling, app tracing and trace analysis. https://perfetto.dev (erişim: 20.12.2026).
:::

