# Extra Jump – Prüfung vom 22.11.2026

## Build und automatisierte Logikprüfungen

`mvn -o -B clean package` mit Temurin Java 25.0.3, Java-Release 21 und der vorhandenen Paper-26.1.2-Build-59-Projektbasis. Der vollständige Testlauf umfasst **776 Tests ohne Fehler, Fehlschläge oder übersprungene Tests**. Davon sind **33 Tests in `ExtraJumpTest` und fünf in `ExtraJumpAccessTest`** neu.

Geprüft sind:

- Genau ein Luftsprung pro Landung im Beispiel, konfigurierbare Anzahl, ein einzelner Impuls trotz Mehrfachausrüstung, Begrenzung von Stärke und Horizontalgeschwindigkeit.
- Zwei getrennte Tastendrücke, Halten der Taste (auch bereits bei Sitzungserstellung), andere Eingabeänderungen, Sieben-Tick-Grenze, kein mehrfaches Auslösen im selben Tick und ein neues Paar pro weiterem Luftsprung.
- Zwei aufeinanderfolgende Bodenbeobachtungen; ein einzelner Tick, wiederholte Beobachtung im selben Tick, ausgelassene Ticks, veränderte Höhe, Wandkontakt und fehlende Kollisionsfläche reichen nicht.
- Erstausrüstung, Ablegen/Anlegen, Wechsel auf höhere/niedrigere Anzahl und doppelte Quellen in der Luft; alle Quellen teilen dasselbe am Boden bestimmte Spielerbudget.
- Gemeinsame Slot-, Welt-/Job-/Setpfade und persistenter Spieler-Cooldown. Welt- und Setablehnungen werden ausgeübt; die externen Jobdaten werden in diesen neuen Tests nicht durch einen laufenden JobSystem-Server geladen.
- Erneute Voraussetzungenprüfung nach Schutzabfragen, exaktes Originalitem, Definitionsersatz, Reentranz und Teleport bzw. fremde Flugfreigabe im Schutzcallback.
- Creative/Spectator, vorhandene fremde Flugrechte, Pluginflug, Gleiten, getragene Glider/Elytren, Fahrzeuge, Schwimmen, Wasser, Lava und Riptide.
- Teleport, Weltwechsel, Respawn, Tod, Quit/Join, Listenerersatz, Reload, Offlinezustand und Disable; ein neuer Zustand in der Luft erteilt kein Budget. Ein persistenter Cooldown bleibt bei Listener-/Itemwechsel erhalten.
- Keine Schreibzugriffe auf `allowFlight`, `flying`, Fallstrecke oder Unverwundbarkeit.
- Schutzadapter am Start und am Endpunkt des ersten Impulsticks, Ablehnung, Adapter-/Ermittlungsfehler, ungeladene Zielchunks und Weltabweichung. Die Adapter sind hier Testdoubles; der vollständige Schutzplugin-Stack ist kein Bestandteil dieses Tests.
- Laden der tatsächlich ausgelieferten Windsprung-Beispieldatei mit einem zusätzlichen Sprung.

Artefakt: `target/NexoAddon-1.17.0.jar`, einschließlich `ExtraJumpMechanic`, Listener, Boden-/Schutzhelper und `examples/EXTRA_JUMP_CONFIG_EXAMPLE.yml`. Lokales Abschlussprotokoll: `logs/extra-jump-build-20261122.log`; Einzeltestergebnisse in `target/surefire-reports/`. Bestehende Deprecation-/Unsafe-Warnungen verhindern den Build nicht.

## Native Paper-Prüfung

`PaperExtraJumpProbe` besteht auf **Paper 26.1.2-59 (`b8b4a1c`) mit PASS 37**.

Die Probe legt einen synthetisch verbundenen nativen `ServerPlayer` an und führt `ServerboundPlayerInputPacket`s durch Papers tatsächlichen Paketlistener zu `PlayerInputEvent`. Die produktive Mechanic verarbeitet diese Ereignisse. Sie verwendet echte CraftItemStacks, GLIDER-Komponenten und Block-Kollisionsformen. Der Vollblockkontakt bei üblicher negativer Bodengeschwindigkeit, Platten und Zaunoberseiten schalten das Budget frei; Wandkontakt und ein gefälschtes Bodenbit ohne Fläche nicht. Die Beobachterticks und Positionen werden in der Probe gezielt gesetzt.

Außerdem bestätigt sie Sprunglimit, Itemwechsel in der Luft, höhere Anzahl nach Itemwechsel, eine unzureichende Bodenbeobachtung, Reload/Quit, fremde Flugrechte und deren unveränderten Zustand bei Reload/Shutdown, Elytren vor und während des Gleitens, Schwimmen, erfolgreiche und abgebrochene native Teleports, Schutzablehnung sowie ein gemeinsames Budget und einen einzigen Horizontalimpuls bei zwei Quellen.

Die Fallstrecke bleibt beim Sprung bei 18. Anschließend erzeugt der native `causeFallDamage`-Pfad ein reguläres Fall-Schadensereignis und tatsächlichen Gesundheitsverlust. Das bestätigt fehlende Fallschadenimmunität; es simuliert keine vollständige vom Client gespielte Fallkurve.

Lokale Ergebnisse:

- `C:/temp/nexo-extra-jump-probe-build59-20261122/server/PASS`
- `C:/temp/nexo-extra-jump-probe-build59-20261122/server/probe-run.log`

Die Probe startet weder Nexo noch den vollständigen Integrationsstack. Die Eingabepakete werden serverintern erzeugt; ein echter Netzwerkclient, natürliche Spielerbewegung und eine vollständige Login-/Reconnect-Sequenz sind damit nicht geprüft. Die ursprüngliche Probe nahm fälschlich eine feste Blickrichtung an; die korrigierte Prüfung misst die tatsächliche horizontale Impulslänge. Die produktive Sprunglogik musste dafür nicht geändert werden.

Reproduktion in einem frischen isolierten Verzeichnis:

```powershell
./scripts/Prepare-PaperExtraJumpProbe.ps1 `
  -PaperJar <Paper-JAR> `
  -AcceptedEulaFile <vorhandene-akzeptierte-eula.txt> `
  -Maven <mvn.cmd> `
  -RunDirectory C:/temp/nexo-extra-jump-neuer-lauf

Set-Location C:/temp/nexo-extra-jump-neuer-lauf/server
java '-Dterminal.jline=false' '-Dterminal.ansi=false' -Xmx1G -jar paper.jar --nogui
Get-Content PASS # bei Fehlern FAILED und probe-run.log/logs/latest.log prüfen
```

Die Probe bindet ausschließlich `127.0.0.1:29192` und beendet den Server selbst. Für reproduzierbare Ergebnisse müssen Port und frisches Laufverzeichnis verfügbar sein; die Vorbereitung ändert keinen bestehenden Zielserver.

## Noch nötige Tests mit echtem Client auf dem Zielserver

1. Windsprung-Stiefel mit Nexo laden/anlegen. Normal abspringen, innerhalb von sieben Ticks erneut drücken; nach einem Luftsprung weitere Versuche ohne Landung ablehnen. Taste halten, mehrfach drücken und bei mehreren Sprüngen je ein neues Paar prüfen. Unterschiedliche Latenz/TPS sowie Clientversionen/Proxyübersetzung prüfen.
2. Natürlich auf Vollblock, Platte, Treppe und Zaun landen und mindestens zwei Bodenticks abwarten. Erst danach ist das Budget wieder verfügbar. Wandkontakt, Leiterkontakt, Kantenstreifen und sofortiges erneutes Abspringen dürfen keine unbestätigte Auffüllung auslösen. Kontextabhängige Kollisionsflächen wie Pulverschnee separat prüfen.
3. In der Luft Stiefel ablegen, wieder anlegen und gegen eine höhere Anzahl tauschen; kein zusätzliches Budget. Mehrere gültige Items liefern weiterhin nur einen Impuls. Job-, Welt- und Setbedingungen mit den tatsächlich installierten Plugins ändern und erneut prüfen.
4. Vorhandenen `/fly`-Zustand und neu in der Luft erteilte fremde Flugrechte prüfen. Creative/Spectator, Elytrenaktivierung/-flug, Fahrzeuge, Schwimmen und Riptide behalten ihr eigenes Verhalten. Ablegen, Reload und Deaktivieren von NexoAddon dürfen fremde Flugrechte nicht entfernen.
5. Teleport nach oben/in eine andere Welt, Tod/Respawn, echten Logout/Join in der Luft sowie Nexo-/Addon-Reload prüfen: keine neue Luftfreigabe bis zur Bodenbestätigung. Einen laufenden Cooldown dabei ebenfalls prüfen.
6. Aus größerer Höhe mit und ohne Luftsprung fallen. Es muss regulärer, durch Vanilla-Flugbahn/Items bestimmter Fallschaden möglich bleiben. Vollständige Fallkurve, spezielle Landeblöcke und andere Schadensplugins mitprüfen.
7. Vorhandene Regions-/Bewegungsregeln und den realen Anticheat-Stack (z. B. Vulcan) prüfen, einschließlich Abbruch/Änderung eines Velocity-Pakets und Bewegung über Regionsgrenzen. Die Mechanic erteilt keine pauschale Flug-/Anticheat-Ausnahme. Bei nachträglichem Velocity-Abbruch bleibt der Sprung konservativ verbraucht.

Weitere Schutz- und Beobachtungsgrenzen stehen in der [Mechanic-Dokumentation](../mechanics/extra_jump.md). Zusätzliche Folia-Tests oder -Erweiterungen sind nicht Teil dieses Paper-Auftrags.
