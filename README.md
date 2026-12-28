# Odak

Kişisel kullanım için uygulama ve site engelleyici (Android 13+). Kotlin + Jetpack Compose.

## Ne yapar

- **Uygulama engeli:** Engellenen uygulama açılınca engelleme ekranı gösterilir (erişilebilirlik servisi). Uygulama, site ve akışlar iki ayrı listede durur: her zaman kapalı olanlar ve yalnızca odak oturumu ya da program sırasında kapananlar.
- **Günlük limitler:** Uygulama başına günlük süre veya açılış limiti; dolunca gün sonuna kadar engel.
- **Site engeli:** Yerel VPN ile DNS filtresi (trafik telefondan çıkmaz) ve tarayıcı adres çubuğunda anahtar kelime kontrolü (Chrome, Brave, Edge, Firefox, Samsung Internet, Opera, DuckDuckGo).
- **Sıkı mod:** Oturum ya da program sürerken oturumu bitirme, listeden çıkarma, programı gevşetme, Odak'ın ayar ve kaldırma ekranları, saat ayarı kilitlenir. Acil çıkış: kapalı, 10 dk bekleme ya da uzun metin yazma.
- **Özet:** Genel, Uygulamalar, Saatler ve Analizler bölümleri. Gün/hafta/ay ekran süresi, saatlik dağılım ve en yoğun saat, 4 haftalık ısı haritası, otomatik analizler, kategori ve uygulama bazında artış/azalış, alışkanlıklar, Odak yüklenmeden önceki ve sonraki günlük ortalama.

## Derleme

```bash
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ANDROID_HOME=~/Android/Sdk
./gradlew testDebugUnitTest assembleRelease
```

Release APK: `app/build/outputs/apk/release/app-release.apk`. İmza anahtarı `odak-release.jks`, şifresi `keystore.properties` içinde (ikisi de git dışında). **Bu iki dosyayı yedekle:** güncellemeyi eski sürümün üstüne kurmak için aynı anahtar gerekir.

## Telefona kurulum

USB ile: `~/Android/Sdk/platform-tools/adb install -r dist/odak-0.1.0.apk`

Ya da APK'yı telefona atıp dosya yöneticisinden aç ("Bilinmeyen uygulamaları yükle" iznini ver).

İlk açılışta Kurulum ekranındaki adımları sırayla tamamla. Android 13 erişilebilirlik iznini mağaza dışı uygulamalarda kilitler: Ayarlar > Uygulamalar > Odak > sağ üst ⋮ > **Kısıtlı ayarlara izin ver**.

## Bilinen sınırlar

- Android kullanım olaylarını yalnızca birkaç gün saklar; Odak her gün özet kaydeder, aylık görünüm zamanla dolar.
- Özel DNS "belirli bir sunucu" modundaysa veya bir tarayıcıda kendi güvenli DNS sağlayıcısı seçiliyse DNS filtresi atlanır (adres çubuğu kontrolü yine çalışır).
- Programlar "Odak sırasında" listesinin tamamını uygular (program başına ayrı liste yok).
