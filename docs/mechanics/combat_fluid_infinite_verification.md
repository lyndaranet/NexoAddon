# Prüfbericht: Bleeding, Double Strike, Lava Walk, Special Sponge, Infinite

Stand: 23.11.2026. Implementierung auf den vorhandenen Kampf-/Ausrüstungs-/Cooldown-/Schutzbausteinen. Bereits vorgefundene Arbeitskopie mit angefangenen Mechanics wurde vervollständigt und geprüft.

## Bestandsbewertung und Änderungen

- `TriggerEvents`, `CombatTargets`, `TargetEffectAccess`, `EquipmentBinding`, Slot-/Set-/Jobbedingungen und `PersistentCooldowns` waren vorhanden. `ConfirmedMeleeHits` teilt die vollständige Trefferbestätigung für die beiden neuen Kampfmechanics. Defensive Schadenslistener laufen weiterhin regulär.
- Die Blutungs-Auffrischung erneuerte im Entwurf auch das Schadensbudget. Jetzt verlängert sie ausschließlich die Laufzeit: ursprünglicher Takt, Restbudget und erster Verursacher bleiben bestehen. Native Paper-Prüfung deckte zusätzlich den notwendigen `withDirectEntity` beim MAGIC-DamageSource-Aufbau auf; dies ist behoben.
- Double Strike dedupliziert nach Fähigkeit, sperrt während ausstehendem Treffer und prüft ursprüngliche Ausrüstung, Welt, Ziel, Reichweite, Rechte und Frames erneut. Erfolgscooldown erst nach Gesundheitsverlust. Die Reaktionssperre greift zusätzlich in den alten OnHit-/EventTrigger-Pfaden, damit diese keine weiteren asynchronen Kampfketten starten.
- `temporary_blocks` besaß bereits persistente Original-/Erwartungsdaten, Positionssperren, ressourcensicheren Abbau und Recovery. Lava Walk verwendet genau diesen Dienst. Die gemeinsame Sperre wurde um native Zerstörung/Drops und Golem-/Wither-Konstruktion ergänzt. Schema und Journalformat alter Configs bleiben unverändert.
- Infinite-Eimer und der ältere kombinierte Flüssigkeitseimer waren vorhanden; sie stellen Flüssigkeit bereit. Special Sponge ergänzt einen eigenen begrenzten Aufsaugpfad. Nach dem abbrechbaren Aufsaug-Event werden Verbindung, Schutz und Quellbindung erneut geprüft; Event-Vetos sind auch Suchbarrieren. Kosten erfolgen am nativen Item erst nach der ersten tatsächlichen Entfernung.
- Milch war bereits als natives Consumable korrekt unterstützt. Ein zusätzlicher Inventar-Rückgabelistener wurde daher nicht eingebaut. Die fehlende TNT-Platzierung erweitert denselben begrenzten Verbrauchsabschluss. Die neue Chunk-PDC-Herkunft verhindert TNT-Rückgewinn auch nach Neustart. Sie wird nicht mehr in abbrechbaren Zünd-/Entfernungsereignissen voreilig gelöscht.

## Automatisierte Tests und Build

Vollständiger Offline-Maven-Build: `mvn -o -B clean verify`, einschließlich aller Tests und des minimierten/shaded Plugin-JARs. **BUILD SUCCESS: 1.036 Tests, keine Fehler, keine übersprungenen Tests.** Protokoll: `logs/combat-fluid-infinite-build.log`. Artefakt: `target/NexoAddon-1.17.0.jar`.

| Bereich | Geprüfte Fälle |
|---|---|
| Bleeding | Bestätigter/spät abgesagter Treffer, Chance, Takt/Dauer, Auffrischung ohne Budget-/Taktreset, mehrere Angreifer und Zuordnung, Budgetende, abgesagte Takte, Schutzwechsel, PvP/Pet/Bossfilter, doppelte Ausrüstung, Tod/Logout/Weltwechsel/Reload, Rekursion, Definitionskonflikte. |
| Double Strike | Verzögerung und Schadensbasis/-deckel, ausstehende Sperre und Deduplizierung, Quellverlust, Welt-/Reichweiten-/Zielverlust, Schutzwechsel, abgesagter Treffer ohne Cooldown, Frame-Wartefenster ohne Reset, Rekursion, Lebenszyklus und Configgrenzen. |
| Lava Walk / Temporary Blocks | Quell-/Oberflächenfilter, Radius/Blocklimit, Bewegungstakt, Slot/Welt, Schutzverweigerung, gemeinsame Positionssperre, Überlappung, Ablauf, persistente Recovery, fremde Änderungen, Drops, Kolben, Explosionen, Flüssigkeiten sowie bestehende Flächenabbau-/Telekinese-Sperren. |
| Special Sponge | Zusammenhängende Suche, Wand-/Schutzbarriere, Radius/Block-/Prüflimit, Quellen/Fließen, Wasserlogging, abgebrochenes Aufsaugen ohne Kosten, Nutzungen/Cooldown nur bei Erfolg, Doppelauslösung, Event-Injektionen, veränderte Schutz-/Slotzustände, konkurrierende Rechtsklick-Configs. |
| Infinite | Bestehende gesamte Infinite-Suite; native Konsum-/Restitem-Verträge, beide Hände, Abschluss nur bei akzeptierter TNT-Platzierung, exakter gebundener Verbrauch, Abbruch/fremdes Ersatzitem ohne Snapshot-Rückgabe, Herkunft/Abbau-/Drop-/Kolbensperre und Chunkkapazität. |
| Beispiele | Bleeding, Double Strike, Lava Walk, beide Schwämme sowie Milch/TNT im bestehenden Infinite-Loader. |

## Native Paper-Prüfungen

Isolierte lokale Server mit dem bereits vorhandenen akzeptierten EULA-Dokument, Java 25 und Paper 26.1.2 Builds **59** (Projekt-Abhängigkeit) und **74**. Kein Produktivserver verändert. Die Probes verwenden echte Bukkit/NMS-Objekte und die produktiven Listener/Planer/Schadensaufrufe; synthetische verbundene ServerPlayer ersetzen Clients. Schutzentscheidungen, Item-ID-Auflösung und Timerantrieb werden kontrolliert eingespeist. Beim Lava-Walk-Platzierungsadapter wird der echte Registry-/PDC-Weltvertrag geprüft; der vollständige Nexo-Platzierungsbootstrap ist dabei nicht aktiv.

Abschließende Ergebnisse nach echtem Neustart:

| Probe | Paper Build 59 | Paper Build 74 |
|---|---|---|
| Combat/Fluid | PASS, 39 Prüfpunkte | PASS, 39 Prüfpunkte |
| Infinite einschließlich Milch/TNT | PASS, 202 Prüfpunkte | PASS, 202 Prüfpunkte |

Protokolle: `logs/combat-fluid-paper59.log`, `logs/combat-fluid-paper74.log`, `logs/infinite-milk-tnt-paper59.log`, `logs/infinite-milk-tnt-paper74.log`. Die native Prüfung deckte auch Testaufbau-Randfälle auf: Zielrückstoß musste für den Rüstungstest fixiert werden; der Nachflusstest verwendet ein geschlossenes Becken mit eindeutigem Abflussweg. Die Probes wurden auf getrennten Ports gestartet und Ergebnisse erst nach erfolgreichem, frischem Abschluss übernommen.

`PaperInfiniteProbe` prüft unter anderem:

- Native Milchtrink-Abschlüsse in Haupt-/Nebenhand mit vollständigem Inventar, ursprünglichen Komponenten/PDC und ohne zusätzliche Eimer; spätes Cancel erhält Effekte und Exemplar; nativer Slotwechsel bricht Trinken ab und überschreibt keine neue Hand.
- Native TNT-Platzierung und spätes Cancel, Erhaltung des gebundenen Items, persistente Herkunft, nativen Survival-Abbauversuch und normale Feuerzeugzündung.
- Echte Explosion/Kettenzündung ohne TNT-Itemloot und spät abgebrochene Zündung mit erhaltener Herkunft.
- Tatsächlichen zweiten Serverstart mit gespeichertem markiertem TNT, zusätzlich zur bestehenden Raketen-/Eimer-/Wurf-/Food-Prüfung.

Die Guard-Events für Abbau, Kolben und native Blockzerstörung werden im Combat-/Fluid-Probe gezielt erzeugt. TNT-Abbau, Zündung, Explosion und Golem-Konstruktion werden dagegen über native Abläufe ausgelöst.

`PaperCombatFluidProbe` prüft unter anderem:

- Tatsächliche primäre Schadensbestätigung und späte Abbrüche; MAGIC-Takte mit Verursacher, Budget/Auffrischung über mehrere Angreifer und Abbruch nach Schutzwechsel.
- Echten verzögerten Spielerschaden mit erneut angewandter aktueller Rüstung; echte Paper-Ticks lassen Unverwundbarkeitsframes ablaufen. Die Mechanic setzt sie nicht zurück. Kein Lebensraub aus Folgeaktionen und keine neue Blutungs-/Doppelschlagplanung.
- Schutz-/Ausrüstungsverlust und abgesagten Zusatztreffer ohne Erfolgscooldown.
- Echte Lava-/Obsidian-Blockdaten, Originalwiederherstellung, überlappende Operationen und fremden Goldblockzustand ohne Überschreiben.
- Abbau-/Kolben-/native Zerstörungssperren sowie echte native Golem-Konstruktion aus temporärem Eisen: Spawn wird verhindert, temporärer Block bleibt erhalten.
- Wasserlogging an echten Treppen, abbrechbares `SpongeAbsorbEvent`, einmaligen nativen Nutzungsabzug, Flüssigkeits-Zielstrahl und natürliches Nachfließen.
- Gespeicherten Plattformblock samt Journal über einen tatsächlichen Serverneustart und anschließende Wiederherstellung des originalen Lavazustands.

Reproduzierbare Vorbereitung: [Prepare-PaperInfiniteProbe.ps1](../../scripts/Prepare-PaperInfiniteProbe.ps1), [Prepare-PaperCombatFluidProbe.ps1](../../scripts/Prepare-PaperCombatFluidProbe.ps1). Parameter sind Paper-JAR, vorhandene akzeptierte EULA-Datei, Maven-Pfad und ein frisches isoliertes Verzeichnis außerhalb von Pfaden mit `!`. Server mit `java -Xmx1G -jar paper.jar --nogui` starten. Jede Probe schreibt `PASS` oder `FAILED` und beendet den Server. Vor jedem Start alte `PASS`/`FAILED`-Dateien entfernen und den Prozess-Exitcode prüfen, damit ein fehlgeschlagener Start kein altes Ergebnis übernimmt. Mehrere Server nacheinander oder auf verschiedenen Ports starten (`Prepare-PaperCombatFluidProbe.ps1 -ServerPort <Port>`). Für die echte Persistenzprüfung denselben Server ein zweites Mal starten; die Sentinel-Datei aktiviert die Prüfung gespeicherter Daten.

## Verbleibende Serverintegration und Grenzen

- Vollständiger NexoAddon-/Nexo-/SQL- und Resourcepack-Bootstrap mit den Beispiel-Items, echten Nexo-IDs, JobSystem und den konkreten PlotSquared-/WorldGuard-/Rift-Konfigurationen. Die vorhandenen Schutzadapter haben separate Tests; native Probes injizieren deren Entscheidungen und ersetzen diese Live-Abnahme nicht.
- Zwei echte Clients: schnelle Klickfolgen, beide Hände, Inventar-/Slotwechsel, Disconnect/Reconnect, Tod und Reload während laufender Aktionen; dabei Client-Inventarvorhersage und Nexo-Lore prüfen.
- Mehrere gleichzeitige Lava-Walker über Chunk-/Schutzgrenzen, gezieltes natürliches Chunk-Unload/Reload, Serverneustart während aktiver Plattformen sowie Folia-Regionswechsel unter Last. Kein Produktionspfad lädt Chunks nach; native Neustart-Recovery ist geprüft, ein vollständiger Folia-Serverlauf ist offen.
- Kombination mit konkreten Drittanbieter-Mining-, Loot-, TNT-, PvP- und Inventarplugins sowie absichtlich feindlichen MONITOR-Handlern, die Sperren nachträglich aufheben. Direkte WorldEdit-/Plugin-Weltänderungen ohne Events oder extern gelöschte PDC sind keine zugesicherte Herkunfts-/Ressourcengrenze.
- Schadensdeckel begrenzen den an den regulären Schadensablauf übergebenen Betrag. Fremde Plugins können normale Events verstärken; eine solche Verstärkung kann einen einzelnen Deckel überschreiten. Das verbleibende Blutungsbudget wird um tatsächlichen Gesundheitsverlust reduziert.
- Block-Persistenz entspricht gespeicherten Chunks/PDC. Ein harter Absturz vor Chunk-Speicherung oder Datenträgerverlust ist kein garantierter Commit.


Schema und Beispiele: [Bleeding](bleeding.md), [Double Strike](double_strike.md), [Lava Walk](lava_walk.md), [Special Sponge](special_sponge.md), [Infinite Milch/TNT](infinite.md#milcheimer-und-tnt).
