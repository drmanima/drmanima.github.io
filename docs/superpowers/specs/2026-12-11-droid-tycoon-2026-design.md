# Droid Tycoon Companion – Redesign 2026 (kurz)

**Warum:** Die App (v16) wirkt optisch veraltet. Genutzt wird sie am Handy neben dem Spiel, immer nur kurz.

**Ziele:** Look im Stil eines Cockpit-Holo-Displays, mit echter 3D-Szene (Hyperraum-Intro, eigene Sternjäger,
Hologramm-Droide), großer, lesbarer Schrift, Daumen-Navigation unten und installierbar als App (PWA).
Alle Funktionen und gespeicherten Daten (localStorage-Schlüssel) bleiben erhalten.

**Nicht-Ziele:** keine offiziellen Star-Wars-Bilder oder -Logos. Keine Änderung der Rebirth-Daten (RB41–50 erst mit Quelle).

**Anti-Ziele:** Akkufresser im Hintergrund und Datenverlust beim Update.

**Ansätze:** (1) Neuer Look in einer Datei, (2) wie 1 plus installierbar, (3) echtes 3D.
Gewählt wurde 3 + 2: 3D nur als Bühne, pausiert im Hintergrund, mit Sparmodus.

**Umsetzung:**
- Bestehende App-Logik bleibt, Shell und CSS werden neu.
- Tabs: Start, Rebirth, Droiden, Kalender, Mehr (Scourge, Nova, Events, News).
- Three.js und die Schrift Chakra Petch werden inline gebündelt, damit alles offline läuft.
- Ordner `droid-tycoon/` mit Manifest, Service Worker und Icons, gedacht für GitHub Pages.
