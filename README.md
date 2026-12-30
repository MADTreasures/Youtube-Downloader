# ClipHafen

Mit ClipHafen speicherst du einzelne öffentliche YouTube-Videos und Shorts als MP4 mit Ton. Die App läuft ab Android 10, braucht kein Konto und verarbeitet die Links direkt auf dem Gerät.

<img src="docs/start.png" alt="ClipHafen mit Linkfeld, Auflösungen und Downloadliste" width="300">

## Video speichern

1. Tippe in YouTube auf **Teilen → ClipHafen**. Alternativ kannst du den Link kopieren und in ClipHafen auf **Einfügen** tippen.
2. Wähle die maximale Bildhöhe von **360p**, **720p** oder **1080p**. Standardmäßig sind 720p ausgewählt.
3. Tippe auf **Herunterladen**. Bei getrennten Spuren zeigt die App den Fortschritt für Bild und Ton nacheinander an. Du kannst den Download abbrechen.
4. Tippe auf einen der fünf letzten Downloads, um das Video zu öffnen. Alle Dateien liegen unter **Downloads/ClipHafen**.

Es läuft jeweils ein Download. Enthält der Link zusätzlich eine Playlist, wird nur das ausgewählte Video gespeichert. Aktive Livestreams sowie private, anmeldepflichtige und kopiergeschützte Inhalte werden nicht unterstützt. Lade nur eigene oder ausdrücklich zum Download freigegebene Videos herunter und beachte die YouTube-Nutzungsbedingungen.

## Speicher und Netzwerk

- ClipHafen benötigt keine allgemeine Speicherberechtigung. Androids MediaStore veröffentlicht die Datei nach dem Kopieren. Plane für temporäre Spuren, das Zusammenfügen und die fertige MP4 zusätzlichen freien Speicher ein.
- Beim ersten Download werden lokale Komponenten entpackt. Die Zwischenablage liest die App nur beim Tippen auf **Einfügen**. Ein geteilter Link startet keinen Download von selbst.
- Auf Android 13 und neuer kannst du Benachrichtigungen zum Fortschritt und zum Abbrechen erlauben. Der Download funktioniert auch ohne diese Berechtigung.
- YouTube kann den Zugriff blockieren oder Formate ändern. Wenn kein passendes Format verfügbar ist, kann eine andere Auflösung helfen. Die App lädt keinen ausführbaren Code zur Aktualisierung im Hintergrund nach.

## Selbst bauen

Das Projekt lässt sich in Android Studio öffnen. Es verwendet JDK 17 oder 21, die Android-SDK-Plattform 36 und Build Tools 35.0.0. Der Gradle Wrapper ist enthalten.

```sh
./gradlew assembleDebug
```

Die APKs stehen unter `app/build/outputs/apk/debug/`. Für die meisten aktuellen Smartphones passt `app-arm64-v8a-debug.apk`. Für ältere ARM-Geräte gibt es `armeabi-v7a`, für x86-Geräte und Emulatoren `x86` und `x86_64`. Die Aufteilung vermeidet, dass alle vier Varianten der nativen Bibliotheken auf dem Handy landen.

Für eigene Veröffentlichungen in Android Studio **Build → Generate Signed Bundle / APK → APK** wählen und den Signaturschlüssel für spätere Updates sicher aufbewahren. Alternativ erzeugt `./gradlew assembleRelease` die unsignierten APKs.

## Tests

```sh
./gradlew testDebugUnitTest lintDebug
./gradlew connectedDebugAndroidTest
```

Die erste Zeile prüft unter anderem die Linkerkennung, die Bedienung und das Speichern mit einem simulierten Medienanbieter. Der zweite Befehl erfordert ein verbundenes Android-Gerät oder einen Emulator. Er lädt ein lokal bereitgestelltes DASH-Testvideo aus getrennten Spuren, prüft die fertige MP4 mit Androids MediaExtractor und entfernt die Testdatei. Das kurze Testmuster stammt aus FFmpegs `testsrc2` und `anullsrc`. Dieser Test braucht keinen Zugriff auf YouTube.

## Abhängigkeiten und Lizenz

ClipHafen steht unter der [GNU GPL Version 3](LICENSE). Es nutzt [youtubedl-android](https://github.com/JunkFood02/youtubedl-android) 0.18.1 mit Python, QuickJS und [FFmpeg](https://ffmpeg.org/) sowie [yt-dlp](https://github.com/yt-dlp/yt-dlp/releases/tag/2026.12.12). Für eingebundene Komponenten gelten die jeweiligen Lizenzen.

Die Gradle-Aufgabe `prepareEngine` lädt die festgelegte offizielle yt-dlp-Version beim Build und prüft den SHA-256-Wert. Sie ersetzt damit die ältere Version der Android-Bibliothek. Für ein Update die Version und die veröffentlichte Prüfsumme in [app/build.gradle](app/build.gradle) gemeinsam ändern, die Kompatibilität mit den gebündelten Laufzeitumgebungen prüfen und eine neue APK bauen.
