# Rapor notları

## Güncel durum (22 Aralık 2026)

Rapor resmi şablona (Proje_Mobil_26.pdf) göre yeniden düzenlendi.

- Dosyalar: `docs/rapor.docx` (teslim), `docs/rapor.pdf` (kontrol), `docs/rapor.md` (okuma kopyası).
- Düzenleme `docs/build/src.md` (metin) ve `docs/build/refs.py` (kaynaklar) üzerinden yapılır; `docs/build/make.sh` raporu yeniden üretir. Kaynak numaraları ilk geçiş sırasına göre otomatik verilir (`[@anahtar]`).
- Biçim: kapak (şablondaki düzen), İçindekiler, Times New Roman 12 (tablolar ve kaynakça dahil), tek satır aralığı, 2,5 cm kenar boşluğu, tüm sayfalarda ardışık numara.
- Uzunluk: toplam 11 sayfa; kapak ve İçindekiler hariç **9 sayfa** (sınır 10).
- Başlıklar şablonla birebir: 1, 1.1, 1.1.1–1.1.3, 1.2, 1.2.1–1.2.2, 2, 2.1, 3, 3.1, 4. Ayrı Özet ve Problem tanımı bölümleri kaldırıldı.
- (a)/(b) şablondaki anlamıyla yeniden yazıldı. (a): indeks hem vektör hem Türkçe etiket (FTS) tutuyor. (b): Yol A'da hiç model yok; Yol B'deki metin kodlayıcının neden ölçütle çelişmediği üç gerekçeyle savunuldu ve yalnızca Yol A ile çalışan "katı mod" taahhüt edildi.
- Bileşen çizeneği şablonun istediği gibi teknolojileri gösterecek şekilde yeniden çizildi. Ayrıca önceki tutarsızlıklar giderildi: tarih/albüm filtresi (`MetadataFilter`) eklendi, `SearchViewModel` sequence diyagramıyla aynı biçimde yolları yönetiyor, VectorStore'a `IndexingWorker` yazıyor.
- Sequence diyagramı yer darlığından rapora konmadı (`docs/diagrams/sequence_uc_zaman.puml` duruyor).
- Takvim: savunma (tahmini 29.12.2026) hedefli K0–K5.

## Eksik kalan noktalar

1. ~~Kapak~~ dolduruldu (22.12): 413152 – Ahmed Akif Koç, kahmedakif@gmail.com.
2. **Deney bulguları:** yalnızca E1 var. E2–E7 sonuçları telefon testlerinden sonra 1.1.3 ve 2.1'e eklenecek; raporda ölçülmemiş hiçbir değer sonuç olarak yazılmadı (hipotez ve varsayım olarak işaretli).
3. **Honor 400 donanım bilgisi** (SoC, RAM) raporda yok.
4. Final teslimi yok (vize yerine geçiyor); kodlar savunmaya kadar GitHub'a yüklenecek. Savunma tahmini 29.12.2026, kesinleşince takvim güncellenmeli.
5. **Uygulamada karşılanması gereken taahhütler:** "katı mod" (yalnızca Yol A), Perfetto dilimleri (`normalize`, `textEncode`, `similarity`, `topK`, `fusion`), `modelVersion` alanı.
6. **TasvirEt lisansı** doğrulanmadı.
7. **Kaynakça:** TasvirEt, Türkçe COCO (2), MobileCLIP2, NNAPI, timm künyeleri web'den doğrulandı; diğerleri bilinen künyelerden yazıldı.
8. Word'de metin değiştirilirse İçindekiler'e sağ tıklayıp "Alanı Güncelleştir" seçilmeli.
