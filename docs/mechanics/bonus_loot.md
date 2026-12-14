# Bonus Loot (`bonus_loot`)

> Gibt beim Abbau bestimmter Blöcke mit einer Chance Zusatz-Items aus einem gewichteten Pool.

| | |
|---|---|
| **Config-Key** | `Mechanics.bonus_loot` |
| **Gilt für** | Item |
| **Listener-Klasse** | `BonusLootListener` (platzierte Blöcke: `PlacedBlockTracker`) |
| **Toggle/Sneak-Verhalten** | keines, passiv |

## Was macht sie?

Baut ein Spieler einen gelisteten Block ab, während eine passende Quelle im konfigurierten Slot liegt, wird einmal gegen `chance` gewürfelt. Bei Erfolg werden `rolls` Einträge aus dem `pool` gezogen und zusätzlich zu den normalen Drops ausgegeben. Die normalen Drops bleiben unverändert.

## Wann einsetzen?

- Helme oder Amulette, die beim Minen gelegentlich Fundstücke geben
- Werkzeuge mit eigener Beute auf bestimmten Blöcken

## Konfiguration

| Key | Typ | Default | Bereich | Beschreibung |
|---|---|---|---|---|
| `slot` | Text | `mainhand` | `mainhand`, `offhand`, `any`, `armor_head`, `armor_chest`, `armor_legs`, `armor_feet` | Slot, in dem das Item liegen muss. `any` meint Haupt- oder Nebenhand |
| `chance` | Zahl | `0.05` | 0.0–1.0 | Wahrscheinlichkeit je Abbau (`0.05` = 5 %; anders als bei `better_mine`, das Prozent nutzt) |
| `blocks` | Liste | **Pflicht** | Materialien und Block-Tags | Tags als `"#minecraft:logs"` oder `"#logs"`, in Anführungszeichen |
| `rolls` | int | `1` | 1–3 | Ziehungen aus dem Pool je Bonus |
| `pool` | Liste | **Pflicht** | mindestens 1 Eintrag | Loot-Einträge |
| `pool[].item` | Text | **Pflicht** | | Vanilla-Material oder Nexo-ID (`nexo:<id>` erzwingt Nexo) |
| `pool[].amount` | Zahl oder `min-max` | `1` | 1–64 | Menge je Ziehung |
| `pool[].weight` | int | `1` | ≥ 1 | Gewicht gegenüber den anderen Einträgen |
| `ignore_placed_blocks` | bool | `true` | | Von Spielern platzierte Blöcke geben keinen Bonus |
| `max_per_minute` | int | `6` | ≥ 1 | Höchstzahl an Boni je Spieler in 60 Sekunden |
| `drop_mode` | Text | `drop` | `drop`, `inventory` | Am Block fallen lassen oder ins Inventar legen (Rest fällt) |
| `tool_types` | Liste | leer | | Teile des Materialnamens, z. B. `pickaxe`; leer = jedes Werkzeug |
| `worlds.allow` / `worlds.deny` | Liste | leer | | Gemeinsame Weltbedingungen |
| `requires` | Abschnitt | fehlt | | Gemeinsame Job-/Level-/Prestige-Voraussetzungen |
| `conditions.sets` | Liste | leer | | Gemeinsame [Setbedingungen](passive_effect.md#wiederverwendbare-setbedingungen) |

Unbekannte Blöcke, Tags, Items oder Felder (auch `uses`) und Werte außerhalb der Bereiche deaktivieren die Mechanic dieses Items mit einer Warnung (Item-ID, Pfad, Grund).

## Beispiel

```yaml
test_bonus_loot:
  material: PAPER
  Components:
    max_stack_size: 1
    equippable:
      slot: HEAD
  Mechanics:
    bonus_loot:
      slot: armor_head
      chance: 0.05
      blocks: [STONE, DEEPSLATE]
      pool:
        - item: COAL
          amount: 1-3
          weight: 6
        - item: IRON_NUGGET
          amount: 2
          weight: 3
        - item: nexo:hotdog
          weight: 1
```

## Hinweise & Besonderheiten

- **Nur der Hauptblock:** Zusatzblöcke von BigMining, VeinMiner, Timber und AreaMining geben keinen Bonus, wie bei `better_mine`.
- **Kein Bonus** im Creative, bei abgebrochenem Abbau (Schutz-Plugins), bei Nexo-Custom-Blöcken und temporären Blöcken. Silk Touch wird nicht gesondert behandelt.
- **Mehrere Quellen** addieren sich nicht: Unter den Quellen, die zu Slot, Block, Werkzeug und Bedingungen passen, gewinnt die höchste `chance` mitsamt ihrer gesamten Config.
- **Telekinesis** auf dem Werkzeug: Der Bonus geht wie die übrigen Drops ins Inventar; deren Blockliste und `drop_filter` gelten auch für ihn.
- **Limit:** Gezählt werden vergebene Boni. Ein Relog setzt es nicht zurück, ein Serverneustart schon.
- **`tool_types`** prüft Namensteile: `axe` trifft auch `..._PICKAXE`.
- **Citybuild:** Auf `citybuild`-Servern gibt es den Bonus nur auf Plots, auf denen der Spieler Owner oder Trusted ist; `worlds.allow_everywhere: true` hebt das auf ([Plotzugriff](../plot_access.md)).
- `requires.message` erscheint bei fehlender Voraussetzung beim Abbau eines gelisteten Blocks, höchstens alle 3 Sekunden.

### Platzierte Blöcke

Gemerkt werden nur platzierte Blöcke, deren Typ in `blocks` eines Items mit `ignore_placed_blocks: true` steht (PersistentDataContainer des Chunks, höchstens 512 Byte je Chunk-Sektion). Der Abbau räumt die Markierung auf.

- Kolben und fallende Blöcke nehmen die Markierung mit.
- Eine selbst gesäte Pflanze zählt ausgewachsen wieder als natürlich.
- Nicht erfasst werden Blöcke, die **vor** dem Eintragen ihres Typs in `blocks` oder per WorldEdit gesetzt wurden.
- Nicht erfasst werden auch Blöcke, die erst nach dem Platzieren zu einem gelisteten Typ werden (entrindeter Stamm, erhärtetes Betonpulver), solange der ursprüngliche Typ nicht gelistet ist.
- Nach Explosionen oder ähnlichem kann eine alte Markierung stehen bleiben; dort gibt es dann keinen Bonus.
- Cobblestone- und Stein-Generatoren erzeugen natürliche Blöcke. Gegen Farmen hilft dort nur `max_per_minute`.
