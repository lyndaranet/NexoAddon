# Reactive Effect – Prüfung vom 22.11.2026

## Build und automatisierte Tests

- Java: Eclipse Adoptium Temurin 25.0.3; Projekt-Release weiterhin Java 21.
- `mvn -o -B package`: erfolgreich, **650 Tests, 0 Fehler, 0 Fehlschläge, 0 übersprungen**.
- Davon **27** gezielte Tests in `ReactiveEffectTest` und **5** in `TargetEffectAccessTest`.
- Regressionen umfassen unter anderem `IncomingDamageListenerTest`, `ChargedAbilityTest`, `LowHealthTriggerTest`, Effektresistenzen und Damage Guard.
- Build-Artefakt: `target/NexoAddon-1.17.0.jar`; vollständiges Buildprotokoll lokal in `target/reactive-build.log`.
- Vorhandene Deprecation-/Unsafe-Warnungen der Abhängigkeiten/API verhindern den Build nicht.

Geprüft werden Nahkampf, lebende Projektilschützen, fehlende/Block-/tote/offline/entfernte Schützen, Selbst-/Umwelt-/Dornenquellen, abgebrochener oder nicht angewendeter Schaden, Voll-/Teilabsorption, PvP-Opt-in, gezähmte Tiere, Typfilter, Vanilla-Bosse, Ausrüstungs-/Welt-/Set-Rechecks, eindeutige Originalquellen, einmaliger Zufallswurf je Treffer/ID, mehrere Fähigkeits-IDs, widersprüchliche Definitionen, gescheiterte Effekte und Cooldown-Erhalt. Synchrone gegenseitige Auslösung zwischen reaktiven Effekten und bestehenden Schadensreaktionen sowie Wiederherstellung der Reaktionssperre nach Ausnahmen werden separat geprüft.

Die Schutzprüfung wird mit Welt-PvP, Scoreboard-Freundbeschuss, Creative/Spectator, nativer PlotSquared-Entitätsentscheidung (gemockt), dem vorhandenen MysticRifts-Vertrag (Vertragsdoubles), nicht unterstützten/fehlenden/deaktivierten Schutzadaptern und fehlerhaftem WorldGuard-Runtime geprüft. Erfolgreiche echte WorldGuard-Regionsabfragen erfordern weiterhin den vollständigen Serverstack; im reinen Test-Classpath fehlen transitive Runtimeklassen der Integration.

## Native Paper-Proben

Die reale native Probe `PaperReactiveEffectProbe` bestand jeweils **28 Prüfungen**:

| Paper | Ergebnis | SHA-256 des verwendeten Paper-JARs |
|---|---|---|
| 26.1.2-59, `b8b4a1c` (Projektbasis) | PASS 28 | `80b15bb8276ba62afa43cd74644158bdc83f1dc9698df6f902814aa957d7bf1b` |
| 26.1.2-74, `e4e17fc` | PASS 28 | `1d70b1dab9cf4a6de615209a536f3a45a2186240253c428213ce2188ab95e5f7` |

Die Probe verwendet echte native Schadens-/Projektilereignisse, einen Mob in einem aktiven Chunk, zwei synthetisch verbundene Spieler, echte native Trankeffektanwendung und den echten `EffectResistanceListener`. Die Folgetick-Aufgaben werden deterministisch manuell ausgeführt. Die Schutzentscheidung wird injiziert; Nexo und die Schutzplugins werden in dieser Probe nicht gestartet.

Abgedeckt: verzögerte Gesundheitsbestätigung, drei Sekunden Langsamkeit I, Cooldown, spätes Cancel/Nullschaden, vollständige/teilweise native Absorption, Projektilschütze nach Projektilentfernung, unbekannter Schütze, Selbst-/Umweltschaden, Standard-PvP-Sperre und explizite Freigabe, abgelehnte Schutzentscheidung, abgesagte echte Trankereignisse, native Untotenimmunität gegen Gift, Ausrüstungsimmunität, tatsächlich angenommene Dauerverkürzung, Mehrfachausrüstung, Ablegen vor Ausführung, Rekursion sowie native PDC-Fristen über Reload/Quit/Listenerersatz.

Lokale Ergebnisse und Logs:

- `C:/temp/nexo-reactive-effect-probe-build59-20261122/server/PASS` und `probe-run.log`
- `C:/temp/nexo-reactive-effect-probe-20261122/server/PASS` und `probe-run.log`

Reproduktion aus einem PowerShell-Terminal:

```powershell
./scripts/Prepare-PaperReactiveEffectProbe.ps1 `
  -PaperJar <Paper-JAR> `
  -AcceptedEulaFile <vorhandene-akzeptierte-eula.txt> `
  -Maven <mvn.cmd> `
  -RunDirectory C:/temp/nexo-reactive-neuer-lauf

Set-Location C:/temp/nexo-reactive-neuer-lauf/server
java '-Dterminal.jline=false' '-Dterminal.ansi=false' -Xmx1G -jar paper.jar --nogui
Get-Content PASS # oder FAILED und logs/latest.log bei einem Fehler
```

Für einen neuen Lauf ein frisches Verzeichnis verwenden. Die Probe bindet nur `127.0.0.1:29189` und beendet den isolierten Server nach dem Ergebnis automatisch.

## Verbleibende Zielservertests

- Vollständiger Nexo-Bootstrap, Itemreload, echte Job-/Setbedingungen und tatsächlicher Frostpanzer aus der Beispieldatei.
- Echte Clients: Schildausrichtung und vollständiges Blocken; echte Schüsse über längere Strecken; Spieler-/Mob-Immunitäten des installierten Stacks.
- PlotSquared-/WorldGuard-Flags, Region-/Plotgrenzen und Bypässe mit den tatsächlich installierten Versionen; MysticRifts-Teilnehmer/Bosse im realen Lauf.
- Tatsächliche Reconnects und Neustarts einschließlich Speichern/Laden der Spielerdaten. Die Probe testet native PDC-Erhaltung bei Lifecycleaufrufen und Listenerersatz, keinen vollständigen Netzwerk-Reconnect.
- Folia: Eigentums-/Regionswechsel, insbesondere entfernte Schützen. Regionsfremde Ziele werden konservativ verworfen.
- Weitere Schutz-/PvP-Plugins benötigen einen expliziten Entitäts-/Effektadapter. Schaden-Listener allein autorisieren oder verhindern nicht automatisch Langsamkeit; unbekannte registrierte ProtectionLib-Anbieter werden verweigert.

Weitere Integrations- und Herkunftsgrenzen stehen in der [Mechanic-Dokumentation](../mechanics/reactive_effect.md).
