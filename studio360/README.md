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

- **Acasă**: rezumat local, materiale recente cu miniaturi, acces rapid.
- **Album**: galerie telefon cu miniaturi reale + „Descărcate de pe cameră”
  (materialele SDK descărcate, cu miniaturi, deschise direct în editorul 360).
- **Cameră**: conectare automată Bluetooth → Wi-Fi, **preview live 360 dinamic**
  (trage cu degetul pentru rotire/înclinare, ciupește pentru zoom), butoane
  **Foto/Video** și **declanșator central mare** ca în aplicația originală,
  confirmare vizibilă la fiecare comandă executată, **galeria camerei cu
  miniaturi reale**, descărcare multiplă la calitate originală cu progres.
- **Editor 360 (fișiere de pe cameră)**: player 360 cu gesturi prin SDK-ul
  oficial, alegerea cadrului cu degetul, export plat (reframe) sau 360 întreg,
  formate 9:16/16:9/1:1/4:5/2:1, rezoluții 720p/1080p/4K, tăiere, viteză,
  ajustări imagine, text/sticker, muzică mixată; rezultatul ajunge în galerie.
- **Editor (clipuri din galerie)**: timeline, tăiere, viteză, ajustări, text,
  muzică, export local cu Media3 Transformer în galerie.
- **Eu**: confidențialitate și despre.

## Limite oneste

- Preview-ul, captura, galeria și exportul 360 folosesc SDK-ul oficial
  2.3.2 (arhiva furnizată de Gabriel), local, telefon ↔ cameră.
- Opțiunile avansate OSC depind de firmware/mod; aplicația spune clar eroarea.

## Build

CI: GitHub Actions (`.github/workflows/build-apk.yml`, copie de referință în
`ci/build-apk.yml`). Runner-ul `ubuntu-latest` are deja Android SDK;
workflow-ul instalează doar `platform-tools`, `platforms;android-35` și
`build-tools;35.0.0`, apoi `gradle assembleDebug`. APK-ul iese ca artifact
`360-studio-debug-apk`.

Local: JDK 17 + Android SDK 35, apoi `gradle assembleDebug` în acest folder
(sau `./gradlew assembleDebug` după `gradle wrapper` o dată).
