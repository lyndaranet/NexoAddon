# Area Mining

> Baut beim Abbau eines Blocks zusätzliche Blöcke in einer konfigurierten Form (Linie, Ader, Fläche) mit ab.

| | |
|---|---|
| **Config-Key** | `Mechanics.area_mining` |
| **Gilt für** | Item (Werkzeug) |
| **Listener-Klasse** | `AreaMiningMechanic.AreaMiningMechanicListener` |
| **Toggle/Sneak-Verhalten** | Kein Toggle – wirkt bei jedem passenden Blockabbau automatisch, optional gefiltert über `tool_types` |

## Was macht sie?

Bricht ein Spieler mit einem `area_mining`-Werkzeug einen Block, berechnet die Mechanic abhängig von `shape` zusätzliche Blöcke: **LINE** – `length` Blöcke entlang der Blickrichtung in den getroffenen Block hinein; **VEIN** – Breitensuche über direkt verbundene Blöcke desselben Materials, bis `max_blocks` erreicht ist; **CUBE** – eine Fläche senkrecht zur getroffenen Blockseite (`radius` bzw. `radius_width` × `radius_height`), `depth` Schichten tief. Luft, Blöcke mit negativer Härte, `denied_blocks` und (falls gesetzt) alle Materialien außerhalb der Allowlist `materials` werden übersprungen. Optional wird pro **tatsächlich abgebautem** Zusatzblock 1 Haltbarkeitspunkt verbraucht.

Ablauf pro Zusatzblock: Materialfilter → Schutz-Recht (`ProtectionLib`) → eigenes `BlockBreakEvent` (abgebrochen = übersprungen) → genau ein Abschluss (Telekinesis, sonst normale Drops inkl. Erfahrung, sonst drop-loser Abbau). Verschleiß und `max_extra_blocks` zählen nur, wenn der Block wirklich entfernt wurde.

**Start:** Die Flächenaktion läuft auf `MONITOR`, also erst wenn der Hauptabbau endgültig nicht abgebrochen ist. Wird er später (HIGH/HIGHEST) abgebrochen, baut die Mechanic nichts zusätzlich ab. Ein erfolgreicher Hauptabbau ohne Drops löst die Fläche weiterhin aus.

## Wann einsetzen?

- 3×3-Hammer für schnelleren Flächenabbau
- Vein-Miner-Axt, die zusammenhängende Baumstämme/Erzadern komplett mitnimmt
- Tunnel-Werkzeuge (Spitzhacke/Schaufel) mit fester Reichweite entlang der Blickrichtung

## Konfiguration

| Key | Typ | Default | Beschreibung |
|---|---|---|---|
| `Mechanics.area_mining.shape` | `String` (Enum) | `LINE` | Abbauform: `LINE`, `VEIN`, `CUBE`. Ein ungültiger Wert lässt die gesamte Mechanic nicht laden (Log-Warnung) |
| `Mechanics.area_mining.consume_durability` | `bool` | `false` | Ob pro zusätzlichem Block 1 Haltbarkeitspunkt verbraucht wird |
| `Mechanics.area_mining.length` | `int` | `1` | Nur `shape: LINE` – Anzahl Blöcke entlang der Blickrichtung |
| `Mechanics.area_mining.max_blocks` | `int` | `64` | Nur `shape: VEIN` – maximale Gesamtzahl verbundener Blöcke gleichen Typs (inkl. Ursprungsblock) |
| `Mechanics.area_mining.radius` | `int` | `1` | Nur `shape: CUBE` – Radius der Fläche senkrecht zur getroffenen Seite |
| `Mechanics.area_mining.depth` | `int` | `1` | Nur `shape: CUBE` – Tiefe in Blickrichtung |
| `Mechanics.area_mining.tool_types` | `List<String>` | nicht gesetzt (kein Filter) | Substring-Filter auf den (kleingeschriebenen) Materialnamen des Werkzeugs, z. B. `pickaxe`, `axe`, `shovel` |
| `Mechanics.area_mining.denied_blocks` | `List<Material>` | nicht gesetzt | Vanilla-Materialien, die nie zusätzlich mit abgebaut werden (z. B. Obsidian). Hat Vorrang vor `materials` |
| `Mechanics.area_mining.materials` | `List<Material>` | nicht gesetzt (alle) | **Allowlist** für Zusatzblöcke (der Hauptblock ist nicht betroffen). Unbekannter Eintrag oder leere Liste ⇒ Mechanic wird nicht geladen (Warnung) |
| `Mechanics.area_mining.radius_width` | `int` | `radius` | Nur `CUBE` – Radius der Breite (Fläche ist `2·r+1` breit) |
| `Mechanics.area_mining.radius_height` | `int` | `radius` | Nur `CUBE` – Radius der Höhe. Bei seitlichem Treffer Welt-Y, bei Treffer von oben/unten die Blickachse des Spielers |
| `Mechanics.area_mining.max_extra_blocks` | `int` | nicht gesetzt (unbegrenzt) | Höchstzahl **erfolgreich abgebauter** Zusatzblöcke je Abbau (alle Shapes). Muss `>= 1` sein, sonst wird die Mechanic nicht geladen. Fehlgeschlagene Blöcke (Schutz, abgebrochenes Event) zählen nicht. `CUBE` baut nächste Blöcke zuerst |

## Beispiel

```yaml
HAMMER:
  displayname: "<dark_gray>Hammer"
  Mechanics:
    area_mining:
      shape: cube
      radius: 1
      depth: 1
      consume_durability: true
      denied_blocks:
        - OBSIDIAN
        - CRYING_OBSIDIAN
        - BEDROCK

VEIN_AXE:
  displayname: "<gold>Vein Axt"
  Mechanics:
    area_mining:
      shape: vein
      max_blocks: 32
      consume_durability: true
      tool_types:
        - axe

STEIN_HAMMER:
  Mechanics:
    area_mining:
      shape: cube
      radius: 1
      max_extra_blocks: 8
      materials: [STONE, COBBLESTONE, DEEPSLATE]
```

## Hinweise & Besonderheiten

- Die Zusatzblöcke laufen über ein eigenes `BlockBreakEvent` und `ProtectionLib.canBreak` je Position. Schutz-Plugins greifen also pro Block.
- `tool_types` ist ein reiner Substring-Match auf den Materialnamen; `pickaxe` matcht z. B. automatisch `DIAMOND_PICKAXE` und `NETHERITE_PICKAXE`.
- Bei `shape: VEIN` zählt der Ursprungsblock zur `max_blocks`-Grenze mit dazu; `max_extra_blocks` zählt ihn nicht.
- Zerbricht das Werkzeug während der Fläche, werden keine weiteren Blöcke abgebaut.
- Telekinesis-Pfad: Vanilla-Erfahrung (z. B. Erze) wird dort nicht erzeugt, nur im Event gesetzte Erfahrung (`getExpToDrop()`); beim normalen Pfad kommt sie von `breakNaturally`.
- `materials` kennt nur Vanilla-Materialien; Nexo-Custom-Blöcke auf Note-/Chorus-Basis matchen über ihr Trägermaterial.
- Beispiele: `examples/mmo/area_mining_example.yml` (`STEIN_HAMMER`, `LAUB_SENSE`).
