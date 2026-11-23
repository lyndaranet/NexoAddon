# Hunger Efficiency – Prüfung vom 22.11.2026

## Build und automatisierte Logikprüfungen

`mvn -o -B clean package` mit der vorhandenen Paper-26.1.2-Build-59-Projektbasis: **888 Tests, 0 Fehler, 0 Fehlschläge, 0 übersprungen**, `BUILD SUCCESS`, Artefakt `target/NexoAddon-1.17.0.jar` (enthält `HungerEfficiencyMechanic`, `HungerEfficiencyListener` und `examples/HUNGER_EFFICIENCY_CONFIG_EXAMPLE.yml`). Protokoll: `logs/hunger-efficiency-build-20261122.log`.

Neu sind **14 Tests in `HungerEfficiencyTest`** (echte `EntityExhaustionEvent`-Objekte, gemockte Spieler/Ausrüstung):

- 0 % (unverändert) und 100 % (Ereigniswert 0, kein Schreiben von Nahrung/Sättigung/Spielerexhaustion), Prozentrechnung auf dem aktuellen Ereigniswert, `%`-Schreibweise.
- Globaler Wert, Wert je Ursache inklusive explizitem `0`/`100` und Überschreibung; jede einzelne Paper-Ursache ist konfigurierbar und beeinflusst nur sich selbst.
- Mehrere Items (Hände, Rüstung): stärkste gültige Reduktion, keine Multiplikation; Quelle mit falschem Slot oder falscher Welt verdrängt keine schwächere gültige Quelle.
- Ausrüstungs-, Definitions-, Welt- und Setwechsel wirken beim jeweils nächsten Ereignis.
- Abgebrochene Ereignisse (`ignoreCancelled`, `HIGH` per Annotation geprüft), bereits veränderte Werte werden skaliert; `0`, negative und `NaN`-Werte bleiben unverändert; Nicht-Spieler bleiben unberührt; Fast-Path nach Reload ohne Konfiguration.
- Strenge Konfigurationsvalidierung (Bereich, Prozenttext, unbekannte Felder/Ursachen/Slots, falscher Abschnitt) und das ausgelieferte Wanderschuhe-Beispiel (30 % bei `sprint` und `jump_sprint`, andere Ursachen unverändert).

Zusätzlich wurde `ProjectileReflectTest` mit `@SuppressWarnings("removal")` versehen: ein bereits vorhandener Aufruf einer zum Entfernen markierten API ließ den Test-Compile des Voll-Builds mit einem javac-Absturz (`this.hashes is null`) scheitern. Keine Logikänderung.

## Native Paper-Prüfung

`PaperHungerEfficiencyProbe` besteht auf **Paper 26.1.2-59 (`b8b4a1c`) mit PASS 22** (`C:/temp/nexo-hunger-efficiency-probe-build59-20261122/server/PASS`, Log `probe-run.log`). Ein synthetisch verbundener nativer `ServerPlayer` löst Papers echten Pfad `causeFoodExhaustion` bzw. `jumpFromGround` aus; die Mechanic arbeitet am echten `EntityExhaustionEvent` und die resultierende `foodData`-Erschöpfung wird gemessen:

- Wanderschuhe: Sprinten und Sprintspringen −30 %, Springen/Schwimmen/Blockabbau unverändert. Nativer Sprungabsprung mit gesetztem Sprint-Flag liefert tatsächlich `JUMP_SPRINT`, ohne Flag `JUMP`.
- 0 % / 100 % (letzteres lässt bestehende Erschöpfung und Nahrung unverändert), stärkste von zwei Quellen, sofortiges Ablegen/Anlegen, falscher Slot.
- Von einem anderen Listener abgebrochenes Ereignis fügt nichts hinzu; ein fremder Listener auf `LOW`, der den Wert verdoppelt, wird anschließend korrekt reduziert; Nahrung/Sättigung bleiben unberührt.

Die Probe startet weder Nexo noch den vollständigen Integrationsstack und nutzt keinen echten Netzwerkclient.

Reproduktion in einem frischen isolierten Verzeichnis:

```powershell
./scripts/Prepare-PaperHungerEfficiencyProbe.ps1 `
  -PaperJar <Paper-JAR> -AcceptedEulaFile <vorhandene-akzeptierte-eula.txt> `
  -Maven <mvn.cmd> -RunDirectory C:/temp/nexo-hunger-efficiency-neuer-lauf
Set-Location C:/temp/nexo-hunger-efficiency-neuer-lauf/server
java '-Dterminal.jline=false' '-Dterminal.ansi=false' -Xmx1G -jar paper.jar --nogui
Get-Content PASS # bei Fehlern FAILED und probe-run.log prüfen
```

Die Probe bindet nur `127.0.0.1:29193` und beendet den Server selbst.

## Noch nötige Tests mit echtem Client auf dem Zielserver

1. Wanderschuhe mit Nexo laden/anlegen; Sprinten, Sprintspringen, normales Springen, Schwimmen und Blockabbau in Survival vergleichen (Hungerleiste/F3 gegen Barfuß über mehrere Minuten). Erwartung: nur Sprinten und Sprintspringen sinken um ca. 30 %.
2. Mehrere Items mit unterschiedlichen Prozentwerten sowie ein Set mit `conditions.sets`, Welt-/Job-Bedingungen mit den tatsächlich installierten Plugins; Wechsel im laufenden Sprint (Inventar, Offhand-Tausch, Teleport in andere Welt).
3. Zusammenspiel mit echten Fremd-Plugins, die `EntityExhaustionEvent` verändern/abbrechen (z. B. Anticheat, Regionsregeln) und mit Hunger-Effekt/Tränken, Regeneration und Verzauberungseffekten.
4. Echte Client-Bewegungsraten bei Lag/hoher Latenz und auf Booten/Pferden/Elytren; welche Ursache Paper dort meldet, ist engine-definiert und nicht von der Mechanic beeinflusst.
5. Nexo- und Addon-Reload mit laufendem Spielbetrieb: neue/entfernte Konfiguration wirkt beim nächsten Ereignis.

Zusätzliche Folia-Tests sind nicht Teil dieses Paper-Auftrags.
