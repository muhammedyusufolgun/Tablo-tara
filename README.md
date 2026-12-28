# Tablo Tara

Fotoğraf veya ekran görüntüsündeki tabloyu çevrimdışı algılayıp düzenlenebilir Excel (.xlsx) ve CSV dosyasına dönüştüren Kotlin Android uygulaması.

## Kullanım

1. **Fotoğraf Çek** veya **Galeriden Seç** ile tablo görüntüsünü açın.
2. Mavi dört köşeyi tabloya göre ayarlayın. Gerekiyorsa fotoğrafı 90° döndürün.
3. **Tabloyu Tara** düğmesine dokunun. Kontrast, keskinlik ve uygun durumda hafif eğiklik otomatik düzeltilir.
4. Sonucu gözden geçirin. Hücreye dokunarak düzenleyin; satır veya sütun başlığına dokunarak ilgili satırı/sütunu seçin. Yeni taramayı mevcut tablonun altına ekleyebilirsiniz.
5. **Excel Olarak Kaydet** veya **CSV Olarak Kaydet** ile dosya konumunu seçin.

## Teknik özellikler

- Android 6.0 ve üzeri; Android 15 hedef SDK (35).
- Başlık, kamera kesimi ve durum çubuğu güvenli alanının altında, siyah oval köşeli bantta beyaz yazı olarak gösterilir.
- Google ML Kit'in uygulamaya gömülen Latin OCR modeli; Türkçe karakterler dahil Latin tabanlı metin tanıma.
- Kotlin ile yerel çizgi ve metin konumu tabanlı hücre algılama. OpenCV yerine bağımsız piksel işlemci kullanılır.
- Gerçek OOXML XLSX (metin ve sayısal hücreler); CSV UTF-8 BOM ve noktalı virgül ayırıcı.
- En fazla 300 satır, 60 sütun; karışık/birleşik hücreli ve çizgisiz tablolar için sonuç mutlaka kontrol edilmelidir.
- Harici sunucu yok; internet izni kaldırılmıştır. Taslak yalnızca uygulamanın özel dahili alanında tutulur; Android yedekleme kapalıdır.

## Derleme

GitHub Actions > **Tablo Tara APK** çalıştırması, JVM birim testlerini ve Android lint kontrolünü çalıştırır; debug imzalı **Tablo-Tara.apk** dosyasını ve SHA-256 sağlama toplamını `Tablo-Tara` artifact olarak oluşturur.

Yerel derleme için JDK 17, Android SDK 35, Build Tools 35.0.0 ve Gradle 8.9 gerekir:

```sh
gradle :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

Debug imzası geliştirme/test içindir; farklı bir imzaya sahip önceki kurulumun üzerine doğrudan yüklenemez.
