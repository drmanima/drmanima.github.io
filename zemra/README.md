# Zemra

Eine Android-App für Dr Manima: ein Kristallherz, sechs Welten, sechs Beats.

- `web/` ist die Oberfläche (three.js, WebAudio). `npm install && sh build.sh` baut sie in die App.
- `tools/make_sounds.py` erzeugt alle Klänge, ohne fremde Samples. `tools/make_icon.mjs` zeichnet das Icon.
- `app/` ist die Android-Hülle, ohne Internet-Berechtigung. GitHub Actions baut und testet sie.

Die Beats sind neu. Von den Songs stammen nur Titel und Genre.
Schriften: Anybody und Barlow (SIL Open Font License). 3D: three.js (MIT). Die Texte dazu liegen in `app/src/main/assets/www/licenses.txt`.

## Eigene Aufnahmen

Ein fertiger Song kann den Beat seiner Welt ersetzen. Aufnahme und Chart (`songs.json`: Tempo, erster Schlag, Abschnitte, Noten) liegen nicht in diesem
öffentlichen Repository. `tools/pack.py` packt sie nach dem Build in die APK, danach wird signiert:

    python3 tools/pack.py zemra-unsigned.apk <Ordner mit songs.json und MP3> zemra-gepackt.apk

`tools/test-song` enthält einen kurzen eigenen Beat, mit dem der Emulator-Test diesen Weg prüft.
