# YouTube Downloader

Mit dieser Android-App kannst du mehrere öffentliche YouTube-Videos und Shorts als MP4 mit Ton herunterladen. Sie läuft ab Android 10 und verarbeitet Links direkt auf deinem Gerät.

<img src="docs/start.png" alt="Dunkelblauer Startbildschirm mit Linkfeld und Auflösung" width="300"> <img src="docs/warteschlange.png" alt="Beispiel mit zwei laufenden Downloads und einem wartenden Video" width="300">

## Mehrere Videos speichern

1. Kopiere mehrere Links, am besten einen pro Zeile, und tippe auf **Einfügen**. Du kannst Videos auch nacheinander über **YouTube → Teilen → YouTube Downloader** hinzufügen. Die App zählt jeden erkannten Videolink einmal.
2. Wähle für die Auswahl die maximale Bildhöhe von **360p**, **720p** oder **1080p**. Voreingestellt sind 720p.
3. Tippe auf **Herunterladen**. Zwei Videos laden parallel. Sobald ein Platz frei ist, startet das nächste Video. Währenddessen kannst du weitere Links hinzufügen.
4. In der Warteschlange kannst du einzelne Downloads abbrechen, fehlgeschlagene Videos erneut starten oder mit **Alle abbrechen** die gesamte Warteschlange stoppen. Für getrennte Bild- und Tonspuren erscheint der Fortschritt nacheinander.
5. Die letzten zwölf gespeicherten Videos kannst du direkt in der App öffnen. Unter **Downloads/YouTube Downloader** findest du alle neuen MP4-Dateien.

Enthält ein Videolink eine Playlist, wird nur das ausgewählte Video geladen. Ganze Playlists, aktive Livestreams sowie private, anmeldepflichtige und kopiergeschützte Inhalte werden nicht unterstützt. Lade nur eigene oder ausdrücklich zum Download freigegebene Videos herunter und beachte die YouTube-Nutzungsbedingungen.

## Update von ClipHafen 1.0

Version 1.1 behält die bisherige Android-Paketkennung. Wenn du die mit demselben Schlüssel signierte APK installierst, kannst du die bestehende App aktualisieren. Vorhandene Dateien im Ordner **Downloads/ClipHafen** bleiben an ihrem bisherigen Ort und werden in der Liste der letzten Videos berücksichtigt.

## Speicher und Netzwerk

- Die App benötigt keine allgemeine Speicherberechtigung. Androids MediaStore veröffentlicht die Datei nach dem Kopieren. Plane für temporäre Spuren, das Zusammenfügen und die fertige MP4 zusätzlichen freien Speicher ein.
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

Die erste Zeile prüft die Linkerkennung, die Bedienung, parallele Downloads mit simulierten Transfers, das Abbrechen, Wiederholungen und das Speichern mit einem simulierten Medienanbieter. Der zweite Befehl erfordert ein verbundenes Android-Gerät oder einen Emulator. Er lädt ein lokal bereitgestelltes DASH-Testvideo aus getrennten Spuren, prüft die fertige MP4 mit Androids MediaExtractor und entfernt die Testdatei. Das kurze Testmuster stammt aus FFmpegs `testsrc2` und `anullsrc`. Dieser Test braucht keinen Zugriff auf YouTube.

## Abhängigkeiten und Lizenz

YouTube Downloader steht unter der [GNU GPL Version 3](LICENSE). Es nutzt [youtubedl-android](https://github.com/JunkFood02/youtubedl-android) 0.18.1 mit Python, QuickJS und [FFmpeg](https://ffmpeg.org/) sowie [yt-dlp](https://github.com/yt-dlp/yt-dlp/releases/tag/2026.12.12). Für eingebundene Komponenten gelten die jeweiligen Lizenzen.

Die Gradle-Aufgabe `prepareEngine` lädt die festgelegte offizielle yt-dlp-Version beim Build und prüft den SHA-256-Wert. Sie ersetzt damit die ältere Version der Android-Bibliothek. Für ein Update die Version und die veröffentlichte Prüfsumme in [app/build.gradle](app/build.gradle) gemeinsam ändern, die Kompatibilität mit den gebündelten Laufzeitumgebungen prüfen und eine neue APK bauen.
