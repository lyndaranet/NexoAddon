# Special Sponge

`Mechanics.special_sponge` saugt beim Rechtsklick auf eine anvisierte Flüssigkeit zusammenhängendes Wasser, Lava oder beides auf. Die vorhandenen Infinite-Eimer platzieren Flüssigkeit und bleiben ein eigenes System; ein begrenzter, geschützter Aufsaugpfad existierte dort nicht.

## Konfiguration

| Key | Standard | Bedeutung |
|---|---|---|
| `slot` | `mainhand` | Gemeinsame Slotprüfung; `offhand`/`any` (beide Hände) möglich. |
| `fluids` | `water` | `water`, `lava`, `both`/`all` oder Liste. |
| `radius` | `6` | Kugelradius 1–12 um den zuerst getroffenen Flüssigkeitsblock. |
| `max_blocks` | `256` | 1–1024 entfernte Zellen pro Aktivierung. |
| `sources` | `true` | Quellblöcke entfernen. |
| `flowing` | `true` | Fließende Flüssigkeit entfernen. |
| `drain_waterlogged` | `false` | Optional wassergefüllte Blöcke entwässern, eigentlichen Block erhalten. Benötigt Wasserfreigabe. |
| `mode` | `reusable` | Wiederverwendbar oder `limited`. |
| `cooldown` | `0` | Nur reusable: Sekunden/Zeitangabe, persistent pro Spieler/Nexo-ID. |
| `uses.max` | Pflicht bei limited | Gemeinsame MechanicLimits-Nutzungen, Stackmenge genau 1. |
| `uses.on_empty`, `uses.lore` | `destroy`, keine | Gemeinsames destroy/keep/consume-Verhalten und Nutzungs-Lore. |
| `particle`, `sound` | keine | Vorhandene Resolver; Partikel ohne zusätzliche Daten. |
| `particle_count` | `20` | Ganzzahl 1–200. |
| `worlds`, `requires`, `conditions.sets` | keine | Gemeinsame Welt-, Job-, Slot- und Setprüfung. |

## Suche, Schutz und Kosten

Breitensuche über die sechs direkten Nachbarn. Luft und feste Wände sind keine Verbindung. Zulässige, aber nicht zur Entfernung gewählte Quellen/Fließzellen dürfen als Flüssigkeitsverbindung dienen. Waterlogging ist nur mit ausdrücklicher Freigabe Teil der Suche und wird dann unabhängig von `sources` entwässert. Fremde temporäre Blöcke, Nexo-Blöcke, Addon-Blockdaten und verweigerte Positionen sind auch für die Suche gesperrt.

Jede Position wird einzeln über `BlockStateAccess` geprüft. Weder Zielstrahl noch Suche laden Chunks nach. Zusätzlich zum Radius und Ergebnislimit werden in jeder der höchstens zwei Suchphasen maximal `min(4096, max_blocks * 4)` Zellen geprüft. Vor Änderung läuft ein abbrechbares `SpongeAbsorbEvent` mit der geplanten Liste. Danach werden Verbindung, aktuelle Blockart, Schutz und Ausrüstungsbindung erneut geprüft. Vom Event entfernte Zellen werden ebenfalls Suchbarrieren; zusätzliche/injizierte Zellen werden verworfen. Haupt-/Nebenhandereignisse desselben Ticks und verschachtelte Aktivierungen werden dedupliziert.

Kosten entstehen erst beim ersten wirklich entwässerten Block: genau eine Nutzung oder ein Cooldown pro Vorgang. Ein Abbruch, eine leere/geschützte Fläche oder ein durch Callback ausgetauschtes Item kostet nichts. Kosten werden am gebundenen nativen Quellitem verrechnet; ein späterer Slotinhalt wird nie durch einen Inventarsnapshot überschrieben. Flüssigkeit wird nicht in Eimer/Items umgewandelt. Änderungen aktivieren normale Physik: Nachfließen bleibt möglich und wird nicht automatisch erneut entfernt.

Die Aktion ist synchron und hinterlässt keine Wiederherstellungsjournale. Logout/Reload hat daher keine ausstehenden Aufsaugungen. Nutzungen am Item und Cooldowns am Spieler bleiben persistent. Konkurrierende Infinite-, Block-, Flüssigkeits-, Verbrauchs- und Inventar-Rechtsklickpfade auf demselben Item werden vom Schwamm-Loader mit Warnung abgelehnt. Dafür einen eigenen Schwamm verwenden.

Lava- und Universalschwamm: [SPECIAL_SPONGE_CONFIG_EXAMPLE.yml](../../src/main/resources/examples/SPECIAL_SPONGE_CONFIG_EXAMPLE.yml). Prüfbericht: [combat_fluid_infinite_verification.md](combat_fluid_infinite_verification.md).

## Kein Platzieren als Block

Ein Schwamm-Item mit `special_sponge` ist ein Werkzeug und wird **nie** als Block gesetzt. Ein `BlockPlaceEvent` mit einem solchen Item wird auf niedrigster Priorität abgebrochen (`setBuild(false)`), auch bei Klick auf normalen Boden oder Wände. Damit gehen weder Itemmodell und Daten verloren, noch saugt ein versehentlich gesetzter Vanilla-Schwamm Wasser in der Nähe auf. Gilt für `SPONGE`, `WET_SPONGE` und jedes andere Trägermaterial, auch wenn es nicht platzierbar ist. Ein Klick, der nicht auf eine Flüssigkeit zielt, bleibt sonst normales Itemverhalten (z. B. Container öffnen). Dispenser setzen keine Schwämme, die Sperre betrifft nur Spielerplatzierung.
