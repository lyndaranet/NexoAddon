# Auto Replant – Prüfung vom 22.11.2026

## Build und Unit-Tests

`mvn -o -B package` erfolgreich: **738 Tests, 0 Fehler, 0 Fehlschläge, 0 übersprungen**. Grundlage: Java 25.0.3, Java-Release 21, vorhandene Paper-26.1.2-Build-59-Projektabhängigkeiten und Nexo 1.22.0-dev.7.

Neu sind **29 Tests in `AutoReplantTest`** und ein zusätzlicher Test für die einmalige Ladung einer nativen Ernte trotz sofortiger Neubepflanzung in `ChargedAbilityTest` (dort insgesamt 34 Tests). Die 20 AreaHarvest-Tests sowie sämtliche übrigen vorhandenen Tests bleiben grün. Das sind 30 zusätzliche Tests gegenüber dem vorherigen Area-Harvest-Stand mit 708 Tests.

Geprüft sind:

- Standardzuordnungen und explizite `minecraft:`-/`nexo:`-Referenzen, unbekannte IDs, nicht unterstützte Pflanzen, ungültige Optionen und Ablehnung von Nexo-`harvesting` am selben Item.
- Das ausgelieferte kombinierte Erntesichel-YAML mit allen vier Pflanzen und gültiger gemeinsamer Zuständigkeit.
- Ein Saatgut aus endgültigen Drops vor Inventarzugriff, optionaler Zugriff auf Hotbar und Hauptinventar, fehlendes Saatgut und deaktivierter Fallback.
- Nexo-Saatgut, Custom-Items mit gleichem Vanilla-Basismaterial, Metadaten ohne Nexo-ID, unveränderte Metadaten bei Verbrauch und vollständiger Rückgabe.
- Buildschutz vor und nach dem Pflanzereignis, `BlockCanBuildEvent`, abgebrochenes `BlockPlaceEvent`, `canBuild=false`, ungültiger/geänderter Boden, veränderte freie Position und fremder Blockersatz während eines Callbacks.
- Fehlgeschlagene Blockänderung, veränderte Inventarquelle und Erhalt des ursprünglichen Slots bei gescheitertem Pflanzen.
- Welt-/Setbedingungen, ersetztes Werkzeug, letzte Ernte mit zerbrochenem Werkzeug, doppelte Listenerzustellung ohne zweiten Verbrauch.
- Native Einzelernte mit finalen Drop-Entities, unveränderten Custom-Identitäten, unterdrückten/abgebrochenen Drops ohne erneuten Loot-Wurf, abgebrochener Ernte, nicht entferntem Block und veralteter Definition.
- Bestätigte Ladung der ursprünglichen Ernte trotz unmittelbar wieder gleichem Pflanzenmaterial; keine zusätzliche Ladung durch Pflanzen.

Artefakt: `target/NexoAddon-1.17.0.jar`, einschließlich `AutoReplantMechanic`, `AutoReplantListener`, `SingleHarvestListener`, erweitertem gemeinsamen `HarvestContext` und `examples/AUTO_REPLANT_CONFIG_EXAMPLE.yml`. Log: `target/auto-replant-build.log`. Die JAR-Einträge wurden geprüft. Bestehende Deprecated-/Unsafe- und Shade-Ressourcenwarnungen verhindern den Build nicht. `git diff --check` ohne Whitespacefehler; vorbestehende Änderungen anderer Mechanics wurden beibehalten.

## Native Paper-Prüfungen

Die finale `PaperAutoReplantProbe` besteht auf beiden vorhandenen Paper-Versionen jeweils **88 Prüfungen**:

| Paper | Ergebnis |
|---|---|
| 26.1.2-59, `b8b4a1c` | PASS 88 |
| 26.1.2-74, `e4e17fc` | PASS 88 |

Die Einzelernte läuft über echtes **`Player.breakBlock`**, native Loot-Tabellen und normale `BlockBreakEvent`-/`BlockDropItemEvent`-Zustellung. Bei allen vier Pflanzen wird an gleicher Position Alter 0 bestätigt. Die gesamte entstandene Itemmenge entspricht der ursprünglichen Lootmenge abzüglich genau einer reservierten Saatguteinheit; bei gescheitertem Nachpflanzen bleibt die gesamte Menge erhalten.

Native Prüfungen bestätigen außerdem Inventar-Fallback bei unterdrückten Drops, fehlendes Saatgut, verweigerte Rechte, CanBuild-Abbruch, Place-Abbruch, späten Rechteentzug, Bodenänderungen, fremden Positionsersatz und veränderte Quellslots. Ein HIGHEST-Dropmodifikator wandelt Karotten in PDC-markierte Custom-Items um: Vanilla-Zuordnung verbraucht diese nicht; explizite Nexo-Zuordnung reserviert genau eine Einheit aus der finalen Liste oder dem Inventar und erhält deren Metadaten bei Rückgabe.

Telekinese wartet vor der nativen Reservierung und verteilt danach die verbleibende Menge. Ein volles Inventar erhält vollständigen Überlauf am Block, ein freies Inventar ausschließlich die unreservierten Ernteitems. Eine 3×3-Flächenernte erzeugt exakt neun Abbauversuche, neun Erntekontexte und neun Pflanzereignisse, auch wenn ein Pflanzlistener einen rekursiven Flächenaufruf versucht. Jede Pflanze steht anschließend mit Alter 0.

Der Bereichspfad prüft echten nativen Werkzeugbruch mit einem verbleibenden Haltbarkeitspunkt: genau die letzte erfolgreiche Pflanze wird nachgepflanzt und das Werkzeug bleibt zerstört. Vanilla-Hacken verschleißen beim gewöhnlichen Abbau dieser Pflanzen mit Härte 0 nicht. Der entsprechende Einzelernte-Bruchtest simuliert deshalb einen Durability-Plugin-Aufruf mit **echtem `ItemStack.damage(1, player)` am nativen Drop-Ereignis**, bevor der bestätigte Abschluss nachpflanzt. Auch dort wird genau einmal nachgepflanzt und das Werkzeug nicht wiederhergestellt.

Die Probe verwendet einen synthetisch verbundenen Spieler, echte Blockzustände/Inventare, reguläre CanBuild-/Place-Ereignisse und manuell ausgeführte Einzeltick-Fallbacks. **Nexo, ProtectionLib und der vollständige Jobs-/Queststack werden nicht gestartet.** Nexo-ID-Auflösung/Existenzprüfung, Schutz-/Regionsabfragen und die Telekinese-Vormerkung sind injiziert; die eigentliche Reservierung, Reconciliation der nativen Entities und Telekinese-Inventar-/Überlaufverteilung laufen unverändert. Dies ist kein vollständiger Nexo- oder Folia-Mehrregionentest.

Ergebnisse:

- `C:/temp/nexo-auto-replant-probe-build59-20261122/server/PASS`, `probe-run.log`
- `C:/temp/nexo-auto-replant-probe-build74-20261122/server/PASS`, `probe-run.log`

Reproduktion in einem frischen isolierten Verzeichnis:

```powershell
./scripts/Prepare-PaperAutoReplantProbe.ps1 `
  -PaperJar <Paper-JAR> `
  -AcceptedEulaFile <vorhandene-akzeptierte-eula.txt> `
  -Maven <mvn.cmd> `
  -RunDirectory C:/temp/nexo-replant-neuer-lauf

Set-Location C:/temp/nexo-replant-neuer-lauf/server
java '-Dterminal.jline=false' '-Dterminal.ansi=false' -Xmx1G -jar paper.jar --nogui
Get-Content PASS # bei Fehlern FAILED und Serverlog prüfen
```

Die Probe bindet ausschließlich `127.0.0.1:29204`; der separate Build-74-Lauf verwendet 29205. Beide Server haben nach ihrem Ergebnis beendet. Kein Deployment auf einen Produktionsserver.

## Verbleibende Integrationstests

- Vollständiger Nexo-Bootstrap, echtes Item-/Configreload, ID-Auflösung und aktive Farming-/Custom-Block-Mechanics. Ablehnung der gleichzeitigen Nexo-`harvesting`-Konfiguration und der nicht unterstützten Custom-Pflanzen.
- Reale ProtectionLib-Adapter, gemischte Plot-/WorldGuard-Pflanzrechte, platzierungsbezogene Tracker und andere BlockCanBuild-/BlockPlace-Listener. Fremde Buchungen/Markierungen eines synthetischen Place-Ereignisses werden nicht zurückgerollt.
- Tatsächliche Telekinese-Vormerkung mit Nexo-Items, Filter, volle/teilvolle Inventare, normale Paket-/Client-Abläufe und installierte Durability-Plugins. Native Verteilung und Überlauf sind bereits geprüft.
- Reale Folia-Regions-/Chunkgrenzen, Entladen während des Ablaufs, Spieler-/Weltwechsel sowie Reload/Quit im vollständigen Schedulerbetrieb. Unit-Tests decken die eigenen Gültigkeitsprüfungen ab; die Proben laufen auf Paper.
- **Externe Jobs-/Quest-Vorabzählungen bleiben offen.** Die bereits dokumentierten Listener aus `jobs-system`, `quest-pass` und `daily-quests` wurden nicht verändert. Ihre Vorabzählungen und separat erzeugten Perk-/Bonusdrops sind nicht durch `auto_replant` abgesichert. Adapter dürfen ursprünglichen nativen Abbau und bestätigtes `AreaHarvestEvent` nicht doppelt zählen; automatische Place-Ereignisse dürfen keine zusätzliche Erntebelohnung auslösen. Siehe [Integrationsgrenzen](../mechanics/auto_replant.md#belohnungen-ladungen-und-bekannte-integrationslücken).
