# Türkçe İstem ile Galeride Fotoğraf Arama

Çevrimdışı, ön-indeksli Türkçe galeri araması (Android / Kotlin, sürüm 0.6).
Fotoğraflar indeksleme zamanında bir kez analiz edilir; sorgu zamanında görüntü modeli ve ML Kit çalışmaz.

- **Yol A:** istem, Türkçe kavram sözlüğü ve Room FTS4 üzerinden etiketlerle eşlenir. Hiç model çalışmaz.
- **Yol B:** istem SigLIP 2 metin kodlayıcısıyla vektöre çevrilir, kayıtlı vektörlerle kosinüs benzerliği hesaplanır.
- **Hibrit:** iki liste ağırlıklı RRF ile birleştirilir.

Rapor: [`docs/rapor.pdf`](docs/rapor.pdf). Ölçümler ve sınırları: [`docs/bulgular.md`](docs/bulgular.md).

## Klasörler
| Klasör | İçerik |
|---|---|
| `android/app/src/main/java/tr/galeriarama/index/` | İndeksleme: tarama, ön işleme, görüntü kodlayıcı, etiketleme |
| `android/app/src/main/java/tr/galeriarama/search/` | Sorgu: arama motoru, metin kodlayıcı, benzerlik, füzyon |
| `android/app/src/main/java/tr/galeriarama/text/` | Türkçe normalizasyon, kavram sözlüğü, BPE belirteçleyici |
| `android/app/src/main/java/tr/galeriarama/data/` | Room veritabanı, fp16 vektör dosyası |
| `android/app/src/main/java/tr/galeriarama/bench/` | Telefonda ölçüm (E5–E7) |
| `android/app/src/main/java/tr/galeriarama/ui/` | Jetpack Compose arayüzü |
| `ml/scripts/` | Modelin ONNX'e aktarımı, nicemleme, doğruluk deneyleri (E1–E3) |
| `ml/results/` | Deney ve ölçüm sonuçları (JSON) |
| `ml/concepts_tr.txt` | 420 kavramlık Türkçe sözlük |
| `docs/` | Rapor, notlar, PlantUML çizenekleri |

## Modeller
`google/siglip2-base-patch16-224`, ağırlıkları 32'lik bloklarla 8 bit nicemlenmiş iki ONNX dosyası: metin 180 MB, görüntü 104 MB.
Boyutları nedeniyle depoda yoktur; aşağıdaki adımlarla yeniden üretilir. `ml/scripts/export_onnx.py` ilk sürümdeki (0.1) CLIP modeline aittir.

## Çalıştırma
Model klasörü `google/siglip2-base-patch16-224` olarak Hugging Face'ten indirilir.

```powershell
cd ml
python -m venv .venv
.\.venv\Scripts\pip install -r requirements.txt
.\.venv\Scripts\python scripts\export_siglip2.py <siglip2 klasörü>
.\.venv\Scripts\python scripts\prepare_android_assets.py   # -> ml/models/android
```

Uygulama `ml/models/android` klasörünü asset olarak okur; bu klasör olmadan derlenen APK çalışmaz.
`android/` klasörü Android Studio'da açılır ya da Gradle 9.9.4 ile derlenir (depoda Gradle wrapper yoktur):

```powershell
cd android
gradle :app:assembleRelease
```

Birim testleri `ml/data/parity` referanslarını ister (`scripts/make_parity_refs.py <siglip2 klasörü> <görüntüler>`).
