# Builder Wand

> Baumeisterstab: Rechtsklick auf eine Blockfläche setzt mehrere Blöcke des angeklickten Typs aus dem Inventar (Fläche, Linie oder Reihe).

| | |
|---|---|
| **Config-Key** | `Mechanics.builder_wand` |
| **Gilt für** | Item (Haupthand) |
| **Listener-Klasse** | `BuilderWandListener` (Planung in `WandModes`, Setzen im [PlacementService](../placement_service.md)) |
| **Bedienung** | Rechtsklick auf Block = bauen, `switch_trigger` (Default Shift + Linksklick) = Modus wechseln, Shift + Rechtsklick in die Luft = rückgängig |

## Was macht sie?

Der Stab liest den angeklickten Block (Material oder Nexo-Block, optional mit BlockData) und plant je nach Modus Zielpositionen, nächste zuerst. Der [PlacementService](../placement_service.md) prüft jede Position einzeln (Welthöhe, geladener Chunk, frei/ersetzbar, Entities, Schutz/Baurecht), feuert das abbrechbare `AddonMultiPlaceEvent`, prüft erneut und setzt dann Block für Block: setzen, verifizieren, erst danach ein Item aus dem Inventar abbuchen. Fehlt Material, werden so viele Blöcke gesetzt wie vorhanden (nächste zuerst). Creative zahlt nichts. Der Stab wird nie als Block platziert.

Modi (`modes`, erster = Start; der aktuelle Modus steht im Item-PDC, Umschalten zeigt eine Actionbar-Meldung, optional Lore-Zeile `mode_lore` mit `{mode}`):

- **`surface`**: Erweitert die zusammenhängende Fläche gleichartiger Blöcke an der angeklickten Seite um eine Lage nach außen (Breitensuche über die 4 Kanten der Fläche, nächste zuerst, bis `max_blocks`). `surface_match`: `block` (gleiches Material/Nexo-Block) oder `state` (gleicher BlockState).
- **`line`**: setzt bis zu `length` Blöcke in Richtung der angeklickten Seite fort und endet am ersten Hindernis.
- **`row`**: setzt eine horizontale Reihe quer zur Blickrichtung in der Lage vor der angeklickten Fläche; belegte Felder werden übersprungen. `row_anchor`: `center`, `right`, `left`.

Eigene Modi: Interface `WandMode` implementieren und mit `WandModes.register` eintragen.

## Wann einsetzen?

- Bauwerkzeug für Spieler: Wände verlängern, Böden und Wege legen, Brücken bauen
- Kostenpflichtiges Item mit begrenzten Ladungen (`uses_per: block`)
- Unbegrenzter Stab für Baumeister-Ränge

## Konfiguration

| Key | Typ | Default | Beschreibung |
|---|---|---|---|
| `modes` | Liste | `[surface]` | `surface`, `line`, `row`; erster = Startmodus |
| `switch_trigger` | String | `shift_left_click` | `none`, `left_click`, `shift_left_click` |
| `surface_match` | String | `block` | `block` oder `state` |
| `max_blocks` | int | `16` | 1–256 (Surface) |
| `length` | int | `8` | 1–64 (Line/Row) |
| `row_anchor` | String | `center` | `center`, `right`, `left` |
| `copy_state` | bool | `true` | BlockData des angeklickten Blocks übernehmen (Ausrichtung, Treppen, Halbstufen) |
| `blocks.allow` / `blocks.deny` | Liste | leer / Default-Denylist | Erlaubte Quellblöcke. Ein vorhandenes `deny` (auch leer) ersetzt die Default-Denylist: Container/Tile-State, Betten, Türen, hohe Pflanzen, Spawner, Kommandoblöcke, Bedrock, Barrieren |
| `allow_nexo_blocks` | bool | `false` | Nexo-Blöcke (`nexo:<id>`) als Quelle zulassen |
| `replace` | String | `air` | `air` oder `replaceable` (Gras, Schneelagen) |
| `fluids` | bool | `false` | in Wasser/Lava setzen |
| `preview` | bool | `true` | Partikelvorschau der geplanten Positionen, nur für den haltenden Spieler; ein gemeinsamer Task alle 4 Ticks, höchstens 96 Punkte pro Update |
| `preview_particle` (+ `_color`) | Partikel | `END_ROD` | Partikel ohne Zusatzdaten oder `DUST` mit `preview_particle_color: "#RRGGBB"` |
| `undo_seconds` | Zeit | `0` | > 0: Shift + Rechtsklick in die Luft macht die letzte Aktivierung innerhalb dieser Zeit rückgängig (nur unveränderte Blöcke, Material zurück ins Inventar, Nutzungen nicht erstattet) |
| `uses_per` | String | `activation` | `activation` oder `block` (verlangt `uses`) |
| `cooldown` | Zeit | `0` | persistent im Spieler-PDC |
| `sound`, `particle` (+ `_color`) | – | keine | bei Erfolg |
| `mode_lore` | MiniMessage | keine | Lore-Zeile mit `{mode}` (im Moment des Umschaltens in der Sprache des Spielers geschrieben) |
| `messages.<name>` | MiniMessage | Language-DB | `mode_changed`, `cooldown`, `block_not_allowed`, `nothing_placed`, `no_material`, `placed`, `partial`, `undone`, `undo_nothing`, `empty`; leer = aus |
| `uses`, `worlds`, `requires`, `conditions.sets` | – | – | Gemeinsame [MechanicLimits](../_limits.md) und Slotprüfung (immer Haupthand) |

## Beispiel

```yaml
baumeisterstab:
  material: BLAZE_ROD
  Mechanics:
    builder_wand:
      modes: [surface, line, row]
      max_blocks: 32
      length: 8
      undo_seconds: 10
      uses_per: block
      uses:
        max: 500
```

Vollständig mit Testitems: [BUILDER_WAND_CONFIG_EXAMPLE.yml](../../src/main/resources/examples/BUILDER_WAND_CONFIG_EXAMPLE.yml).

## Hinweise & Besonderheiten

- **Kosten:** Nutzungen und Cooldown werden nur nach erfolgreichem Setzen abgebucht. Ist nichts setzbar, gibt es eine Meldung und keine Kosten. Bei `uses_per: block` wird die Zahl der Plätze auf die verbleibenden Nutzungen begrenzt.
- **Interaktive Blöcke:** Truhen, Türen usw. öffnen sich nicht, wenn der Stab etwas setzt. Wird nichts gesetzt, gilt das normale Verhalten. Quellblöcke aus der Denylist (z. B. eine Truhe) lösen nichts aus.
- **Rechtsklick-Konflikte:** `builder_wand` kann nicht mit `random_place`, `area_plant`, `special_sponge`, `area_harvest`, `growth`, `block_transform`, `block_state`, `temporary_blocks`, `infinite*`, `consumable`, `inventory_transform`, `container_sort` oder `mob_capture` am selben Item stehen. Der Loader warnt und lädt `builder_wand` nicht.
- **Undo prüft den BlockState:** Ein veränderter Block (z. B. zur Doppelstufe ergänzt) bleibt stehen. Bei Blöcken, deren Zustand sich von selbst ändert (Zäune, Mauern, Scheiben, Treppenform, Laub), zählt nur der Typ.
- **Undo:** Der letzte Vorgang pro Spieler liegt nur im Arbeitsspeicher und verfällt bei Logout, Reload und Neustart.
- **Preview:** Zeigt geplante Positionen ohne Schutz- oder Materialprüfung; gesetzt wird nur, was der PlacementService freigibt.
- **Nexo-Blöcke:** Mit `allow_nexo_blocks: true` kann auch `nexo:<id>` als angeklickter Block dienen; abgebucht wird exakt das Nexo-Item mit dieser ID.
