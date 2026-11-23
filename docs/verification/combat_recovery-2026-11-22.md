# Combat Recovery – Prüfung vom 22.11.2026

## Build und Unit-Tests

`mvn -o -B package` ist erfolgreich: **687 Tests, 0 Fehler, 0 Fehlschläge, 0 übersprungen**. Davon sind **37 neue Tests** in `CombatRecoveryTest`. Gebaut mit Temurin Java 25.0.3, Java-Release 21 und der vorhandenen Paper-26.1.2-Build-59-Projektbasis.

Geprüft sind:

- Ausgeteilter und erlittener bestätigter Gesundheitsverlust; abgebrochene, auf null gesetzte, vollständig absorbierte und nicht angewendete Treffer zählen nicht.
- Kampf- und Umweltunterbrechungen, genaue Warte-/Intervallgrenzen, neues Budget ausschließlich durch einen neuen wirksamen Treffer.
- Lebende Projektilschützen, verschwundene Projektile, fehlende/Block-Schützen und zugeordneter Magieschaden; regionsfremde Schützen verwenden nur auf dem eigenen Thread veröffentlichte Originalbindungen. Heilung wartet auf unbestätigte ausgeteilte Treffer.
- Abgesagte, verringerte, erhöhte, nicht endliche, negative und wirkungslose Heilungsereignisse; fremde Heilung im Callback verbraucht kein eigenes Budget.
- Budget- und Laufzeitgrenzen, Bruchteilsbudgets ohne Überschreitung durch native Float-Rundung, keine nachgeholten Heilungsserien nach Lag.
- Volle Gesundheit, aktuelle/geänderte Maximalgesundheit, Laufzeitablauf während eines Heilungslisteners und fehlende Gesundheit ohne neue Kampfgrundlage.
- Gemeinsame Slot-/Welt-/Setprüfungen, Mehrfachausrüstung derselben ID, alternative Originalquellen, Item-/Definitionsersatz, unabhängige IDs und Definitionenkonflikte.
- Schaden, Ablegen oder Logout im Heilungscallback; Reconnect, Reload, Listenerersatz, Tod, Offlinezustand, ausstehende alte Sitzungen, tödliche Treffer und entfernte Opfer.

Bestehende Tests für `reactive_effect`, Low Health Trigger, Charged Ability, Damage Guard, eingehende Schadensreaktionen und Effektverwaltung sind im vollständigen Lauf ebenfalls grün. Die bestehende Quellenauflösung wurde für Combat Recovery um eine allgemeine Variante ergänzt; die engeren Auslöseursachen von `reactive_effect` bleiben unverändert.

Artefakt: `target/NexoAddon-1.17.0.jar`. Buildprotokoll lokal: `target/recovery-build.log`. Die weiterhin vorhandenen API-/Unsafe-Warnungen verhindern den Build nicht. `git diff --check` ist ohne Whitespace-Fehler; die JAR enthält Mechanic, Listener, Heilungshelper und Beispieldatei.

## Native Paper-Prüfungen

`PaperCombatRecoveryProbe` bestand mit der fertigen Implementierung auf beiden Versionen jeweils **40 Prüfungen**:

| Paper | Ergebnis |
|---|---|
| 26.1.2-59, `b8b4a1c` | PASS 40 |
| 26.1.2-74, `e4e17fc` | PASS 40 |

Die Probe verwendet einen synthetisch verbundenen Spieler, einen echten Mob in einem aktiven Chunk, native Nahkampf-/Projektil-/Umwelt-/Absorptionspfade und reguläre `EntityRegainHealthEvent`s. Die Zeit und die pro Entität ausgeführten Beobachterticks sind deterministisch gesteuert. Nexo und der vollständige Integrationsstack werden nicht gestartet; es werden keine echten 8-Sekunden-Wartezeiten oder Netzwerk-Reconnects simuliert.

Native Prüfungen bestätigen unter anderem: keine Erholung nur wegen fehlender Gesundheit, erste Heilung nach acht Sekunden, sechs Lebenspunkte Gesamtbudget, Kampf-/Umweltunterbrechung, späte Schadensabbrüche, Nullschaden, Voll-/Teilabsorption, Projektilzuordnung nach Projektilentfernung, unbekannte Schützen, abgesagte/geänderte Heilung, externes Heilen im Callback, aktuelle Maximalgesundheit, volle Gesundheit, Laufzeitgrenzen, Bruchteilsbudget, Mehrfachausrüstung, Ablegen, Schaden während der Heilung, Reload/Quit/Listenerersatz, ungültige alte Schadensbelege und echter nativer Tod.

Lokale Ergebnisse:

- `C:/temp/nexo-combat-recovery-probe-build59-20261122/server/PASS` und `probe-run.log`
- `C:/temp/nexo-combat-recovery-probe-build74-20261122/server/PASS` und `probe-run.log`

Reproduktion mit einem frischen isolierten Verzeichnis:

```powershell
./scripts/Prepare-PaperCombatRecoveryProbe.ps1 `
  -PaperJar <Paper-JAR> `
  -AcceptedEulaFile <vorhandene-akzeptierte-eula.txt> `
  -Maven <mvn.cmd> `
  -RunDirectory C:/temp/nexo-recovery-neuer-lauf

Set-Location C:/temp/nexo-recovery-neuer-lauf/server
java '-Dterminal.jline=false' '-Dterminal.ansi=false' -Xmx1G -jar paper.jar --nogui
Get-Content PASS # bei Fehlern FAILED und logs/latest.log prüfen
```

Die vorbereitete Probe bindet nur `127.0.0.1:29190` und beendet den Server nach dem Ergebnis. Für die zusätzliche parallele Build-74-Prüfung wurde lokal Port 29191 verwendet.

## Verbleibende Zielservertests

- Vollständiger Nexo-Bootstrap und das mitgelieferte Brustplattenbeispiel einschließlich tatsächlichem Itemreload, Job- und Setvoraussetzungen.
- Echte Clients, Schildblocken, Schutzplugin-Abbrüche, natürliche Regeneration und die tatsächlich installierten Plugins, die Heilungsereignisse ändern oder abbrechen.
- Echte Reconnects, Neustarts und Reloadbefehle. Die automatisierten Prüfungen verifizieren Sitzungsinvalidierung und Listenerersatz, keinen vollständigen Netzwerk-Login.
- Reale Folia-Regionen: entfernte Projektilschützen, gleichzeitiger Kampf auf mehreren Regionen, Regions-/Weltwechsel sowie Entitätsentfernung. Unit-Tests prüfen die Eigentümertrennung und Nachrichtenzustellung, die nativen Proben laufen auf Paper.
- Serverlast und normale Schedulerintervalle im realen Betrieb. Die Implementierung holt ausgefallene Schritte nicht als Heilungsburst nach.

Direkte Gesundheitsmanipulationen fremder Plugins ohne passende Ereignisse bleiben eine Grenze der ereignisbasierten Schadenszuordnung. Weitere Semantik und Grenzen sind in der [Mechanic-Dokumentation](../mechanics/combat_recovery.md) beschrieben.
