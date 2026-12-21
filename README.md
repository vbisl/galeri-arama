# Türkçe İstem ile Galeride Fotoğraf Arama

Çevrimdışı, ön-indeksli Türkçe galeri araması (Android / Kotlin).
Görüntü analizi yalnızca indeksleme zamanında; sorgu zamanında görüntü modeli ve ML Kit yok.

## Klasörler
| Klasör | İçerik |
|---|---|
| `ml/` | Python: model dışa aktarma (ONNX), int8 nicemleme, doğruluk deneyleri (E1–E4) |
| `ml/scripts/export_onnx.py` | E1 iskeleti: indir → ONNX → int8 → PyTorch eşdeğerlik doğrulaması |
| `ml/models/` | Üretilen `.onnx` dosyaları, tokenizer, görüntü ön işleme ayarları (git dışı) |
| `ml/results/` | Deney raporları (JSON) |
| `android/` | Kotlin + Jetpack Compose uygulaması (Android Studio ile oluşturulacak) |
| `docs/diagrams/` | PlantUML kaynakları (use-case, component) |

## Ortam
- Python 3.12, sanal ortam: `ml/.venv` (`ml/requirements.txt`)
- Android Studio (JBR / OpenJDK 25), Android SDK platform 37, build-tools 36, platform-tools (adb)
- Ortam değişkenleri: `ANDROID_HOME`, `JAVA_HOME`, PATH'te `platform-tools`

## Çalıştırma
```powershell
cd ml
.\.venv\Scripts\python.exe scripts\export_onnx.py
```

## Modeller
- Görüntü: `openai/clip-vit-base-patch32` (yalnızca görüntü kolu + projeksiyon)
- Metin: `sentence-transformers/clip-ViT-B-32-multilingual-v1` (DistilmBERT + mean pooling + Dense 768→512)
