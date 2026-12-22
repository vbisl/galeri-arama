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

## 0.5 bulgularıyla güncelleme (22 Aralık 2026, gece)

- Kaynak: `docs/bulgular.md`, `ml/results/*.json`, `android/` (0.5).
- Model SigLIP 2 base/16-224 (8 bit blok nicemleme) olarak değiştirildi; Tablo 1, model seçimi, karmaşıklık (d = 768, ~17 GMAC), PicQuery tablosu ve çizenekler buna göre.
- Yapılan / planlanan deneyler Tablo 3'te ayrıldı. E1–E3 ölçüldü (PC). E5–E7 yalnızca emülatörde; emülatör süreleri telefon performansı olarak yazılmadı.
- E7 kanıtı: görüntü modeli açılış/çağrı sayaçları + emülatörde Perfetto izi.
- Use-case ve bileşen çizenekleri koddaki 0.5 hâline getirildi (albüm seçimi, arama yolu seçimi, eşik gevşetme, benzer fotoğraf, ölçüm ekranı). Tarih filtresi kodda olmadığı için çıkarıldı.
- CLIP XM3600 TR R@10: fp32 53,8, int8 (uygulama 0.1) 49,9. İki değer de doğru, farklı model sürümlerine ait.
- Uzunluk: gövde 10 sayfa (sınırda). Honor 400 değerleri Tablo 5'teki "bekleniyor" hücrelerine yazılacak; sayfa sayısı değişmemeli.

## Honor 400 ölçümü işlendi (22 Aralık 2026, 23:02 ölçümü)

- Tablo 5 artık yalnızca Honor 400 değerlerini içeriyor (emülatör sütunu kaldırıldı; emülatör yalnızca Perfetto izi için anılıyor).
- H1: Yol B için iki ayrı ölçümden tahminle ~85 ms (karşılanıyor); Yol A 10 bin fotoğrafta doğrudan ölçülmedi. H2: 1.536 B = 1,5 KiB, 1,5 KB (1.500 B) okunursa 36 B aşım; raporda ikisi de yazılı.
- İndeksleme 233 fotoğraflık tura ait; pil 62 sn'lik turda değişmedi, 1.000 fotoğraf başına pil ölçülmüş sayılmadı; tepe bellek yok. Bunlar raporda belirtildi.

## Eksik kalan noktalar

1. **E4 (morfoloji)** yapılmadı; planlandı olarak duruyor.
2. **Pil tüketimi** ve indeksleme sırasında tepe bellek ölçülmedi.
3. **H5** (çeviri sonrası CLIP ile kıyas) sınanmadı.
4. Eşik (0,075) aynı 75 istemde seçildi, bağımsız sette sınanmadı (raporda belirtildi).
5. Savunma tarihi kesinleşince Tablo 7 güncellenmeli.
6. Sequence diyagramı (`docs/diagrams/sequence_uc_zaman.puml`) hâlâ CLIP adlarını taşıyor; rapora konmadığı için güncellenmedi.
7. Word'de metin değiştirilirse İçindekiler'e sağ tıklayıp "Alanı Güncelleştir" seçilmeli.
