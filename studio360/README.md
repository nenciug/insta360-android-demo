# 360 Studio

Aplicație Android independentă (Kotlin + Jetpack Compose, design original dark)
pentru camera 360 a lui Gabriel (Insta360 X5): album local, editor video local
și control local al camerei.

Nu este afiliată cu Insta360 și nu copiază numele, logo-ul, grafica sau textele
aplicației oficiale. Fluxul (Acasă / Album / Cameră / Editor / Eu) e inspirat
funcțional, implementarea e originală.

## Principiu: 100% local

- **Fără cont, fără cloud, fără telemetrie, fără analytics.**
- **Fără verificări de număr de serie (SN)** și fără ocolirea vreunei protecții.
- **Nicio conexiune la servere Insta360** (sau la orice server).
- Permisiunea `INTERNET` e declarată doar pentru că Android o cere pentru
  socket-uri/HTTP locale către camera aflată pe hotspotul ei Wi-Fi
  (`192.168.42.1`). Cleartext e permis numai către acel IP
  (`network_security_config.xml`). Codul nu conține niciun endpoint extern.
- Editarea și exportul se fac pe telefon, cu Jetpack Media3 Transformer.

## Ce funcționează

- **Acasă**: rezumat local, clipuri recente, acces rapid la cameră/editor.
- **Album**: galerie locală (MediaStore) cu filtre Video / Foto / 360,
  previzualizare video (ExoPlayer) și deschidere în editor.
- **Editor**: trim (RangeSlider), viteză 0.25x–3x, filtre (luminozitate /
  contrast / saturație), text suprapus, selecție muzică, export H.264/AAC
  în galerie (`Movies/360Studio`) prin Media3 Transformer.
  - Limită cunoscută: mixarea piesei muzicale selectate în export nu e încă
    implementată (se păstrează sunetul original).
- **Cameră**: scanare Wi-Fi + BLE din jur (fără tracking de locație),
  ghid de conectare la hotspotul X5 și control local prin protocolul deschis
  **OSC** (Open Spherical Camera): info, listă fișiere, foto, start/stop video.

## Limite oneste ale conectării X5

Protocolul OSC e deschis, dar disponibilitatea lui depinde de firmware/mod:
pe modelele recente hotspotul OSC are SSID terminat în `.OSC`. Dacă X5 nu
răspunde pe OSC, aplicația îți spune asta clar, nu inventează API-uri.

Controlul complet (preview live, parametri, stitching, export 360) e în
**SDK-ul oficial Insta360 pentru Android**, care suportă X5, dar se obține
doar prin aplicație la Insta360 (https://www.insta360.com/sdk/apply),
cu `appId` + `secretKey` proprii, după aprobare (de regulă ~3 zile lucrătoare).
Cu acele credențiale, SDK-ul (Camera SDK + Media SDK) se poate integra în
acest proiect fără a schimba principiul local: SDK-ul vorbește cu camera,
nu e nevoie de cont în aplicație.

Surse: ghidul SDK Insta360 (onlinemanual.insta360.com/developer),
documentația Insta360Develop (insta360develop.github.io),
specificația OSC (developers.google.com/streetview/open-spherical-camera).

## Build

```bash
./gradlew assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk
```

Sau automat, la fiecare push, prin GitHub Actions
(`.github/workflows/build-apk.yml`) — APK-ul se descarcă din Artifacts.

Instalare pe telefon: copiază APK-ul pe telefon, deschide-l și permite
instalarea din surse necunoscute pentru aplicația cu care îl deschizi.

Cerințe: Android 8.0+ (minSdk 26), JDK 17, Android SDK 35.
