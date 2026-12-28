# Excel Tara ve Karşılaştır

Android 8.0 ve üzeri için çevrimdışı Kotlin uygulaması. Siyah oval başlığa dokunmak her iki işlem alanındaki seçili verileri ve uygulama içindeki taslağı temizler; dışarı aktarılmış dosyalara dokunmaz. Etkin Tablo Tara veya Excel Karşılaştır sekmesi koyu mavi, diğer sekme açık mavidir. Excel Aktar ve PDF Aktar düğmeleri açık mavidir. Fotoğraf Çek ve Galeriden Seç düğmeleri beyaz, ince siyah çerçeveli ve siyah yazılıdır. Düğmelerde kısa titreşim ve açık mavi basılı durum geri bildirimi bulunur.

## Tablo Tara

1. Kamera veya Android dosya seçicisinden fotoğrafı açın. Dosya seçicisi, depolama sağlayıcılarının uygulamaya açtığı klasörleri gösterir.
2. Tam ekran seçimde dört köşeyi ve dört kenar noktasını sürükleyin; alan daraldığında otomatik yakınlaştırılır. Canlı mercek, iki parmakla yakınlaştırma, tam görsel ve köşe sıfırlama seçenekleri vardır.
3. Alanı onaylayın ve Tabloyu Tara düğmesine dokunun. Orijinal ve iyileştirilmiş fotoğrafın OCR sonuçları değerlendirilir, hafif eğiklik ve kontrast düzeltilir.
4. Hücreleri, satırları ve sütunları elle düzenleyin; gerekirse yeni taramayı mevcut tabloya ekleyin.
5. Düzenlenebilir XLSX olarak kaydedin.

## Excel Karşılaştır

- Excel 1.Dosya ve Excel 2.Dosya düğmeleri doğrudan dosya seçiciyi açar; XLS ve XLSX desteklenir.
- Karşılaştırma yöntemi sorulmaz: veri içeren tüm hücreler karşılaştırılır. Önce aynı içerikteki satırlar (kaymış veya yeniden sıralanmış olsa da) eşleştirilir. Düzenlenen satırlar varsa benzersiz ortak hücre veya komşu eşleşmelerin gösterdiği adres üzerinden eşleştirilir. Eşleşmeyen satırların dolu hücreleri eklenen veya silinen olarak işaretlenir. Anahtar bilgisi olmayan ve yerinde bütünüyle değiştirilen satırlar, bir satırın silinip aynı konuma başka bir satır eklenmesinden kesin olarak ayırt edilemez. Tek sayfalı dosyalarda sayfa adları farklı olsa da doğrudan eşleştirilir; çok sayfalı dosyalarda isimler kullanılır.
- Eklenen hücreler yeşil, değişenler sarı, silinenler kırmızı renkte. Sayaçlarda farklı hücre adetlerinin yanı sıra ilgili benzersiz satır adetleri gösterilir; satır numarası, hücre adresi ve eski/yeni değer sonuç listesinde görünür. Renkli sayacı dokunarak filtreleyebilir, tekrar dokunarak tümünü görebilirsiniz.
- Excel ve PDF fark raporu, aktarım düğmesine dokunulduğunda ekranda görünen listeyi (seçili fark türünü veya filtre yoksa tüm farkları) içerir. Karşılaştır düğmesi filtreyi sıfırlar. Formüller yeniden hesaplanmaz; kayıtlı formül ve değer karşılaştırılır.
- Fotoğraftan gelen bir tabloyu karşılaştırmak için önce XLSX olarak kaydedip dosya seçicisinden açın.

## Sınırlar ve derleme

- Fotoğraf ve belge işlemleri cihazda yapılır; internet izni yoktur.
- Tarama tablosu: 300 satır, 60 sütun. OCR sonucu fotoğraf kalitesi ve tablo yapısına göre kontrol edilmelidir.
- Excel karşılaştırma: dosya başına 64 MB ve 350.000 dolu hücre.
- GitHub Actions: **Excel-Tara-Karsilastir**. Test, lint, APK derleme ve imza doğrulama sonrası `Excel-Tara-Karsilastir.apk` yayımlanır.
- JDK 17, Android SDK 35, Build Tools 35.0.0 ve Gradle 8.9 ile `gradle :app:testDebugUnitTest :app:lintDebug :app:assembleDebug`.
- APK debug imzası geliştirme/test içindir.
