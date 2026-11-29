# English Tutor — AI Voice Coach pro Android a Android Auto

**English Tutor** je nativní Android aplikace pro konverzační trénink angličtiny v reálném čase pomocí **Google Gemini Multimodal Live API** (obousměrný Speech-to-Speech streaming s nízkou latencí).

Navržena je primárně pro **hands-free používání v autě (Android Auto)** i samostatně na telefonu, s důrazem na okamžité hlasové opravy a detailní zpětnou vazbu po skončení lekce.

---

## Hlavní funkce

- **Živý hlasový rozhovor (Gemini Live API):** Plynulá obousměrná komunikace s možností skočit AI do řeči (*barge-in*).
- **Aktivní opravy za jízdy:** AI lektor po každé větě opraví gramatiku, předložky nebo *czenglish* a navrhne přirozené znění (*Native-level phrasing*). Při záseku stačí říct česky *„jak se řekne…?“*.
- **Podpora Android Auto:** Integrace přes `MediaLibraryService` — výběr konverzačního tématu na displeji auta a ovládání tlačítky na volantu (*Play/Pause* = start/konec lekce, *Previous* = vysvětli poslední chybu česky, *Next* = další podtéma).
- **Hands-Free audio routing:** Automatické přepnutí na Bluetooth HFP/SCO mikrofon kabiny auta (případně sluchátka či reproduktor telefonu mimo auto) s hardwarovým potlačením ozvěny a šumu.
- **Session Summary & Slabá slovíčka:** Po skončení lekce aplikace vyhodnotí přepis (skóre *Fluency / Grammar / Vocab*, konkrétní opravy a problémová slovíčka uložená do lokální SQLite databáze), která AI při další jízdě automaticky zapojí do konverzace.
- **In-App OTA aktualizace:** Kontrola a instalace nových verzí přímo z obrazovky *Nastavení* přes GitHub Releases.

---

## Instalace a první spuštění (pro uživatele)

1. Stáhni nejnovější [`EnglishTutor.apk`](https://github.com/readcom/english-tutor/releases/latest/download/EnglishTutor.apk) a nainstaluj do Android telefonu (Android 8.0+).
2. Vytvoř si vlastní bezplatný API klíč v [Google AI Studio](https://aistudio.google.com/apikey).
3. V aplikaci otevři kartu **Nastavení**, vlož API klíč (ukládá se šifrovaně přímo v zařízení) a ulož.
4. *(Volitelné pro Android Auto)* V telefonu otevři *Nastavení → Android Auto → sjeď dolů a 10× klepni na Verzi* (aktivuje Vývojářský režim) → v menu vpravo nahoře *Nastavení pro vývojáře → zaškrtni Neznámé zdroje*.

---

## Použité technologie

- **Jazyk & SDK:** Kotlin `2.0.21`, Android SDK `compileSdk 35`, `minSdk 26`, `targetSdk 35`
- **UI:** Jetpack Compose (Material 3, edge-to-edge)
- **Síť & AI:** OkHttp `4.12.0` (WebSocket `BidiGenerateContent` + REST `generateContent`), `kotlinx-serialization-json` `1.7.3`
- **Audio & Auto:** `AudioRecord` (16 kHz PCM), `AudioTrack` (24 kHz PCM), `AudioManager` (Bluetooth SCO/HFP), `androidx.media3:media3-session`
- **Persistence & bezpečnost:** Room `2.6.1`, AndroidX Security Crypto (`EncryptedSharedPreferences`)
- **Závislosti:** [`gradle/libs.versions.toml`](gradle/libs.versions.toml)

---

## Struktura projektu

```text
english-tutor/
├── README.md
├── build-apk.ps1                              # Sestavení APK (a volitelné vydání Release)
├── build.gradle.kts
├── settings.gradle.kts
├── gradle/libs.versions.toml
└── app/src/main/
    ├── AndroidManifest.xml
    ├── res/
    │   ├── drawable/ic_launcher_*.xml         # Vektorová adaptivní ikona
    │   ├── mipmap-anydpi-v26/
    │   ├── values/strings.xml
    │   └── xml/
    └── java/eu/readcom/englishtutor/
        ├── EnglishTutorApp.kt                  # Application & Service Locator
        ├── MainActivity.kt                    # Compose host & runtime oprávnění
        ├── audio/
        │   ├── PcmAudioEngine.kt              # 16 kHz záznam (AEC/NS) + 24 kHz přehrávání
        │   └── CarAudioRouter.kt              # Bluetooth SCO / HFP routing
        ├── gemini/
        │   ├── TutorBackends.kt               # Rozhraní pro hlasový a analytický backend
        │   ├── GeminiLiveClient.kt            # WebSocket klient pro Gemini Live API
        │   ├── SessionAnalyzer.kt             # Post-session REST analýza (JSON Summary)
        │   └── TutorPrompts.kt                # Systémové prompty a scénáře
        ├── data/
        │   ├── AppDatabase.kt                 # Room DB (sessions, mistakes, weak_words)
        │   ├── Entities.kt
        │   ├── Daos.kt
        │   └── SecurePrefs.kt                 # Šifrované uložení API klíče a předvoleb
        ├── service/
        │   ├── TutorSessionController.kt      # Stavový automat lekce
        │   └── DriveAutoMediaService.kt       # Foreground Service + Android Auto MediaLibraryService
        ├── update/
        │   └── OtaUpdater.kt                  # In-App aktualizace přes GitHub Releases
        └── ui/
            ├── Theme.kt
            ├── EnglishTutorNav.kt
            ├── DriveScreen.kt
            ├── HistoryScreen.kt
            └── SettingsScreen.kt
```

---

## Lokální kompilace ze zdrojových kódů

Požadavky: **JDK 17** (`JAVA_HOME`), **Android SDK** (`ANDROID_HOME` s `platforms;android-35` a `build-tools;35.0.0`).

```powershell
# Sestavení Debug APK (výstup do dist\EnglishTutor.apk)
.\build-apk.ps1

# Instalace přes ADB
adb install -r .\dist\EnglishTutor.apk
```
