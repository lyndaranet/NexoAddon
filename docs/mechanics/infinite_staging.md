# Infinite – gemeinsame abschließende Staging-Liste

Stand: 19.11.2026. Umsetzung und Beispiele: [Infinite](infinite.md).

## Lokal ausgeführt

- Vollständiger Maven-Build: `mvn -o -B clean verify`, inklusive Tests und minimiertem/shadiertem Plugin-JAR. Java 25.0.3, Maven 3.9.11, Java-Releaseziel 21; unveränderte Projekt-Abhängigkeiten.
- Regressionen: Config-Loader und Beispiel-YAML, alle Profile, Stackgrenzen, Haupt-/Nebenhand und zwei Exemplar-Tags, Nutzungen einschließlich destroy/keep/consume, Welt/Job/Cooldown, finale Event- und Spawn-/Kesselabbrüche, Legacy-PDC, Reservierungen, Drop-Rollback, Handtausch und Logout mit ausfallender Scheduler-Aufräumaufgabe. Mockito-/Eventtests sind keine vollständige Bukkit-Integration.
- Echter lokaler Paper-Probelauf: **26.1.2-59-main@b8b4a1c**, API 26.1.2.build.59-stable. Offizielles vollständiges Server-JAR, SHA-256 `80b15bb8276ba62afa43cd74644158bdc83f1dc9698df6f902814aa957d7bf1b`. Loopback-Testserver, synthetischer ServerPlayer, echte ItemStacks, NMS-Aktionen und Bukkit-Eventdispatch, kontrollierte Abschlussqueue.
- Der native Probe prüft akzeptierte Aktionen und komplette Stack-Metadaten: Milch/Honig/Suppe/Trinktrank/Steak, größere Foodstacks, abgelehnte Rest-Stacks, voller Hunger und can_always_eat, Milch entfernt Gift, Wasser/Lava/Pulverschnee, Wasserlogging, echter Kessel-Füllstand, gültiger Knochenmehlversuch über Nutzungsstatistik, Raketenstart/Boost mit Flugzeit und Farben, jedes Wurfmaterial sowie abgebrochener Spawn und letzter Wurf. Adapterregistrierung wird geprüft.
- Kein Nexo-/NexoAddon-Bootstrap und kein echter Client im Probe. Die Nexo-ID-Auflösung ist dort durch ein PDC-Testprofil ersetzt. PlotSquared, WorldGuard, reale Jobdaten, Backend-Wechsel und Folia sind nicht durch diesen Lauf abgedeckt.

Die abschließenden Zahlen und Logs sind unter „Ergebnis“ unten festgehalten. Lokale vollständige Logs liegen in `run/infinite-verification/`; sie sind bewusst nicht versioniert.

## Vorbereitung für gemeinsames Staging

- [ ] Repräsentative Serverkombination mit tatsächlich eingesetztem Nexo, NexoAddon, custom-mechanic-plugin, JobSystem, PlotSquared, WorldGuard und vorhandenen Inventar-/Sync-Plugins verwenden. Kein Produktionsserver.
- [ ] Beispiele aus [INFINITE_CONFIG_EXAMPLE.yml](../../src/main/resources/examples/INFINITE_CONFIG_EXAMPLE.yml) beziehungsweise [Testsuite](../../src/main/resources/examples/INFINITE_TESTSUITE_EXAMPLE.yml) laden; Warnungen für neg_* und Legacy-Aliasse prüfen.
- [ ] Log bestätigt genau einen Infinite-Verbrauchsverantwortlichen: alter Lyndara-Infinite-Listener deaktiviert, andere Lyndara-Mechanics weiterhin vorhanden. Neue Items und bereits existierende Jubiläumsitems testen.
- [ ] Vor jedem Fall Anzahl, Nexo-ID, individuelle ID, fremdes PDC, Lore/Name, Modell, Verzauberungen und relevante Komponenten notieren; danach vergleichen. Zwei Exemplare derselben Nexo-ID mit unterschiedlichen Zuständen verwenden.

## Material- und Wirkungstests mit echten Spielern

| Fall | Erwartung | Offen |
|---|---|---|
| Elytra: Haupt-/Nebenhand; letzte Stackeinheit und Stack 64; Flight 1/3, Farben/Explosionen; Job-Perks | Genau ein Boost; Komponenten und Menge bleiben, Perks erzeugen keine zweite Rückgabe. | [ ] |
| Rakete auf Block, beide Hände; Spawn-/Schutzabbruch | Genau eine native Rakete bei Annahme; bei Abbruch keine Rakete, kein Verlust und keine Buchung. | [ ] |
| Armbrust: Laden aus beiden Händen und Inventar; vorhandene geladene Infinite-Rakete; normales Gegenstück | Infinite-Munition wird nicht geladen/abgeschossen; normale Munition bleibt normal. Keine Rückerstattung in Lade-/Schusspfaden. | [ ] |
| Wasser/Lava/Pulverschnee; Platzieren, Wasserlogging, leere/gefüllte Kessel; beide Hände | Normale Vanilla-Wirkung, gleiches volles Item; keine zusätzlichen leeren Eimer. Bereits voller Kessel kostet keine Nutzung. | [ ] |
| Overworld/Nether/End, insbesondere verdunstendes Wasser | Native Dimensionseffekte, keine eigene Platzierung oder Flüssigkeitsausbreitungsbegrenzung. | [ ] |
| Fisch-/Axolotl-/Kaulquappen-Eimer | Kein Infinite-Profil, keine Entity-Vervielfältigung. | [ ] |
| Knochenmehl: Crops, Sapling, Gras, Moos, Wasserpflanzen, ungültiges/maximales Ziel | Eine native Anwendung; gültiger verbrauchender Zufallsversuch ohne sichtbares Wachstum zählt. Ungültiges Ziel ohne Verbrauch zählt nicht. | [ ] |
| Steak, goldenes Essen, PAPER-Food, eigener nativer Consumable | Normale Dauer, Hunger, Sättigung und Effekte; voller Hunger gemäß can_always_eat. Addon trigger:eat läuft einmal. | [ ] |
| Milch/Honig/Suppen/Trinktränke; Selbst-use_remainder | Native Wirkung; kein zusätzlicher Eimer, keine Schüssel/Glasflasche. Rest-Stacks über 1 werden abgelehnt. | [ ] |
| Schnee/Ei/Perle/Wurf- und Verweiltrank; freigegebene XP-Flasche | Ein Wurf pro Annahme; native Flugbahn, Trankdaten, Trefferwirkung und Cooldowns. Späterer Treffer bucht nicht erneut. | [ ] |

## Grenzen, Schutz und Übergänge

- [ ] Alle Profile mit cooldown, gesperrter Welt und unerfülltem/erfülltem requires testen. Ablehnung kontrolliert die native Anwendung und verliert das Item nicht. Kein Umgehen des Cooldowns durch zwei Exemplare oder Relog auf demselben Backend.
- [ ] uses: 2 und uses: 1 mit destroy/keep/consume: genau eine Buchung; letzte erlaubte Aktion einmal; danach entfernt beziehungsweise mit 0 gesperrt. Alte Restzähler übernehmen, nicht auffüllen.
- [ ] Größere unbegrenzte Raketen-/Wurf-/Knochenmehl-/Foodstacks ohne Rest behalten ihre Menge. Größere Eimer-, Rest-Food- und begrenzte Stacks werden ausdrücklich abgelehnt, ohne Mengenänderung.
- [ ] Flüssigkeiten auf eigenem/fremdem Plot, Straße und unbeanspruchtem Plot; WorldGuard-Regionen mit passenden Fluid-/Build-Flags. Keine manuelle Umgehungsplatzierung.
- [ ] Knochenmehl direkt an Schutzgrenzen und Wachstum darüber hinaus, einschließlich Bäumen; alle Änderungen erlauben oder den nativen Vorgang abbrechen.
- [ ] Projektile/Perlen an Plot-/Regionsgrenzen, verbotener Spawn, Treffer und Teleportziel. Ein später abgebrochener Perlenteleport erstattet den bereits akzeptierten Wurf nicht ein zweites Mal.
- [ ] Späte Abbrüche nach Infinite-MONITOR: Consume, Boost/Wurf, ProjectileLaunch, BucketEmpty, CauldronLevelChange und Powder-Snow BlockPlace. Kein Verbrauch, keine zusätzliche Wirkung, keine Nutzung/Cooldownbuchung des abgebrochenen Vorgangs.
- [ ] Direkt nach Anwendung Slotwechsel, Handtausch, Inventarklick/Drag, Drop (auch nachträglich abgebrochen), Logout und Backend-Wechsel. Kein fremdes Exemplar überschreiben, keine Wiederbelebung und keine Umgehung der letzten Nutzung. Einen eventuell einmal abgebrochenen Übergangs-Klick/Drop erneut ausführen.
- [ ] Tod direkt nach akzeptierter Anwendung, mit/ohne KeepInventory und vorhandenen Drop-Plugins: nur den gebundenen offenen Auftrag abschließen, keine allgemeinen Todesverluste erstatten.
- [ ] Creative: normale Aktion ohne zusätzliche Erstattung und ohne Infinite-Nutzungsabzug.
- [ ] Crafting, Verkauf/Handel, Brennstoff, Ein-/Auslagern, normale Drops/Tode, Spender/Werfer: gewöhnlicher Verbrauch beziehungsweise Transfer, kein automatisches Zurückerzeugen.
- [ ] Folia bei Bedarf separat: Region-/Entity-Scheduler, Wachstum über Chunk-/Regionsgrenzen und Disconnect während des Abschlusses. Kein lokaler Test belegt diese Kombination bereits.

## Ergebnis

- Vollständiger Build **bestanden**: 404 Tests, 0 Fehler, 0 Fehlschläge, 0 übersprungen; davon **71 Infinite-Regressionstests**. Das Plugin-JAR wurde erfolgreich erzeugt und minimiert/shadiert.
- Abschließender echter Paper-Probe **bestanden**: **77 Assertions**, auf dem oben genannten offiziellen Build 59 mit den endgültigen Adapterklassen. Native Knochenmehl-Nutzungsbestätigung wurde dabei tatsächlich durchlaufen.
- `git diff --check` ohne Befund. Kein Commit und kein Deployment auf einen bestehenden Server.

Alle obigen Staging-Fälle bleiben offen, bis wir sie gemeinsam mit dem tatsächlichen Pluginverbund und echten Spielern ausgeführt haben. Lokale Simulationen/Probes setzen diese Häkchen nicht automatisch.
