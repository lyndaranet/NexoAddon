# Lava Walk

`Mechanics.lava_walk` verbindet Bewegung mit dem vorhandenen [temporary_blocks](temporary_blocks.md)-Dienst. Lavaquellen unter/unmittelbar vor einem gültig ausgerüsteten Spieler werden kurz zu einer Plattform. Keine Feuer- oder Lavaimmunität wird vergeben.

## Konfiguration

| Key | Standard | Bedeutung |
|---|---|---|
| `slot` | `armor_feet` | Gemeinsame Slotprüfung. |
| `material` | `OBSIDIAN` | Einfacher fester Vanilla-Baublock gemäß `PlacementSupport.simpleMaterial`; keine Container, Schwerkraft, TNT oder komplexen Blockzustände. |
| `radius` | `1` | 0–3; quadratische Plattform mit Seitenlänge `2 * radius + 1`, etwa 0,6 Blöcke vor der Bewegungsrichtung zentriert. |
| `block_limit` | Fläche | 1 bis `(2 * radius + 1)^2`, maximal 49. Nächste Positionen zuerst. |
| `duration` | `4` | 1–60 Sekunden tatsächliche Ablaufzeit, ganzzahlig. |
| `worlds`, `requires`, `conditions.sets` | keine | Bestehende Welt-, Job- und Setprüfungen. |

Nur Level-0-Lava mit Luft darüber wird ersetzt. Fließende/überdeckte Lava und feste Blöcke bleiben unberührt. Diese konservative Quellregel ist fest; es gibt keinen Modus zum Überschreiben fremder Blöcke. Pro Spieler höchstens eine Plattformprüfung alle vier Ticks, nur bei Positionsbewegung. Mehrfachausrüstung löst einmal aus. Es werden nur geladene, von der aktuellen Region besessene Positionen verwendet, jede mit der vorhandenen Platzierungs- und Schutzprüfung.

## Wiederherstellung und Ressourcensperre

Jede Position erhält das unveränderte persistente `temporary_blocks`-Journal vor dem Weltwrite. Gemeinsame Sperren koordinieren alle Spieler und andere temporäre Plattformen. Überlappungen werden übersprungen und nicht aufgefrischt: Erster Besitzer und ursprünglicher Ablauf bleiben maßgeblich. Stillstehen verlängert nichts. Wiederbetreten vor Ablauf überschreibt weder Journal noch Original; nach Wiederherstellung ist eine neue Platzierung möglich.

Die ursprünglichen vollständigen Blockdaten werden nach Ablauf wiederhergestellt. Zwischenzeitliche fremde Änderungen werden nicht überschrieben. Logout/Weltwechsel beendet die Bewegungsauslösung; vorhandene Blöcke laufen unabhängig weiter. Reload bewahrt Journale und Ablauf. Nach Neustart/Chunk-Unload erfolgt Wiederherstellung beim regulären Laden; es wird dafür kein Chunk nachgeladen. Wie beim vorhandenen Dienst gilt der persistierte Chunkzustand; keine Garantie für noch ungespeicherte Weltänderungen bei hartem Prozess-/Datenträgerverlust.

Temporäre Blöcke sind weder abbaubar noch verschiebbar. Drops/XP, Explosionen, Flüssigkeiten, Feuer, Bucket-/Dispenserzugriffe, Zustandsänderungen und native Zerstörung werden gesperrt. Konstruktion von Golems/Withern aus temporären Blöcken ist ebenfalls gesperrt, damit sich z. B. eine Eisenplattform nicht zu farmbaren Golems verarbeiten lässt. Addon-Flächenabbau/Telekinese verwenden dieselbe Sperre. Alle alten `temporary_blocks`-Configs und das Journalformat bleiben unverändert.

Beispiel: [LAVA_WALK_CONFIG_EXAMPLE.yml](../../src/main/resources/examples/LAVA_WALK_CONFIG_EXAMPLE.yml). Prüfbericht: [combat_fluid_infinite_verification.md](combat_fluid_infinite_verification.md).
