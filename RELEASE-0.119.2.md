# Termux DOT Chat 0.119.2 – Release-Kandidat

- Projekt-Cockpit für normal formulierte Projektfragen, priorisierte nächste Schritte und Integrationsvorschläge.
- Lokaler Git-Stand, nachvollziehbarer Ablauf und begrenzte Prüfungen. Eingriffe nur im freigegebenen lokalen Arbeitsbereich.
- Ollama-Diagnose und lokaler Streaming-Test; Projektgedächtnis ohne Netz.

## Veröffentlichungsgates

1. Pflichtprüfungen für den genauen Kandidaten abwarten. Der signierte Kandidat muss im Android-Emulator installiert und mit dem Chat-Smoke geprüft werden.
2. In GitHub Actions die vorhandenen, autorisierten Signing-Secrets verwenden. Als Repository-Variable `ANDROID_RELEASE_CERT_SHA256` den öffentlich prüfbaren 64-stelligen SHA-256-Fingerabdruck einer vertrauenswürdigen **Produktions**-APK hinterlegen. Nicht den Debug-/QA-Signer einsetzen. Schlüssel und Passwörter nie in Chats oder Logs teilen.
3. Das Upgrade von einer bereits produktionssignierten Vorgänger-APK inklusive Datenübernahme und Serveranbindung separat prüfen. Die Debug-APK ist dafür keine Produktionsreferenz.
4. ARM64-APK, Prüfsummen und bestätigte Release-Notizen erst nach den Gates veröffentlichen. Keine Tags oder bestehenden Releases überschreiben. Der Build-Kandidat ist kein GitHub Release.

Stand: vorbereitet, nicht veröffentlicht. Modell-Live-Nachweis im Android-16-Emulator ist kein Test auf einem physischen Handy.
