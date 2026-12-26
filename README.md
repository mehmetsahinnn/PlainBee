<div align="center">

<img src=".github/images/icon.png" width="112" alt="PlainBee simgesi">

# PlainBee

**İTÜ Ninova, OBS ve yemekhane menüsü tek bir uygulamada.**

![iOS 26+](https://img.shields.io/badge/iOS-26%2B-0A84FF?logo=apple&logoColor=white)
![Android 13+](https://img.shields.io/badge/Android-13%2B-3DDC84?logo=android&logoColor=white)
![Swift 6](https://img.shields.io/badge/Swift-6-F05138?logo=swift&logoColor=white)
![Kotlin 2.1](https://img.shields.io/badge/Kotlin-2.1-7F52FF?logo=kotlin&logoColor=white)

</div>

PlainBee, İTÜ öğrenci sayfalarını telefonda rahat okunan ekranlara dönüştürür. Web sitesini pencere içinde göstermez: iPhone'da SwiftUI, Android'de Jetpack Compose ile yazılmış iki ayrı yerel uygulamadır.

> [!NOTE]
> Kişisel bir projedir, resmî bir İTÜ uygulaması değildir.

## Ekranlar

### iOS

![iOS: ana sayfa, dersler, ortalama hesabı, yemekhane](.github/images/ios.png)

### Android

![Android: ana sayfa, dersler, yemekhane, koyu temada ortalama hesabı](.github/images/android.png)

<sub>Görüntülerdeki tüm dersler, notlar ve menüler uydurma örnek verilerdir.</sub>

## Özellikler

| | |
|---|---|
| 🏠 **Ana sayfa** | Yaklaşan ödev teslimleri ve son duyurular |
| 📚 **Dersler** | Duyuru, ödev, not, yoklama, dosya ve ders bilgileri |
| 🎓 **Mezuniyet** | Tamamlanan krediler, kalan ders grupları ve seçilebilecek dersler |
| 🧮 **Ortalama hesabı** | Beklenen notlar, gelecek dersler ve bir ders tekrarıyla yeni ortalama |
| 🗓️ **Finaller** | Derslerinin final tarihi, saati ve yeri |
| 🍽️ **Yemekhane** | Gün gün öğle ve akşam menüsü, kalori, alerjen, vejetaryen/vegan seçeneği |
| ⚡ **Hızlı açılış** | Önce son kaydedilen veri görünür, arkada yenisi yüklenir |
| 🧪 **Örnek mod** | Giriş yapmadan bütün ekranları deneme |

Ödev yükleme, mesaj panosu ve uzaktan eğitim, uygulama içinde açılan Ninova sayfasında yapılır.

## Gizlilik

- Giriş, İTÜ'nün kendi giriş sayfasında yapılır.
- Otomatik giriş isteğe bağlıdır. Açılırsa şifre yalnızca telefonda, iOS Keychain'de ya da Android Keystore anahtarıyla şifrelenmiş olarak durur.
- Uygulama yalnızca İTÜ sunucularına bağlanır. Arada başka sunucu, reklam veya kullanım takibi yoktur.
- Çıkış yapınca kayıtlı şifre, oturum ve önbellek silinir.

## Kurulum

### iOS

Gerekenler: Xcode ve iOS 26 veya üzeri.

1. Apple geliştirici ekip kimliğini `Config/Local.xcconfig` dosyasına yaz. Git bu dosyayı yok sayar.

   ```
   DEVELOPMENT_TEAM = XXXXXXXXXX
   ```

2. `PlainBee.xcodeproj` dosyasını aç, telefonunu seç ve ▶ ile çalıştır.

Proje dosyası [XcodeGen](https://github.com/yonaskolb/XcodeGen) ile `project.yml` dosyasından üretilir. Dosya ekleyip çıkardıktan sonra `xcodegen generate` komutunu çalıştır.

### Android

Gerekenler: JDK 17 veya üzeri, Android SDK 35 ve Android 13 veya üzeri bir telefon.

```bash
cd android
./gradlew assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
```

Sürüm, derleyen bilgisayarın debug anahtarıyla imzalanır. Başka bir bilgisayarda derlenen sürümü kurmadan önce eskisini silmek gerekir.

## Testler

```bash
# iOS
xcodebuild test -project PlainBee.xcodeproj -scheme PlainBee -destination 'platform=iOS Simulator,name=iPhone 17'

# Android: birim testleri, ardından bağlı cihaz ya da emülatör testleri
cd android
./gradlew testDebugUnitTest
./gradlew connectedDebugAndroidTest
```

Testler gerçek hesap ya da internet bağlantısı istemez, uydurma örnek sayfalarla çalışır.

## Nasıl çalışır?

```mermaid
flowchart LR
    A[İTÜ sayfaları] -->|HTML| B[Extractors.js]
    A -->|JSON| C[Veri modelleri]
    B --> C
    C --> D[Telefondaki önbellek]
    D --> E[SwiftUI ekranları]
    D --> F[Compose ekranları]
```

Ninova'nın resmî bir API'si olmadığı için sayfaların HTML'i okunur. Bunu yapan `Extractors.js` ve örnek veriler iki uygulamada ortaktır; Ninova bir sayfasını değiştirirse düzeltme tek yerde yapılır.

```
PlainBee/                iOS uygulaması
├── App/                 Uygulama durumu
├── Ninova/              Oturum, veri okuma ve hesaplamalar
├── Views/               Ekranlar
└── Resources/           Extractors.js, örnek veriler (Android de kullanır)
PlainBeeTests/           iOS testleri
android/app/src/main/    Android uygulaması
├── session/             Oturum ve giriş
├── data/                Modeller ve hesaplamalar
└── ui/                  Ekranlar ve cam efekti
```
