# Random Place

> Bauwürfel: Rechtsklick setzt einen zufälligen Block aus einer Palette an der angrenzenden Position und bucht ihn aus dem Inventar ab.

| | |
|---|---|
| **Config-Key** | `Mechanics.random_place` |
| **Gilt für** | Item (Haupthand) |
| **Listener-Klasse** | `RandomPlaceListener` (Setzen und Abbuchen im [PlacementService](../placement_service.md)) |
| **Bedienung** | Rechtsklick auf eine Blockfläche |

## Was macht sie?

Der Würfel würfelt unter den Kandidaten der Palette einen Block und setzt ihn dort, wo normales Platzieren ihn hinsetzen würde (in ein ersetzbares Zielfeld wie Gras direkt, sonst an die angeklickte Seite). Schutz, Entities im Weg, Abbuchung und CoreProtect-Logging laufen ausschließlich im PlacementService; es gibt keine zweite Implementierung. Gesetzt wird mit Handanimation und Platziersound des Blocks, es gilt die normale Reichweite. Der Würfel selbst wird nie als Block gesetzt; Container und andere interaktive Blöcke öffnen sich wie bei einem normalen Block (außer beim Schleichen).

Palette-Quellen (`palette.source`, erweiterbar über `PaletteSource` + `PaletteSources.register`):

- **`hotbar`** (Default): alle platzierbaren Blöcke in den Hotbar-Slots 0–8 außer dem Würfel.
- **`row`**: eine Inventarzeile, `palette.row` 1–3 (Slots 9–17, 18–26, 27–35).
- **`fixed`**: Liste mit Gewichten. Auch hier wird aus dem Inventar abgebucht; fehlt ein Eintrag im Inventar, wird nur unter den vorhandenen gewürfelt.

Bei `hotbar` und `row` zählen gleiche Blöcke in mehreren Slots als ein Eintrag; `palette.weight` ist `equal` (jeder Eintrag 1) oder `amount` (Gewicht = Stackmenge).

## Wann einsetzen?

- Abwechslungsreiche Wege, Wände und Dächer (Moos, Risse, gemischte Steine)
- Dekorationsspieler: Hotbar vorbereiten, losbauen
- Feste Paletten für Themen (`fixed`) mit Nexo-Blöcken

## Konfiguration

| Key | Typ | Default | Beschreibung |
|---|---|---|---|
| `palette.source` | String | `hotbar` | `hotbar`, `row`, `fixed` |
| `palette.row` | int | `1` | nur `row`: 1–3 |
| `palette.weight` | String | `equal` | nur `hotbar`/`row`: `equal` oder `amount` |
| `palette.entries` | Liste | – | nur `fixed` **(Pflicht)**: `{ block: STONE_BRICKS, weight: 5 }`, `block` = Vanilla-Blockitem oder `nexo:<exakte id>`, `weight` 1–1000 |
| `orientation` | String | `player` | `player`: gerichtete Blöcke wie beim normalen Platzieren (Achse nach Fläche, Treppen/Halbblöcke nach Blickrichtung und Klickhöhe); `none` |
| `random_rotation` | bool | `false` | gerichtete Blöcke zufällig drehen, nur in gültige Zustände |
| `blocks.allow` / `blocks.deny` | Liste | leer / Default-Denylist | siehe [Builder Wand](builder_wand.md) |
| `allow_nexo_blocks` | bool | `true` | |
| `avoid_repeat` | bool | `false` | nicht zweimal hintereinander denselben Block (nur wenn die Palette mehr als einen Eintrag hat) |
| `cooldown` | Zeit | `0` | persistent im Spieler-PDC |
| `sound` | Sound | Platziersound des Blocks | optional eigener Sound (für Nexo-Blöcke gibt es ohne `sound` keinen) |
| `messages.<name>` | MiniMessage | Language-DB | `chosen` (`{0}` = Block), `empty_palette`, `cooldown`, `nothing_placed`, `empty`; leer = aus. Die Actionbar-Meldung `chosen` lässt sich so abschalten |
| `uses`, `worlds`, `requires`, `conditions.sets` | – | – | Gemeinsame [MechanicLimits](../_limits.md); eine Nutzung pro erfolgreich gesetztem Block |

## Beispiel

```yaml
bauwuerfel:
  material: HEART_OF_THE_SEA
  Mechanics:
    random_place:
      palette:
        source: hotbar
        weight: amount
      avoid_repeat: true
test_random_place_fixed:
  material: PRISMARINE_SHARD
  Mechanics:
    random_place:
      palette:
        source: fixed
        entries:
          - { block: STONE_BRICKS, weight: 5 }
          - { block: CRACKED_STONE_BRICKS, weight: 2 }
      random_rotation: true
```

Vollständig mit Testitems: [RANDOM_PLACE_CONFIG_EXAMPLE.yml](../../src/main/resources/examples/RANDOM_PLACE_CONFIG_EXAMPLE.yml).

## Hinweise & Besonderheiten

- **Kosten:** Nutzung und Cooldown erst nach erfolgreichem Setzen. Eine leere Palette, eine Ablehnung (Schutz, belegt) oder ein Abbruch durch das `AddonMultiPlaceEvent` kosten nichts.
- **Rechtsklick-Konflikte:** Nicht kombinierbar mit `builder_wand`, `area_plant` und den übrigen Rechtsklick-Mechanics (siehe Builder Wand); der Loader warnt und lädt `random_place` nicht.
- **Hotbar-Wechsel:** Die Palette wird bei jedem Klick neu gelesen; der Slot des Würfels selbst zählt nie.
- **Ersetzbare Ziele:** Gras, Schnee usw. werden wie beim normalen Platzieren ersetzt; Flüssigkeiten nie.
