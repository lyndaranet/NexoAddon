# Retaliation Pulse – Prüfung vom 23.11.2026

## Build und automatisierte Tests

- Java: Eclipse Adoptium Temurin 25.0.3; Projekt-Release weiterhin Java 21.
- `mvn -o -B package`: erfolgreich, **921 Tests, 0 Fehler, 0 Fehlschläge, 0 übersprungen** (Gesamtbestand des Branches, inkl. aller bestehenden Mechanic-Tests; Protokoll `target/retaliation-build.log`).
- Davon **33** gezielte Tests in `RetaliationPulseTest`, dazu unverändert grün: `ReactiveEffectTest`, `TargetEffectAccessTest`, Schadens-/Effektresistenz-Regressionen.
- Geprüft: Bestätigung (abgebrochen, geblockt, voll/teilabsorbiert), konfigurierbare Ursachen ohne Angreifer, gemischte Zielgruppen (Spieler, gezähmte Tiere, Dorfbewohner, Rüstungsständer, Wither, Träger, tote Ziele, fremde Welt, fremde Region), `hostile_only`/PvP-Opt-in/allow/deny, Sichtkontakt, Zielbegrenzung mit deterministischem Gleichstand, Begrenzung der Kandidatenprüfung (64), Schutzverweigerung je Ziel, Effektimmunität und Teilerfolg, Cooldown nur bei tatsächlichem Effekt, mehrere Treffer im selben Tick, Mehrfachausrüstung/ein Wurf, getrennte IDs, Rekursion über zweiten Listener, Reentranz, Unequip während der Welle, Equipment-/Welt-Recheck, Tod/Quit/Reload/Close, Cooldown-Erhalt, strikte Konfiguration, Standardwerte, Konfliktdefinitionen, Beispieldatei „Frostwelle“.

## Native Paper-Proben

`PaperRetaliationPulseProbe` bestand jeweils **31 Prüfungen** (Build des finalen Standes):

| Paper | Ergebnis | SHA-256 des Paper-JARs |
|---|---|---|
| 26.1.2-59, `b8b4a1c` | PASS 31 | `80b15bb8276ba62afa43cd74644158bdc83f1dc9698df6f902814aa957d7bf1b` |
| 26.1.2-74, `e4e17fc` | PASS 31 | `1d70b1dab9cf4a6de615209a536f3a45a2186240253c428213ce2188ab95e5f7` |

Abgedeckt mit echten nativen Schadens- und Trankereignissen, aktiven Mobs, echter Kugel-Suche (`loadedNeighbours`), echtem `Player#hasLineOfSight` mit Steinwand, echter Potion-Anwendung und echtem `EffectResistanceListener`: Welle nur über bestätigten Gesundheitsverlust, drei Sekunden Langsamkeit I nur innerhalb des Radius, keine nachgeladenen Chunks, Cooldown, spätes Cancel/Nullschaden/volle und teilweise Absorption, Zielgrenze nächste zuerst, Schutzverweigerung je Ziel, Sichtkontakt, Standard-PvP-Sperre und explizites Opt-in, Untoten-Giftimmunität, Ausrüstungsimmunität, verkürzte Dauer als Erfolg, abgebrochene Potion-Ereignisse, Mehrfachausrüstung, Unequip, Rekursion, zwei Treffer im selben Tick, PDC-Cooldown über Reload/Quit/Listenerersatz sowie Verwerfen ausstehender Wellen bei Reload/Quit/Close.

Grenzen der Probe: Der zweite synthetische Spieler steht nicht im Welt-Entitätsindex und wird dem Kandidatensatz von Hand hinzugefügt; die Schutzentscheidung wird injiziert; Nexo und Schutzplugins laufen nicht; Folgetick-Aufgaben werden manuell ausgeführt; Projektiltreffer sind nur in JUnit (nicht nativ) abgedeckt.

Lokale Ergebnisse: `C:/temp/nexo-retaliation-pulse-probe-build59-final-20261123/server/PASS` und `.../nexo-retaliation-pulse-probe-build74-final-20261123/server/PASS` (jeweils mit `probe-run.log`).

Reproduktion:

```powershell
./scripts/Prepare-PaperRetaliationPulseProbe.ps1 -PaperJar <Paper-JAR> -AcceptedEulaFile <eula.txt> -Maven <mvn.cmd> -RunDirectory <frisches-Verzeichnis-ohne-!>
cd <RunDirectory>/server; java -jar paper.jar --nogui   # PASS oder FAILED prüfen
```

## Verbleibende Zielservertests

- Vollständiger Nexo-Bootstrap und Itemreload mit der echten `frostwelle` aus der Beispieldatei, echte Job-/Set-Bedingungen.
- Echte Clients: Schildblocken, Projektiltreffer auf Distanz, Reconnect/Neustart mit Spielerdatenspeicherung.
- PlotSquared-/WorldGuard-Regionsgrenzen und Bypässe mit installierten Versionen; MysticRifts-Läufe (Teilnehmer/Bosse); weitere Schutz-/PvP-Plugins brauchen einen expliziten Effektadapter.
- Echte Spieler als Ziel im Entitätsindex (Probe fügt sie manuell hinzu), Mobfarm-Last mit vielen Kandidaten.
- Folia-Regionswechsel; Zielplattform ist Paper.
