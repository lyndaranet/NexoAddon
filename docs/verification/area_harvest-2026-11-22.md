# Area Harvest – Prüfung vom 22.11.2026

Dieser Bericht beschreibt den ursprünglichen Area-Harvest-Stand. Das anschließend implementierte `auto_replant` und die gemeinsame native Einzelernte sind im [Auto-Replant-Prüfbericht](auto_replant-2026-11-22.md) dokumentiert.

## Build und Tests

`mvn -o -B package` erfolgreich auf Java 25.0.3 mit Java-Release 21 und der vorhandenen Paper-26.1.2-Build-59-Basis: **708 Tests, 0 Fehler, 0 Fehlschläge, 0 übersprungen**. Davon **20 neue Tests in `AreaHarvestTest`** sowie **ein zusätzlicher Erntebelegtest in `ChargedAbilityTest`** (dort insgesamt 33 Tests).

Geprüft: exakte maximale Reife aller vier Standardpflanzen; horizontale Geometrie und harte Radius-/Flächenlimits; ungültige Konfigurationen; gemischte Einzelrechte; verweigerte und im Ereignis entzogene Rechte; abgebrochene Interaktionen/Blockereignisse; fremde Blockentfernung; fehlgeschlagene eigene Entfernung; Werkzeugersatz; Erfolgslimit statt Versuchslimit; keine Kosten/Cooldowns bei fehlendem Erfolg; gemeinsame Welt-/Setbedingungen; Telekinese mit vollem Inventar; normale Drops; unterdrückte Drops ohne Loot-Ermittlung; Werkzeugbruch; Rekursion/erneute Zustellung; eindeutige Zuständigkeit gegenüber Nexo; bestätigte Ladungen trotz anschließender Neubepflanzung.

Artefakt: `target/NexoAddon-1.17.0.jar`, einschließlich Mechanic, Listener, Ereignis, Kontext und `examples/AREA_HARVEST_CONFIG_EXAMPLE.yml`. Buildprotokoll: `target/area-harvest-build.log`. `git diff --check` ohne Whitespacefehler; bestehende API-/Unsafe-Warnungen verhindern den Build nicht. Bereits vorhandene Änderungen anderer Mechanics wurden beibehalten.

## Native Paper-Proben

Die finale `PaperAreaHarvestProbe` bestand auf beiden vorhandenen Versionen jeweils **185 native Prüfungen**:

| Paper | Ergebnis |
|---|---|
| 26.1.2-59, `b8b4a1c` | PASS 185 |
| 26.1.2-74, `e4e17fc` | PASS 185 |

Echte Blockzustände und native Loot-Tabellen prüfen alle vier Pflanzen, Reife, HIGHEST-Abbruch, gemischte Einzelrechte, genau einen normalen Abbauversuch/Ernteabschluss pro Pflanze, Erfolgslimit, Rekursionsschutz, tatsächlichen nativen Werkzeugbruch, Nutzungskosten, persistenten Cooldown erst nach Erfolg, keinen Verbrauch bei abgebrochenen Ernten, Telekinese und vollständigen Inventarüberlauf. Die Saatgutprobe reserviert eine Karotte aus denselben Drops, gibt sie nach simuliertem Pflanzfehlschlag zurück, verweigert die zweite Rückgabe und reserviert sie erneut; nach Lieferung sind Reservierung und doppelte Lieferung gesperrt. Der Überlauf entspricht exakt der einmal beobachteten Lootmenge abzüglich einer reservierten Karotte.

Die Verzauberungsprobe verwendet echte Fortune-III-Lootberechnung mit 64 Ernten und beobachtete Weizensamenmengen über dem unverzauberten Maximum; die Werkzeugkopie trägt bei jeder Ernte weiterhin Fortune III. Silk Touch wird ebenfalls mit echter nativer Ermittlung geprüft. Paper-Schadensereignisse und das tatsächlich geleerte Werkzeugslot bestätigen den Bruchpfad.

Die Probe verwendet einen synthetisch verbundenen Spieler, echte Inventare und Bukkit-Ereigniszustellung. **Nexo, ProtectionLib und der Jobs-/Queststack werden nicht gestartet.** Item-ID-Auflösung, Vanilla-Zuordnung sowie Schutz-/Regionszuständigkeit sind injizierte Adapter. Chunk-/Regionsfilter sind im Unit-Test kontrolliert; die Proben sind keine echten Folia-Mehrregionentests. Die Probe führt keinen Client-Netzwerklogin aus. Die frühere erste Build-59-Probe mit 179 Prüfungen wurde durch den finalen 185er-Lauf ersetzt.

Lokale Ergebnisse und Serverprotokolle:

- `C:/temp/nexo-area-harvest-probe-build59-20261122-final/server/PASS`, `probe-run.log`
- `C:/temp/nexo-area-harvest-probe-build74-20261122/server/PASS`, `probe-run.log`

Reproduktion in einem frischen isolierten Verzeichnis:

```powershell
./scripts/Prepare-PaperAreaHarvestProbe.ps1 `
  -PaperJar <Paper-JAR> `
  -AcceptedEulaFile <vorhandene-akzeptierte-eula.txt> `
  -Maven <mvn.cmd> `
  -RunDirectory C:/temp/nexo-harvest-neuer-lauf

Set-Location C:/temp/nexo-harvest-neuer-lauf/server
java '-Dterminal.jline=false' '-Dterminal.ansi=false' -Xmx1G -jar paper.jar --nogui
Get-Content PASS # bei Fehlern FAILED und probe-run.log/logs/latest.log prüfen
```

Standardport der Probe: ausschließlich `127.0.0.1:29194`; für den separaten Build-74-Lauf wurde 29195 verwendet. Beide Server haben nach dem Ergebnis beendet. Keine Änderung oder Bereitstellung auf einem Produktionsserver.

## Verbleibende Zielservertests und Integrationsarbeit

- Vollständiger Nexo-Bootstrap, echtes Erntesichel-Item, Reload sowie Ablehnung der doppelten `harvesting`-/`area_harvest`-Konfiguration. Slot-, Job- und Setvoraussetzungen mit realer Ausrüstung.
- Installierte Schutzplugins (z. B. gemischte Plot-/WorldGuard-Rechte) und deren Ereignisabbrüche; eigene Nexo-Pflanzen werden absichtlich ausgeschlossen.
- **Jobs-/Questadapter müssen den Versuchstyp ausschließen und nur das bestätigte `AreaHarvestEvent` zählen.** Lokal geprüfte `jobs-system`, `quest-pass` und `daily-quests` besitzen noch eigene Vorereigniszähler; JobSystem-Perks können zusätzliche eigene Drops erzeugen. Diese externen Projekte wurden nicht verändert. Ausschließlich erfolgreiche Fremdpluginbelohnungen und ein gemeinsamer Perk-Droppool sind mit deren bestehenden Listenern noch nicht garantiert. Einzelheiten und betroffene Listener stehen in der [Mechanic-Dokumentation](../mechanics/area_harvest.md#jobs-quests-und-ladungen).
- Wirkliche Folia-Regions-/Chunkgrenzen und gleichzeitig aktive Spieler, laufendes Entladen, echte Clients, Custom-Durability-Plugins, volle/teilvolle Inventare mit realen Telekinese-Filtern und dem kompletten Dropstack.
- `auto_replant` ist vorbereitet, aber hier nicht implementiert: Ein künftiger Adapter muss Saatgutreservierung, Buildschutz, Pflanzabbruch und Rückgabe bei fehlgeschlagenem Pflanzen zusammen testen.
