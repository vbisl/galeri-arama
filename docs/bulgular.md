# Bulgular (uygulama ve deneyler)

Rapora sonradan işlenecek ölçümler. Kaynak dosyalar `ml/results/` altındadır.

## 22 Aralık 2026: model karşılaştırması (PC)
Veri: XM3600 (3.600 fotoğraf, 7.233 Türkçe ve 7.200 İngilizce açıklama); COCO val2017'den rastgele 1.000 fotoğraf ve
en az 3 ilgili fotoğrafı olan 75 Türkçe nesne adı. 3.000 pikselden (yaklaşık %1) küçük nesneler sayılmadı.
COCO kategorilerinin Türkçe karşılıkları elle yazıldı (`ml/coco_tr.txt`). İnce ayar yok.

| Model | Boyut (metin + görüntü) | XM3600 TR R@1 | R@10 | EN R@10 | COCO TR mAP | P@10 |
|---|---|---|---|---|---|---|
| CLIP B/32 + çok dilli metin, fp32 | 516 + 335 MB | 21,1 | 53,8 | 70,3 | 36,3 | 42,5 |
| Aynısı, int8 (uygulama 0.1) | 129 + 92 MB | 19,0 | 49,9 | 68,5 | 30,9 | 35,7 |
| SigLIP 2 base/16-224, fp32 | 1.501 MB (tek dosya) | 44,4 | 77,1 | 89,0 | 69,3 | 75,6 |
| SigLIP 2, dinamik int8 | 168 + 92 MB | 10,6 | 30,5 | 68,0 | 28,1 | 33,4 |
| **SigLIP 2, 8 bit blok nicemleme (uygulama 0.2)** | 180 + 104 MB | 44,3 | 76,9 | 89,0 | 69,1 | 75,4 |

- 0.1'deki zayıflığın ana nedeni modeldi. Yol A etiketleri tek başına zayıf (mAP 22,6) ama Hibrit'i bozmuyordu (32,1; Yol B 30,9).
- Klasik dinamik int8, SigLIP 2'yi bozuyor; ağırlıkları 32'lik bloklarla nicemlemek kaybı neredeyse sıfırlıyor.
- Metin sözlüğü 256.000 belirteçten 115.931'e indirildi. Latin harfli metinlerde belirteçleme değişmiyor; başka yazı sistemleri ve emoji desteklenmiyor.
- SigLIP 2'de Hibrit ile Yol B bu kısa istemlerde denk (mAP 68–69).
- H4 (TR/EN R@10 oranı en az 0,85): SigLIP 2 0,86; CLIP fp32 0,77.

## Benzerlik eşiği (`e3_esik_ve_fuzyon.json`)
Seçilen 0,075: kesinlik %69,9, duyarlılık %53,3; galeride aranan nesne hiç yokken 1.000 fotoğrafta medyan 1 yanlış sonuç.
"Daha az benzeyenleri de göster" 0,05: kesinlik %37,7, duyarlılık %75,0. Eşik aynı 75 istemde seçildi, bağımsız sette sınanmadı.

## Diğer
- ONNX Runtime Android 1.32 varsayılan olarak telemetri içerir; uygulamada kapatıldı ve internet izni kaldırıldı.
- Vektör 768 boyutlu fp16: 1.536 bayt/fotoğraf.
- APK: 0.1 = 282 MiB, 0.2 ve 0.3 = 345 MiB.
- Cihaz ölçümleri (Honor 400): aşağıda.

## Emülatör denemesi, sürüm 0.3 (`emulator_olcum.json`)
Android 15 x86_64 emülatörü, PC işlemcisinde 4 çekirdek, 300 COCO fotoğrafı. **Süreler telefon performansı olarak kullanılamaz**;
bu deneme yalnızca uygulamanın çalıştığını gösterir. Arama ve ölçüm ARM değil x86_64 derlemesiyle yapıldı.

- 300 fotoğrafın tamamı indekslendi, çözülemeyen yok.
- Metin modeli PC'deki fp32 modelle aynı sonucu veriyor: 7 Türkçe istemde belirteçler aynı, kosinüs en az 0,9999.
- E7: Perfetto izinde 5 yeni fotoğraf indekslenirken 5 görüntü kodlaması, ardından 2 sorguda 0 görüntü ve 2 metin kodlaması.
  Ölçümdeki tüm sorgularda da görüntü modeli açılışı ve çağrısı 0.
- Ekranda görülen hatalar 0.3'te giderildi: Hibrit'te yalnızca bir etiketi tutan alakasız fotoğraflar (artık benzerliği 0,05 altında kalan etiket
  sonucu elenir; "karda kayak yapan insanlar" 33 sonuçtan 16'ya indi), sekme değişince silinen arama metni.
- Kalan zayıflıklar: "insanlar" gibi genel etiketler hâlâ alakasız fotoğraf getirebiliyor; "kırmızı otobüs" istemi (Türkçe harfsiz yazıldı)
  iki sonuçtan birinde yanlış; galeride olmayan "denizaltı" için boş liste yerine 2 yanlış sonuç döndü.
- Bu eleme kuralının isabete etkisi 75 istemlik sette ayrıca ölçülmedi.

## Sürüm 0.4 ve 0.5
- 0.4: albüm seçimi. Tarama ve arama yalnızca seçilen albümlerde; seçimden çıkan fotoğrafların vektörleri silinmez, yeniden seçilince tekrar kodlanmaz.
- 0.5: yeni arayüz (örnek ve son aramalar, tam ekran görüntüleyici, benzerlerini bulma, okunur ölçüm özeti, koyu tema).
- Ölçüm dosyasında `son_indeksleme` son çalışmayı, `en_buyuk_indeksleme` en çok fotoğraf işleyen çalışmayı verir; hız için ikincisi kullanılmalı.
- 0.6: ana ekranda seçili albümlerin fotoğrafları galeri gibi gösterilir (indekslemeyi beklemez), Albümler sekmesi, yakınlaştırma, durdurulabilir ölçüm.
  Model, eşik ve sıralama 0.5 ile aynıdır.

## Honor 400 ölçümü, sürüm 0.5 (`honor400_olcum_0.5.json`)
22 Aralık 2026, HONOR DNY-NX9, SM7550 (Snapdragon 7 Gen 3), 8 çekirdek, 7,4 GB görünen RAM, Android 16. Rapordaki hızlar için kaynak budur.
İndekste 1.824 fotoğraf var; arama 400 fotoğraflık `galeri-test` albümünde yapıldı. Yöntem başına 10 ısınma ve 300 sorgu.

| Yöntem | Ortanca | p95 | p99 |
|---|---|---|---|
| Yol A (etiket) | 2,8 ms | 5,8 ms | 8,1 ms |
| Yol B (anlam) | 62,0 ms | 75,6 ms | 87,7 ms |
| Hibrit | 66,2 ms | 76,8 ms | 81,2 ms |

- Yol B süresinin neredeyse tamamı metin kodlama (61,3 ms). 400 vektörle benzerlik 0,5 ms.
- Metin modeli bellekte değilken ilk Yol B araması 632 ms.
- Benzerlik ve ilk 200'ü seçme, sentetik vektörlerle: 1.000 için 1,0 ms; 5.000 için 4,6 ms; 10.000 için 9,0 ms; 50.000 için 44,2 ms (ortanca). Artış doğrusal.
- İndeksleme: 233 fotoğraf 61,6 sn, 3,8 fotoğraf/sn. Bu hızla 1.000 fotoğraf yaklaşık 4,4 dakika. Fotoğraf başına kodlama 251 ms, ön işleme 51 ms
  (ön işleme paralel yürüdüğü için toplanmaz), etiketleme 0,8 ms.
- İndeks boyutu: 1.824 fotoğraf için vektörler 2,67 MiB (1.536 bayt/fotoğraf); etiket veritabanı dahil değil. Modeller 283 MiB, APK 345 MiB.
- Bellek (PSS): metin modeli yokken 286 MB, yüklüyken 459 MB; metin modelinin payı yaklaşık 173 MB.
- E7: 900'den fazla sorguda görüntü modeli açılışı 0, çağrısı 0.
- Doğruluk eşliği: 7 istemde belirteçler PC ile aynı, kosinüs en az 0,9999 (fp32 modele göre).

Sınırlar:
- Tek cihaz, tek çalıştırma. Uçak modu ve şarj durumu dosyada kayıtlı değil.
- İndeksleme hızı 233 fotoğraflık tek çalışmadan; termal durum 1 (hafif ısınma). Pil yüzdesi 58'de kaldı, bu kısa sürede tüketim çıkarılamaz.
- PSS değerine 0.5'te ekrandaki küçük resimler karışmış olabilir; iki değer arasındaki fark daha güvenilir. 0.6'da ölçümden önce boşaltılıyor.
- Cihazda isabet ölçülmedi; isabet sayıları PC ölçümüdür.

## Hipotezlerin durumu (`rapor-taslak.md`)
- H1 (10.000 fotoğrafta p95: Yol B < 200 ms, Yol A < 50 ms): Yol B için destekleniyor ama **tahmin**: ölçülen p95 75,6 ms + 10.000 vektörde benzerlik p95 9,5 ms, yaklaşık 85 ms.
  Yol A 10.000 fotoğrafta ölçülmedi (1.824 kayıtlı indekste 5,8 ms).
- H2 (en çok 1,5 KB/görüntü): vektör tek başına tam 1.536 bayt (1,5 KiB); etiketlerle birlikte sınırın biraz üstünde. Etiket veritabanı ayrıca ölçülmedi.
- H3 (nicemlemede Recall@10 kaybı < 2 puan): blok nicemlemede sağlandı (77,1 → 76,9). Dinamik int8'de sağlanmadı (77,1 → 30,5).
- H4 (TR/EN en az 0,85): SigLIP 2 ile sağlandı (0,86).
- H5 (çok dilli model, çeviri sonrası aramaya denk): **sınanmadı**.
- H6 (Hibrit tekil yollardan iyi): desteklenmedi. Hibrit mAP 68–69, Yol B 69,1. nDCG@10 ölçülmedi.
