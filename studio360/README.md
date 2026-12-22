# 360 Studio

Aplicație Android independentă pentru camera X5 a lui Gabriel, rescrisă de la zero:
un singur modul `app`, Kotlin + Jetpack Compose, dependențe minime și stabile.

Interfață complet în română, flux familiar: **Acasă / Album / Cameră / Editor / Eu**.

## Principii

- **100% local, pe dispozitiv.** Fără cont, fără servere externe, fără telemetrie.
- **Fără verificări de număr de serie (SN).**
- **Fără AI.**
- Design și texte proprii; nu folosește nume, logo sau grafică proprietară.
- Singura rețea: conexiunea locală directă la camera X5, pe hotspotul ei
  (`192.168.42.1`), prin protocolul deschis OSC. Permisiunea `INTERNET` e
  declarată doar pentru că Android o cere pentru socket-uri locale;
  cleartext e permis numai către IP-ul camerei
  (`res/xml/network_security_config.xml`).

## Funcții

- **Acasă**: rezumat local, materiale recente, acces rapid.
- **Album**: galerie locală (MediaStore), filtre Toate/Video/Foto/360.
- **Cameră**: ghid de conectare la hotspotul X5, verificare OSC, listă fișiere,
  poză, start/stop înregistrare, scanare Wi-Fi și Bluetooth.
- **Editor**: player, tăiere, viteză 0,25x–3x, filtru alb-negru, export local
  cu Media3 Transformer în `Movies/360Studio`.
- **Eu**: confidențialitate și despre.

## Limite oneste

- Controlul camerei merge prin OSC, a cărui disponibilitate depinde de
  firmware/mod. Dacă X5 nu răspunde, aplicația spune clar eroarea.
- Preview live 360 și stitching complet ar cere SDK-ul oficial al
  producătorului, obținut prin aplicație la producător.
- Textul din editor e păstrat ca notă; suprapunerea pe imagine vine ulterior.

## Build

CI: GitHub Actions (`.github/workflows/build-apk.yml`, copie de referință în
`ci/build-apk.yml`). Runner-ul `ubuntu-latest` are deja Android SDK;
workflow-ul instalează doar `platform-tools`, `platforms;android-35` și
`build-tools;35.0.0`, apoi `gradle assembleDebug`. APK-ul iese ca artifact
`360-studio-debug-apk`.

Local: JDK 17 + Android SDK 35, apoi `gradle assembleDebug` în acest folder
(sau `./gradlew assembleDebug` după `gradle wrapper` o dată).
