# Lifesteal – Prüfung vom 22.11.2026

## Ergebnis und Kompatibilität

Die Altmechanik wurde auf bestätigten Gesundheitsverlust und reguläre Heilungsereignisse umgestellt. Der Key `Mechanics.lifesteal` und die vier bisherigen Werte bleiben erhalten. Ohne neue Optionen gelten weiterhin Haupthand/Nahkampf, keine Projektile, 100 % Chance, kein Cooldown und keine zusätzlichen Ziel-, Haustier-, Boss-, PvP- oder Setrestriktionen.

Die alte Datei `src/main/resources/examples/LIFESTEAL_CONFIG_EXAMPLE.yml` wurde nicht verändert. Ihr SHA-256 stimmt mit der bytegenauen Regressionstest-Fixture `src/test/resources/lifesteal-legacy.yml` überein:

```text
8934e02a28b223a45b502a3ae3d32b2cbb67cc739426de87ac125b079b5805c2
```

Geprüft sind alle drei enthaltenen Altitems: minimale Konfiguration, vollständige Konfiguration und Variante mit `affect_undead: true`. Zusätzlich ruft ein Test den tatsächlichen Itemloader auf: Ohne `percentage` bleibt die Mechanik inaktiv; mit den bisherigen vier Werten lädt sie unverändert und verändert auch die eingelesene YAML nicht. Die numerische Bukkit-Interpretation sowie positive/fehlende Grenzwerte und Prozentsätze über 100 werden beibehalten.

Das neue Beispiel liegt separat in `LIFESTEAL_COOLDOWN_CONFIG_EXAMPLE.yml`: 10 % Lebensraub, maximal zwei Lebenspunkte und zwei Sekunden Erfolgscooldown. Dort sind Zielbeschränkungen ausdrücklich konfiguriert; sie werden nicht in alte Items übertragen.

Die [Mechanic-Dokumentation](../mechanics/lifesteal.md) trennt unverändertes Altverhalten, gezielte Fehlerkorrekturen und optionale Erweiterungen. Absorption/Overkill, Nullschaden mit Mindestheilung, Heilungsabbruch und Sekundärschaden können die Heilung gegenüber dem früheren fehlerhaften Verhalten reduzieren. Die Heilung wartet gewöhnlich bis zum Folgetick auf die tatsächliche Schadensbestätigung. Dafür ist keine YAML-Migration nötig.

## Vollständiger Build und Regressionstests

Erfolgreich mit Java 25.0.3 und Projekt-Release 21:

```powershell
& '<mvn.cmd>' -o -B '-Dmaven.compiler.fork=true' clean package
```

**874 Tests, 0 Fehler, 0 Fehlschläge, 0 übersprungen**, darunter **33 neue Lifesteal-Tests**. Alle bestehenden Tests der gemeinsam verwendeten Ziel-, Schutz-, Ausrüstungs-, Heilungs- und Kampfbausteine liefen mit. Der separate Compilerprozess verwendet den bereits beim Projekt bewährten Workaround für den lokalen In-Process-javac-Absturz.

Die gezielten Tests decken ab:

- Alte Minimal-/Vollkonfigurationen, ursprüngliche Aktivierung, unveränderte Datei, Einheiten und Defaults; keine impliziten PvP-/Haustier-/Bossrestriktionen.
- Nullschaden und positiver Ereignisschaden ohne tatsächlichen Lebensverlust trotz Mindestheilung; Mindestheilung höchstens tatsächlicher Verlust; tödlicher Overkill und verbleibendes Viertel-Leben.
- Absorptions-/Schadensgrenzen, zwei Treffer in einem Tick, verschachtelte Schadensereignisse, fremde Folgetreffer und Heilung zwischen Treffern. Identische Ereignisse und Mehrfachausrüstung werden nicht doppelt abgerechnet.
- Abbruch/Nullsetzung nach der frühen Beobachtung; volle Gesundheit; abgebrochene, verringerte, erhöhte und auf null geänderte Heilung; während des Heilungsereignisses geänderte Maximalgesundheit. Fremde Callback-Heilung zählt nicht als eigener Erfolg.
- Cooldown erst nach tatsächlicher eigener Heilung, erster erfolgreicher Treffer desselben Ticks, abgebrochener erster Treffer ohne Sperre des zweiten, globale Reihenfolge über mehrere Ziele; kein Ansparen von Treffern während der Sperre bis zum Fristablauf; Erhaltung bei Ausrüstungswechsel, Reload, Quit und Listenerersatz.
- Chance und ungültige neue Optionen; ausdrückliche PvP-/Haustier-/Typ-/Slot-/Welt-/Setbedingungen; Schutzverweigerung und spätere Schutzänderung.
- Optionale Abschussbindung, unbekannte Herkunft, ausgetauschtes Abschussitem, abgesagter Abschuss und Reflexionsmarkierung; alte Konfigurationen bleiben ohne Projektilunterstützung.
- Herkunftsmarkierung von Zusatzschaden, erneuter Schaden aus einem Heilungslistener und reentrante Ausführung; bereits verdienter Nahkampftreffer nach Waffenwechsel oder Waffenbruch.

Buildlog: `C:/temp/nexo-lifesteal-build-20261122.log`.

Artefakt: `target/NexoAddon-1.17.0.jar`, SHA-256:

```text
8fabc01a68a3cf81123f1f594311095169f4996c67f9c384bbefc6f355804906
```

Der JAR enthält die neuen Listener-/Konfigurationsklassen sowie beide Beispielressourcen.

## Native Paper-Proben

`PaperLifeStealProbe` führt reale native Schadens-/Absorptions-/Todespfade und echte `EntityRegainHealthEvent`-Dispatches aus. Sie nutzt zwei synthetisch verbundene native Spieler und einen Villager in einem aktiven Chunk. Der Bogen-Abschuss wird synthetisch über die echte Handlerliste registriert; Uhr und Abschluss-Flush werden manuell gesteuert. Schutzentscheidungen sind injiziert. Ein vollständiger Nexo- oder Schutzplugin-Bootstrap findet nicht statt.

| Paper | Ergebnis | SHA-256 Paper-JAR |
|---|---|---|
| 26.1.2-59, `b8b4a1c` | PASS 52 | `80b15bb8276ba62afa43cd74644158bdc83f1dc9698df6f902814aa957d7bf1b` |
| 26.1.2-74, `e4e17fc` | PASS 52 | `1d70b1dab9cf4a6de615209a536f3a45a2186240253c428213ce2188ab95e5f7` |

Die 52 nativen Prüfungen umfassen insbesondere echte volle/teilweise Absorption, tödliche Treffer und Overkill, Mindestheilung bei Nullverlust, mehrere/verschachtelte Treffer, fremden Folgeschaden, alte Nahkampf-/PvP-Defaults, neue PvP-Sperre, Heilungsabbruch/Änderung, Maximalgesundheit, Chance, Cooldown/PDC einschließlich Treffer direkt vor und an der Ablaufgrenze, Mehrfachausrüstung, Projektilbindung und Projektilentfernung, Itemwechsel, Reflexionskennzeichnung sowie rekursive Zusatzschäden.

Ergebnisse und Logs jeweils in `PASS` und `probe-run.log`:

- `C:/temp/nexo-lifesteal-probe-build59-20261122-final/server/`
- `C:/temp/nexo-lifesteal-probe-build74-20261122-final/server/`

Die in beiden finalen Proben verwendete `LifeStealListener.class` stimmt per SHA-256 mit der Klasse des finalen Builds überein.

Reproduktion in einem frischen isolierten Verzeichnis ohne `!` im Pfad:

```powershell
./scripts/Prepare-PaperLifeStealProbe.ps1 `
  -PaperJar <Paper-JAR> `
  -AcceptedEulaFile <bereits-akzeptierte-eula.txt> `
  -Maven <mvn.cmd> `
  -RunDirectory C:/temp/nexo-lifesteal-neuer-lauf

Set-Location C:/temp/nexo-lifesteal-neuer-lauf/server
java '-Dterminal.jline=false' '-Dterminal.ansi=false' -Xmx1G -jar paper.jar --nogui
Get-Content PASS # bei Fehler FAILED und probe-run.log lesen
```

Die Probe bindet nur `127.0.0.1:29194` und beendet den Server selbst. Läufe mit diesem Port nacheinander starten.

## Verbleibende Integrationstests und Grenzen

- Vollständiger Nexo-Bootstrap mit echten alten Inventaritems und dem neuen Beispiel, tatsächliche Itemreloads und installierte Job-/Setbedingungen. Der echte Itemloader ist als Regression getestet, aber kein vollständiger Zielserverstart mit allen Plugins.
- Echte Clients: natürliche Nahkampf-/Sweep-Treffer, natürliche Bogen-/Armbrustabschüsse und Papers `PlayerLaunchProjectileEvent`, Itemwechsel, Waffenbruch sowie Darstellung der typischerweise einen Tick verzögerten Heilung. Die native Probe registriert den Abschuss synthetisch; sie testet kein Netzwerkpaket eines Clients.
- Laufende PlotSquared-/WorldGuard-/Rift-Integrationen, Teams, PvP-Flags und deren Änderungen mit den tatsächlich installierten Pluginversionen. Die gemeinsamen Adaptertests laufen im Gesamtbuild; die native Lifesteal-Probe verwendet eine injizierte Schutzentscheidung. Abgesagte echte Schadens-/Heilungsereignisse wurden nativ geprüft.
- Vollständiger Reconnect/Neustart mit Speichern und Laden des Spieler-PDC einschließlich gegebenenfalls eingesetzter Synchronisationsplugins. Getestet ist native PDC-Erhaltung über Lifecycleaufrufe und Listenerersatz, kein vollständiger Netzwerk-Reconnect.
- Plugins, die Gesundheit direkt mit `setHealth` verändern oder native Schadensanwendung außerhalb der regulären Ereignisgrenzen ersetzen, sowie nachgelagerte verschachtelte MONITOR-Callbacks, Totem-/Resurrect-/Custom-Mob-Pfade und extreme Schedulerlast müssen im vollständigen Stack geprüft werden. Die Zuordnung zählt jeden beobachteten Abschnitt höchstens einmal und begrenzt auf den finalen Ereignisschaden; nicht eindeutig bestätigbare Anteile können verworfen werden. Eine beliebige direkte Gesundheitsänderung ohne Herkunft lässt sich nicht allgemein über Bukkit einem Angreifer beweisbar zuordnen.
- Auf Folia wird diese Paper-Implementierung deaktiviert. Eine regionsübergreifende Folia-Überarbeitung gehört nicht zu dieser Auslieferung.
