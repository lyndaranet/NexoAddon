# Projectile Reflect – Prüfung vom 22.11.2026

## Build und automatisierte Tests

Erfolgreich mit Java 25.0.3 (Projekt-Release 21):

```powershell
& '<mvn.cmd>' -o -B '-Dmaven.compiler.fork=true' clean package
```

**841 Tests, 0 Fehlschläge, 0 Fehler, 0 übersprungen.** Darin enthalten sind 21 gezielte `ProjectileReflectTest`-Fälle, ein zusätzlicher Vergeltungs-Regressionsfall in `ReactiveEffectTest` und die bestehenden Ausrüstungs-, Ziel-, Schutz-, Cooldown- und Kampfmechaniktests.

Der separate javac-Prozess umgeht einen reproduzierten Absturz des lokalen In-Process-Compilers nach Teständerungen (`UnsharedNameTable`, `this.hashes == null`). Mit `maven.compiler.fork=true` wurde ein vollständiger Clean-Build einschließlich aller Tests erfolgreich ausgeführt. Das Probe-Vorbereitungsskript verwendet dieselbe Einstellung.

Abgedeckte Fälle:

- Fensterende exakt ausgeschlossen, letzte Millisekunde eingeschlossen; kein Fenster vor nativem Blocken; keine Verlängerung durch Dauerblocken.
- Frontposition und Anflugrichtung getrennt geprüft; Winkelgrenze inklusive, knapp außerhalb ausgeschlossen; ausfliegende, stehende und nicht endliche Geschwindigkeiten abgewiesen; Rückfluggeschwindigkeit begrenzt.
- Genau eine Reflexion pro Fenster/Projektil, keine Verdoppelung bei Mehrfachausrüstung, wiederholtem Kontakt oder synchronem Wiedereintritt während des Spawns.
- Normale und spektrale Pfeile; Tränke, Feuerbälle, Dreizacke und unbekannte Projektiltypen ausgeschlossen; unbekannte Herkunft, Custom-Markierungen und abgesagte Abschüsse verweigert.
- Original entfernt, Rückpfeil nicht aufhebbar; Eigenschaften, getrennte Herkunft und Reflektor als verantwortlicher Angreifer erhalten.
- Schutzverweigerung vor Parade und beim späteren Schaden; feste Flug-Zielpolitik auch nach Configwechsel, PvP-Freigabe und unverwundbare Ziele.
- Gemeinsame Slot-/Welt-/Setbedingungen; Quellenwechsel, Ablegen, Blockende einschließlich noch nicht aktualisiertem nativem Zustand, Tod und Reload schließen Fenster.
- Nutzungsabbuchung ausschließlich nach Erfolg und nur von der gebundenen Quelle; kein Cooldown bei fehlgeschlagenem Spawn, verweigertem Schutz oder zwischenzeitlichem Ablegen.
- Erfolgscooldown über Kopien, Reload und Quit erhalten; exakter Ablauf; Rückflugschutz bleibt über Reload aktiv, Flugzustände verfallen.
- Sekundäre Schadensmarkierung und ausdrücklicher Test, dass reflektierte Pfeile keine Vergeltung auslösen. Combo-/Ladungs-/Low-Health-/On-Damage-Listener verwenden denselben Filter; deren gesamte vorhandene Regressionstests laufen mit.
- Geliefertes Spiegelschild-YAML lädt mit 0,5 Sekunden Fenster, einer Reflexion und fünf Sekunden Cooldown.

Buildartefakt: `target/NexoAddon-1.17.0.jar`, SHA-256:

```text
4d55497e4d53a721960269709f69ffc6029ca70de0a777feb608301994034c43
```

Der JAR enthält die Reflexionsklassen und `examples/PROJECTILE_REFLECT_CONFIG_EXAMPLE.yml`. Lokales vollständiges Buildlog: `C:/temp/nexo-projectile-reflect-build-20261122.log`.

## Native Paper-Proben

`PaperProjectileReflectProbe` verwendet echte Craft-/NMS-Entitäten, einen Mob in einem aktiven Chunk und einen synthetisch verbundenen Spieler. Native Schildzustände vor/nach der Raise-Verzögerung, `preHitTargetOrDeflectSelf`, Schadensquelle, tatsächlicher Pfeil-Tick, Spektraleffekt und native `playerTouch`-Pickupversuche werden ausgeführt. Beobachter und Uhr werden manuell gesteuert; der Bogen-Abschuss wird als synthetisches Bukkit-Ereignis über die echte Handlerliste registriert. Die Schutzentscheidung ist injiziert. Nexo und Schutzplugins werden nicht gestartet.

| Paper | Ergebnis | SHA-256 Paper-JAR |
|---|---|---|
| 26.1.2-59, `b8b4a1c` | PASS 53 | `80b15bb8276ba62afa43cd74644158bdc83f1dc9698df6f902814aa957d7bf1b` |
| 26.1.2-74, `e4e17fc` | PASS 53 | `1d70b1dab9cf4a6de615209a536f3a45a2186240253c428213ce2188ab95e5f7` |

Die 53 nativen Prüfungen decken die serverseitige Blockverzögerung, Fenstergrenzen, Dauerblocken, Wiederhochnehmen im Cooldown, frontal/seitlich/ausfliegend, ausgeschlossene echte Projektiltypen, Custom-/unbekannte Herkunft, ursprünglichen Nulltreffer, genau einen Rückpfeil, umgekehrten tatsächlichen Flug, getrennte Schützen, native Schadenszuordnung, Schaden/Kritisch/Durchschuss/Feuer, moderne Punch-/Armbrustattribute, Spektraleffekt, spätere Schutzverweigerung vor Schaden/Effekten, Pickupverbot in Survival und Creative, Mehrfachausrüstung, Mehrfachkontakte, Reflexionsverbot des Rückpfeils sowie PDC-Cooldown und Zustandsbereinigung ab.

Lokale Ergebnisse jeweils in `PASS` und `probe-run.log`:

- `C:/temp/nexo-projectile-reflect-probe-build59-20261122-final/server/`
- `C:/temp/nexo-projectile-reflect-probe-build74-20261122/server/`

Reproduktion in einem frischen, isolierten Verzeichnis außerhalb eines Pfads mit `!`:

```powershell
./scripts/Prepare-PaperProjectileReflectProbe.ps1 `
  -PaperJar <Paper-JAR> `
  -AcceptedEulaFile <bereits-akzeptierte-eula.txt> `
  -Maven <mvn.cmd> `
  -RunDirectory C:/temp/nexo-projectile-reflect-neuer-lauf

Set-Location C:/temp/nexo-projectile-reflect-neuer-lauf/server
java '-Dterminal.jline=false' '-Dterminal.ansi=false' -Xmx1G -jar paper.jar --nogui
Get-Content PASS # bei Fehler: FAILED und probe-run.log
```

Die Probe bindet ausschließlich `127.0.0.1:29193` und beendet den isolierten Server automatisch. Zwei Proben mit diesem Port nacheinander starten.

## Verbleibende echte Client- und Zielservertests

1. **Blockbeginn:** Mit echtem Client Rechtsklick, native Schildverzögerung, hör-/sichtbaren Blockbeginn und Parade vergleichen. Haupt-/Nebenhand und Mechanik auf Rüstung prüfen. Blocken halten, lösen, sofort neu hochnehmen, Fenster-/Cooldownende treffen; Schildwechsel, Drop, Inventartransfer, Tod, Logout und Itemreload testen. Der Beobachter erkennt den nativen Übergang mit bis zu einem Tick Auflösung; es wurde kein Netzwerkpaket-Client in der Probe simuliert.
2. **Latenz/TPS:** Treffer knapp vor/an/nach der Fenstergrenze bei beispielsweise 0/100/250 ms RTT, Jitter und reduzierter TPS prüfen. Serverreihenfolge entscheidet; es gibt keine clientseitige Rückdatierung oder Lagkompensation. Die Laufzeiten verwenden absolute Millisekunden, die Zustandserkennung erfolgt je Servertick.
3. **Projektilflug:** Natürliche Bogen-/Armbrustschüsse von echten Spielern und Skeletten, bewegte Schützen, Höhenunterschiede, maximale Geschwindigkeit, Punch, Power, Flame, Multishot, Piercing und Spektralpfeile prüfen. Sichtbar darf nur ein zurückfliegender Pfeil entstehen; keine Zielsuchbewegung. Enge Räume, nahe Kollisionen, Blockkontakt und Chunkgrenzen testen. Native Kollision und ein Flugtick wurden automatisiert geprüft, keine vollständige Netzwerkdarstellung.
4. **PvP/Schutzstack:** `targets.pvp` aus/an, Welt-PvP, Teams/Friendly Fire, Creative/Spectator und tatsächliche PlotSquared-/WorldGuard-Regionsgrenzen sowie Rift-Autorisierung mit den installierten Plugins testen. Auch vor dem Rückeinschlag Rechte ändern oder das tatsächliche Ziel wechseln. Die bestehenden Adaptertests nutzen Vertragsdoubles; die native Probe injiziert ihre Schutzentscheidung. Sie ersetzt keine vollständige Integration mit laufenden Schutzplugins.
5. **Munition und Persistenz:** Inventar-/Bodenmengen bei Survival-/Creative-/Infinity-/Armbrustschüssen zählen; Original und Rückpfeil dürfen zusammen keine zusätzliche aufhebbare Munition liefern. Echte Reconnects und vollständige Neustarts mit gespeichertem Spieler-PDC sowie Chunk-Unloads/Pluginende testen. Die Probe prüft native Pickupversuche und PDC-Fristen im laufenden Server.
6. **Nexo-Ausrüstung:** Das tatsächliche Spiegelschild aus der Beispieldatei über Nexo laden/geben, reale Job-/Set-/Welt-/Nutzungsbedingungen und Kombinationen mit Combo-, Ladungs- und Vergeltungsitems prüfen. Vollständiger Nexo-Bootstrap und exakte Zielserver-Pluginreihenfolge sind nicht Teil der isolierten Probe. Folia ist für diese Mechanik deaktiviert.

Die Projektil- und Integrationsgrenzen stehen in der [Mechanic-Dokumentation](../mechanics/projectile_reflect.md). Insbesondere werden unmarkierte Custom-Projektile, die andere Plugins absichtlich als vollständigen Vanilla-Abschuss ausgeben, nicht durch eine nicht vorhandene Bukkit-Herkunftsgarantie erkennbar.
