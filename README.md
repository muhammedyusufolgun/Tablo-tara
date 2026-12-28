# Excel Tara ve Karşılaştır

Android 8.0 (API 26) ve üzeri için Kotlin ile geliştirilen çevrimdışı Excel tarama ve karşılaştırma uygulaması. İki işlev tek APK içinde, siyah oval başlığın altındaki sekmelerden açılır.

## Tablo Tara

1. Kamera veya galeriden bir tablo fotoğrafı açın.
2. Dört köşeyi tabloya göre ayarlayın; gerekirse 90° döndürün.
3. Tabloyu Tara düğmesiyle cihazdaki Latin OCR modeli (Türkçe karakterler dahil) ve yerel çizgi/metin konumu algılama algoritması çalışır.
4. Hücreleri, satırları ve sütunları düzenleyin; yeni taramaları mevcut tabloya ekleyin.
5. Düzenlenebilir XLSX olarak kaydedin.

## Excel Karşılaştır

- Eski ve yeni XLS/XLSX dosyalarını seçin. İsterseniz bir taraf için son taranan/düzenlenen tabloyu seçebilirsiniz (kaydetme gerekmez).
- Bir tarama çok sayfalı bir Excel ile karşılaştırılıyorsa hedef çalışma sayfasını seçin.
- Hücre adresi veya benzersiz anahtar sütun ile eşleştirme; ilk satır başlık kabul edilir.
- Yeşil: eklenen, sarı: değişen, kırmızı: silinen hücre. Eşleşen hücre sayısı ayrıca gösterilir.
- Arama ve filtreleme; renkli Excel ve PDF fark raporları.
- İki dosyada sayfalar isimlerine göre karşılaştırılır. Biçimlendirme değil hücre içeriği, formül ve kaydedilmiş formül sonucu karşılaştırılır; formüller yeniden hesaplanmaz.
- Anahtar sütun seçilen satırlarda boş ya da yinelenen anahtarlar kabul edilmez.

## Güvenlik ve sınırlar

- Fotoğraf/OCR ve Excel işlemleri cihazda gerçekleştirilir. Uygulamanın internet izni yoktur.
- Taslak yalnızca uygulamaya ait özel dahili alanda tutulur; yedekleme kapalıdır.
- Tarama tablosu: 300 satır, 60 sütun. Karmaşık, birleşik ve çizgisiz tablolarda sonucu kontrol edin.
- Karşılaştırma: dosya başına 64 MB ve 350.000 dolu hücre.

## Derleme

GitHub Actions: **Excel-Tara-Karsilastir**. Birim testleri, Android lint, APK derleme ve imza doğrulaması sonrası `Excel-Tara-Karsilastir.apk` üretilir.

JDK 17, Android SDK 35, Build Tools 35.0.0 ve Gradle 8.9:

```sh
gradle :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

Debug imzası geliştirme/test içindir; farklı imzayla yapılmış önceki kurulumun üzerine yüklemek mümkün olmayabilir.
