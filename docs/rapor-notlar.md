# Rapor notları (21 Aralık 2026)

`rapor.md` / `rapor.docx`, `rapor-taslak.md`'deki kararlardan üretildi. Taslak devir belgesi olarak yerinde duruyor.

## Benim verdiğim kararlar
- Rapor ayrı dosya: `docs/rapor.md` (+ pandoc ile `docs/rapor.docx`). Bölümler: Özet, Problem tanımı, 1.1.1–1.1.3, 1.2.1–1.2.2, 2.1.1–2.1.6, 3 Takvim, 4 Referanslar (IEEE tarzı, numaralı).
- (a)/(b) koşulları taslakta tanımlı değildi; şöyle yazdım: (a) Türkçe anlamsal arama, (b) sorguda görüntü analizi yok.
- Takvim: 22 Aralık 2026'dan başlayan 10 haftalık plan (final 1 Mart 2027). Final teslim tarihi bilinmiyor.
- ViT-B/32 maliyeti düzeltildi: taslakta "4,4 GFLOP" yazıyordu, timm model kartına göre doğrusu **4,4 GMAC ≈ 8,8 GFLOP**.
- xFlickr&CO için "≤140 karakter" ifadesini kaynakla doğrulayamadığım için çıkardım.
- Diyagramlar: `component.puml`'deki tek satırlık `package { [A]; [B] }` yazımı PlantUML'de hata veriyordu, çok satıra açıldı. `use_case.puml`'de aktör adı "Kullanıcı" olarak düzeltildi. PNG'ler `docs/diagrams/` altında (Graphviz yok, Smetana düzeniyle üretildi).
- Ortam: Python 3.11.9 (README'de 3.12 yazıyor), rapora 3.11.9 yazıldı.

## Eksik kalan noktalar
1. **Kapak bilgileri:** ad, öğrenci no, ders kodu, öğretim üyesi raporda yok.
2. **(a)/(b) koşulları:** ödev metnindeki tam ifadeyle karşılaştırılmalı.
3. **Takvim:** final teslim tarihine göre kaydırılmalı.
4. **Deneyler:** yalnızca E1 yapıldı. E2–E7 planlı; görüntü modeli için fp16/per-channel denemesi ertelendi; 2.1.2'deki t = 20 ms bir varsayım.
5. **Honor 400 SoC/RAM** bilgisi raporda yok (cihazdan alınmalı).
6. **TasvirEt lisansı** doğrulanmadı.
7. **Referanslar:** TasvirEt, Türkçe COCO (2 kaynak), MobileCLIP2, NNAPI ve timm künyeleri web'den doğrulandı; diğerlerinin sayfa/cilt bilgileri bilinen künyelerden yazıldı, son bir göz atılmalı. Zemberek künyesi zayıf.
8. **Diyagram tutarlılığı:** component diyagramında *Tarih/albüm filtrele* ve *Benzer fotoğraf bul* için bileşen yok; sequence'ta `SearchViewModel → VectorSearcher`, component'te `TextEncoder → VectorSearcher`; vektörü VectorStore'a yazan sequence'ta `IndexingWorker`, component'te `ImageEncoder`.
9. **Android projesi** (`android/`) henüz oluşturulmadı.
10. **Word biçimi:** pandoc varsayılan stili; kapak sayfası, sayfa numarası ve geniş sequence diyagramının (Şekil 3) okunurluğu elle kontrol edilmeli.
