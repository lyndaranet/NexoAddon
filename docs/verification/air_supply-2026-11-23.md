# Air Supply – Prüfung vom 23.11.2026

## Build und automatisierte Tests

- Java: Eclipse Adoptium Temurin 25.0.3; Projekt-Release weiterhin Java 21.
- `mvn -o -B clean package`: erfolgreich, **950 Tests, 0 Fehler, 0 Fehlschläge, 0 übersprungen** (Gesamtbestand des Branches, vorher 921; Protokoll `logs/air-supply-build-20261123.log`). Das Artefakt `target/NexoAddon-1.17.0.jar` enthält `AirSupplyMechanic`, `AirSupplyListener` und `examples/AIR_SUPPLY_CONFIG_EXAMPLE.yml`.
- **29 neue Tests in `AirSupplyTest`** (gefälschter Spieler mit Luft-/Maximum-Zustand, echte `EntityAirChangeEvent`-Objekte, Vanilla-Regeln nachgebildet: unter Wasser −1/Tick, an der Luft +4/Tick bis zum Maximum):
  - Kapazität und tatsächlicher Verbrauch/Wiederauffüllung: 600 Ticks Vorrat, Auffüllen nur durch Atmen und bis zum neuen Maximum, Ertrinken weiter erst unter Luft 0, kein Zeitpuffer.
  - Anlegen und Quellenwechsel unter Wasser erzeugen keine Luft (Zähler für jede Erhöhung der Restluft bleibt 0); Ablegen begrenzt auf das neue Maximum, hebt niedrigere und negative Luft nie an.
  - Stärkste Quelle gewinnt, keine Addition; ungültige Quelle (Slot/Welt/Set) verdrängt keine gültige; Weltwechsel und Setbedingungen.
  - Fremde Änderungen: Erhöhung bleibt fremd, Neuberechnung aus dem Live-Wert statt Gesamtwert, Reset auf 300 wird nicht unterschritten, Senkung wird zuerst dem eigenen Anteil angerechnet, `short`-Obergrenze.
  - `EntityAirChangeEvent`: höchstens einmal pro Sekunde, senkt den ausstehenden Wert, keine Rekursion durch eigene Schreibzugriffe, fremde Entitäten ignoriert.
  - Lifecycle: Quit, Tod, Join-Recovery nach Absturz (Marker passt / veraltet / fremd / ungültig), Join mit Item ohne Auffüllung, Reload (neuer Wert, entfernte Mechanic, inaktiver Schnellpfad), Close, Marker nur bei Änderung geschrieben.
  - Strikte Konfiguration, Standardwerte, Beispieldatei „Taucherhelm“, Handler-Prioritäten.
- Alle bestehenden Mechanic-Tests unverändert grün.

## Native Paper-Proben

`PaperAirSupplyProbe` bestand jeweils **62 Prüfungen**:

| Paper | Ergebnis | SHA-256 des Paper-JARs |
|---|---|---|
| 26.1.2-59, `b8b4a1c` | PASS 62 | `80b15bb8276ba62afa43cd74644158bdc83f1dc9698df6f902814aa957d7bf1b` |
| 26.1.2-74, `e4e17fc` | PASS 62 | `1d70b1dab9cf4a6de615209a536f3a45a2186240253c428213ce2188ab95e5f7` |

Abgedeckt mit der echten Engine (`LivingEntity#baseTick` in einem Wasserwürfel, echtes `detectEquipmentUpdates` mit `EntityEquipmentChangedEvent`, echte Luft-, Trank- und Quit-Ereignisse, echte Spielerdatei):

- Vanilla-Ausgangswerte (300/300), 1 Luft pro Tick unter Wasser; rohes `setMaximumAir` füllt nicht (Grundannahme der Mechanic).
- Anlegen unter Wasser: Maximum 600, Restluft unverändert; Tauchen verbraucht wie Vanilla; Auftauchen füllt +4/Tick bis 600; voller Vorrat hält 600 Ticks.
- **Kein Ertrinkungsschutz:** Bei Luft −20 entsteht weiterhin Ertrinkungsschaden (echter Spieler mit `hasClientLoaded`).
- *Atmung*-Äquivalent (`OXYGEN_BONUS` +3): Verbrauch auf rund ein Viertel, Maximum unberührt. Wasseratmung: Auffüllung bis zum erhöhten Maximum (Vanilla-Verhalten). Blasensäule: Auffüllung +4/Tick bis 600.
- Ablegen: Kappung auf 300, negative Luft (−5) bleibt, niedrigere Luft (120) bleibt; Quellenwechsel 300↔500 ohne Luftgewinn; zwei Quellen addieren sich nicht.
- Fremde Änderungen (relative Erhöhung, absoluter Reset), Obergrenze `Short.MAX_VALUE`.
- **Persistenz:** `Bukkit.MaxAirSupply` und der Marker `air_supply_grant` stehen tatsächlich in der gespeicherten Spielerdatei; simulierter Absturz + neue Sitzung (frischer Listener, echter PDC-Marker) entfernt den Anteil, kappt statt aufzufüllen und löscht den Marker; nach echtem `PlayerQuitEvent` ist die gespeicherte Datei sauber.
- Echter Tod (`setHealth(0)`): Anteil und Marker entfernt, `ServerPlayer#reset()` (der Respawn-Pfad von `PlayerList`) füllt nur auf Vanilla-300. Reload (neuer Wert, entfernte Mechanic) und Close.
- Keine neuen Scheduler-Tasks über den gesamten Ablauf.

Grenzen der Probe: Synthetischer Spieler (kein Netzwerkclient, nicht im Welt-Entitätsindex; Zeit schreitet nur über manuelle `baseTick`-Aufrufe voran); Join, Respawn mit neuem Entity und Weltwechsel laufen als Methodenaufrufe beziehungsweise `reset()`, nicht über echte Pakete; Nexo und Job-/Schutzplugins laufen nicht.

Lokale Ergebnisse: `C:/temp/nexo-air-supply-probe-build59-20261123/server/PASS` und `.../nexo-air-supply-probe-build74-20261123/server/PASS` (jeweils mit `probe-run.log`).

Reproduktion:

```powershell
./scripts/Prepare-PaperAirSupplyProbe.ps1 -PaperJar <Paper-JAR> -AcceptedEulaFile <eula.txt> -Maven <mvn.cmd> -RunDirectory <frisches-Verzeichnis-ohne-!>
cd <RunDirectory>/server; java -jar paper.jar --nogui   # PASS oder FAILED prüfen
```

## Verbleibende Zielservertests

- Vollständiger Nexo-Bootstrap und Item-Reload mit dem echten `taucherhelm` aus der Beispieldatei; echte Job-/Set-Bedingungen (Job-Wechsel im Wasser: Neuprüfung höchstens einmal pro Sekunde).
- Echte Clients: Luftleiste mit 600 Ticks (Darstellung der Blasen), Anlegen/Wechseln unter Wasser, Reconnect, Tod und Respawn mit und ohne Keep-Inventory, Serverneustart mit Spielerdatenspeicherung, Kill-Absturz-Recovery.
- Echte Atmung-Verzauberung (Zusammenspiel der Zeiten), Conduit/Wasseratmung, Blasensäulen im Spiel.
- Fremd-Plugins, die das Luftmaximum setzen (Verhalten bei absoluten Werten, die dem zuletzt geschriebenen entsprechen, ist nicht unterscheidbar; siehe Dokumentation).
- Folia-Regionswechsel; Zielplattform ist Paper.
