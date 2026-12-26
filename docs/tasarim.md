# PlainBee: İTÜ Ninova için mobil uygulama, tasarım (iOS ve Android)

Durum: onaylandı (24 Aralık 2026)

## Amaç
İTÜ Ninova'nın öğrenci sayfalarını native ekranlara eşlemek. Tek kullanıcı: uygulamanın sahibi. Mağaza ve TestFlight yok: iPhone'a Xcode'dan, Android telefona (Galaxy S24+) kabloyla `adb` ile kurulur. Aşağıda aksi yazmadıkça anlatılanlar iki sürüm için de geçerlidir; Android'in farkları kendi bölümündedir.

## Hedefler
- Uygulama her açıldığında güncel veri; önce son kaydedilen veri, sonra yenisi.
- Her açılışta şifre sorulmaması.
- Duyuru, ödev, not, dosya, yoklama ve ders bilgisi ekranlarının native olması.

## Kapsam dışı
- Ninova'ya veri gönderen native akışlar. Ödev yükleme, mesaj panosu ve uzaktan eğitim, Ninova'nın kendi sayfasında (uygulama içi web görünümü) açılır.
- Bildirim, widget.

## Olmaması gerekenler
- Uygulamanın ödev teslimini etkilemesi.
- Şifrenin İTÜ giriş sayfası dışında bir yere gönderilmesi ya da loglanması.
- Kaynak kodda veya testlerde gerçek öğrenci verisi bulunması. Geçmiş dersler de koda yazılmaz; OBS'ten okunup telefonda önbelleğe alınır.

## Yaklaşımlar
1. **SwiftUI (seçilen):** Sadece iOS için en sade yol, dış bağımlılık yok.
2. Expo / React Native: iOS sürümü bittikten sonra Android istendi. Çalışan iPhone uygulamasını baştan yazmamak için Android ayrı ve native yazıldı.
3. Siteyi web görünümünde açmak: istenen native eşlemeyi vermiyor.

## Nasıl çalışır
- **Okuma:** Gizli bir `WKWebView`, `ninova.itu.edu.tr` kökeninde `fetch` + `DOMParser` ile sayfayı okur ve JSON döndürür. Giriş çerezleri aynı web veri deposunda olduğu için ayrıca taşınmaz. Yalnızca GET kullanılır.
- **Ayrıştırma:** `Extractors.js` içinde saf fonksiyonlar (HTML belgesi → JSON). Türkçe etiket yerine id, sınıf ve URL desenine dayanır; ödev tarihlerinde olduğu gibi id yoksa satır sırası kullanılır.
- **Oturum bitti sinyali:** Yanıtın son adresi `girisv3.itu.edu.tr` ya da `fetch` köken dışı yönlendirme yüzünden başarısız.
- **İlk giriş:** Görünür `WKWebView` ile gerçek İTÜ sayfası.
- **Yeniden giriş:** Kullanıcı izin verdiyse kimlik bilgileri Keychain'de (`WhenUnlockedThisDeviceOnly`). Oturum bitince gizli görünüm giriş sayfasını açar, formu doldurur, bir kez dener. Olmazsa giriş ekranı açılır.
- **Çerezler:** Oturum çerezleri uygulama kapanınca silinebileceği için Keychain'de saklanıp açılışta geri yüklenir.
- **Önbellek:** Sayfa başına JSON dosyası, iOS dosya koruması açık. Çıkışta önbellek, çerez ve kimlik bilgisi silinir.
- **Örnek veri modu:** Uydurma verilerle tüm ekranlar giriş yapmadan denenebilir.

## Ekranlar
| Ninova | Ekran |
|---|---|
| Kampüs | Ana sayfa: yaklaşan teslimler, son duyurular |
| Duyurular | Liste ve tam metin |
| Dersler ve Ödevler | Tek "Dersler" sekmesi: dersler, mezuniyet ve ortalama, finaller, tüm derslerin açık ödevleri |
| Ödev | Kalan süre, yüklenen dosya sayısı, açıklama, ekler |
| Sınıf sayfası | Ders ekranı |
| Notlar | Not, ortalama, standart sapma, sıralama |
| Sınıf / Ders Dosyaları | Klasörlü liste, Quick Look ile önizleme |
| Yoklama, Sınıf Bilgileri | Haftalık tablo, ders bilgisi |
| OBS, Mezuniyetime Ne Kaldı? | Mezuniyet: ortalama, kredi, kalan gruplar ve seçilebilecek dersler, tamamlanan dersler |
| (yalnızca uygulamada) | Ortalama hesapla: beklenen notlar, gelecek dersler, 1 ders tekrarı |
| OBS, Final Takvimi | Dersler sekmesinde yaklaşan finaller |
| İTÜ Portal, yemek menüsü | Yemekhane: gün gün öğle/akşam, vejetaryen/vegan, kalori, alerjen |

## İTÜ Portal (Yemekhane sekmesi)
- **Kaynak:** `portal.itu.edu.tr/apps/default/service/service.aspx/GetFoodMenu2` (GET, JSON). Parametreler: `ogunKey` (`itu-ogle|aksam-yemegi-genel|vegan`), `date` (`gg.aa.yyyy`), `notIncludeKey` (genelde `vejeteryan`, veganda `ana-yemek`). `TotalWeight` alanı adına rağmen kaloridir.
- **Neden portal:** Aynı menünün girişsiz bir sayfası da var ama kalori vermiyor.
- **Oturum:** Portal aynı İTÜ giriş sayfasını kullanır, bu yüzden ikinci bir gizli `WKWebView` ile aynı oturum kodu çalışır. Oturum yoksa servis `/public/error.aspx?type=401` sayfasına yönlendirir.
- **Şifre:** İki site aynı anda giriş gerektirirse önce Ninova girer. Portalın reddetmesi kayıtlı şifreyi silmez; ret kaydedilir ve yeni giriş yapılana kadar portala otomatik giriş denenmez.
- **Haftalık önbellek:** Uygulama açılınca (ve giriş sonrası) bugünden başlayarak 7 günün öğle/akşam menüsü arkada indirilir; o gün indirilmiş olan atlanır. Yalnızca seçili menü türü (genel ya da vejetaryen/vegan). Giriş gerekirse sessizce durur, giriş ekranını yalnızca Yemekhane sekmesi açar. Sekme önce kayıtlı menüyü gösterir, sonra yeniler.
- **Durum kodları:** 0 normal (liste boşsa menü girilmemiş), 1 resmî tatil, diğerleri hata.

## OBS (mezuniyet, ortalama, finaller)
- **Oturum:** OBS'in ana sayfası girişsiz de açılır; girişi yalnızca `/ogrenci/auth/jwt` ister. Giriş kontrolü bu adresle yapılır. Aynı İTÜ giriş sayfası kullanılır.
- **Token:** Servisler `Authorization: Bearer` ister. Token web görünümünün içinde alınır ve orada kalır; Swift koduna, önbelleğe veya loga geçmez. 401 gelirse bir kez yenilenir.
- **Servisler (hepsi GET, `/api/ogrenci/`):** `OgrenciProgamListesi/`, `MezuniyetimeNeKaldi/{program}`, `GrupDersBilgi/{grup}`, `DonemListesi/`, `sinif/KayitliSinifListesi/{dönem}`, `Takvim/FinalTakvimi?donemId={dönem}`. `OBSSource` bunları tek sayfa gibi birleştirir. Kişisel bilgi ve ders kayıt servisleri çağrılmaz.
- **Güncel dönem:** En büyük `donemKodu`. `sonAkademikDurumDonemId` son notlanan dönemi gösterir, güncel dönemi değil.
- **Dönem dersleri:** Bir ders, onu listeleyen gruba ya da kendi şartına sayılır. Hiçbir listede yoksa serbest seçmelidir (OBS'te listesi boş grup). Seminer, tez ve hiçbir şarta uymayan dersler hesaplayıcıya girmez, çünkü OBS dönem derslerinin kredisini vermez.
- **Kredi:** `sayilanKredi`. `kredisi` ve `kredisiDec` seçmelilerde boştur. Kredisi yazmayan dersler 3 kredi sayılır.
- **Ortalama:** AA 4,00 … CC 2,00, artı notlar 0,25 fazla. Hesap OBS'teki ortalamayı tutmuyorsa ekranda uyarı çıkar. Mezuniyet sınırı OBS'ten okunur.
- **Ders tekrarı:** En fazla 1 ders (kullanıcının bildirdiği hak). Yeni not eskisinin yerine geçer; bu varsayım güncel Senato Esasları'ndan doğrulanamadı.
- **Plan:** Beklenen notlar telefonda saklanır, çıkışta silinir. OBS bir dersi işleyince plandaki kopyası sayılmaz.
- **Finaller:** Dersler sekmesinde OBS girişi gerekirse giriş ekranı kendiliğinden açılmaz, bölümde düğme çıkar.
- **Önbellek:** Menülerden sonra arkada indirilir, günde bir; ekran açılınca ayrıca yenilenir.

## Android
- **Teknoloji:** Kotlin ve Jetpack Compose, `android/` klasöründe. En düşük sürüm Android 13. `Extractors.js` ve örnek sayfalar iOS klasöründen okunur, kopyaları yoktur; biri değişirse iki uygulama da yeniden derlenmeli.
- **Okuma:** Sayfalar native HTTPS GET ile alınır, çerezler WebView'ların `CookieManager` deposundan gelir ve oraya yazılır. Yönlendirmeler yalnızca aynı sitenin girişli bölümünde izlenir; başka her yönlendirme "oturum bitti" sayılır. HTML, ağa kapalı bir WebView'da `Extractors.js` ile ayrıştırılır.
- **OBS token'ı:** WebView yerine `LiveSite` içinde, yalnızca bellekte durur; önbelleğe veya loga geçmez.
- **Giriş:** Gerçek İTÜ sayfası görünür bir WebView'da açılır. Otomatik giriş gizli WebView ile yapılır ve şifre bir kez denenir. Formu okuyan ve dolduran betikler yalnızca `https://girisv3.itu.edu.tr` üzerinde çalışır.
- **Şifre:** İzin verilirse Android Keystore'daki bir anahtarla (AES-GCM) şifrelenip uygulamanın özel alanında saklanır. Çıkışta anahtar da silinir.
- **Çerezler:** Android WebView oturum çerezlerini uygulama kapansa da tutar, ayrı kopya yoktur.
- **Yedekleme kapalı:** `allowBackup=false` ve veri aktarım kuralları sayesinde hiçbir veri buluta ya da yeni telefona gitmez.
- **Güvensiz sertifika:** Hiçbir zaman kabul edilmez. Trafiği yeniden imzalayan kurumsal ağlarda uygulama bilerek bağlanmaz.
- **Cam arayüz:** Android'de Liquid Glass olmadığı için cam `Glass.kt` içinde elle yazıldı: ekran içeriği her karede bir katmana kaydedilir (`Backdrop`), camın altında bulanıklaştırılıp AGSL gölgelendiriciyle kenarlarda kırılır. Alt bar, üst çubuk düğmeleri, yemekhane seçicileri ve ortalama kartı bu camı kullanır. Alt bardaki ve öğün seçicideki vurgu parmakla sürüklenebilir. Ek kütüphane yoktur.
- **Dosyalar:** Önbelleğe iner ve telefondaki uygun uygulamayla açılır.
- **İmza:** Bu Mac'in debug anahtarı. Başka bir Mac'ten güncelleme kurulacaksa önce uygulama silinmelidir.
- **Denenen:** Galaxy S24+ (Android 17) üzerinde gerçek girişle dersler ve duyurular geldi (24 Aralık 2026). Oturum yenileme, yanlış şifre, indirme, yükleme ve çıkış yalnızca emülatörde, sahte bir sunucuyla denendi.

## Bilinen riskler
- Resmi API yok; Ninova'nın HTML'i değişirse ilgili ekran bozulur.
- Otomatik yeniden giriş ve oturum süresi yalnızca kullanıcının gerçek girişiyle doğrulanabilir.
