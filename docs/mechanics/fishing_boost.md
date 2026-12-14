# Fishing Boost (`fishing_boost`)

> Verkürzt beim Angeln die Wartezeit bis zum Anbiss, solange das Item im konfigurierten Slot ist.

| | |
|---|---|
| **Config-Key** | `Mechanics.fishing_boost` |
| **Gilt für** | Item |
| **Listener-Klasse** | `FishingBoostListener` |
| **Toggle/Sneak-Verhalten** | keines, passiv |

## Was macht sie?

Beim Auswerfen werden die minimale und maximale Wartezeit des Angelhakens mit `wait_time_multiplier` multipliziert. Lure und die übrige Vanilla-Berechnung bleiben erhalten, die Beute wird nicht verändert.

## Wann einsetzen?

- Glücksbringer für die Nebenhand
- Angel-Ausrüstung in bestimmten Welten (`worlds`)

## Konfiguration

| Key | Typ | Default | Bereich | Beschreibung |
|---|---|---|---|---|
| `slot` | Text | `offhand` | `mainhand`, `offhand`, `any`, `armor_head`, `armor_chest`, `armor_legs`, `armor_feet` | Slot, in dem das Item liegen muss |
| `wait_time_multiplier` | Zahl | `0.7` | 0.2–1.0 | Faktor auf die Wartezeit, kleiner = schnellerer Anbiss |
| `min_wait_ticks` | int | `20` | 1–600 | Darunter drückt die Mechanic die Wartezeit nicht |
| `worlds.allow` / `worlds.deny` | Liste | leer | | Gemeinsame Weltbedingungen |
| `requires` | Abschnitt | fehlt | | Gemeinsame Job-/Level-/Prestige-Voraussetzungen |
| `conditions.sets` | Liste | leer | | Gemeinsame [Setbedingungen](passive_effect.md#wiederverwendbare-setbedingungen) |

Werte außerhalb der Bereiche, unbekannte Slots und unbekannte Felder (auch `uses`) deaktivieren die Mechanic dieses Items mit einer Warnung (Item-ID, Pfad, Grund).

## Beispiel

```yaml
test_fishing_boost:
  itemname: "<aqua>Test Fishing Boost"
  material: PAPER
  Mechanics:
    fishing_boost:
      slot: offhand
      wait_time_multiplier: 0.5
```

## Für andere Plugins

`FishingBoostMechanic.multiplierFor(player)` liefert den wirksamen Faktor, `1.0` ohne Boost.

## Hinweise & Besonderheiten

- **Vanilla-Basis:** Die Mechanic setzt auf dem Vanilla-Angelsystem auf. Ein anderes System, das die Wartezeit selbst setzt, überschreibt sie gegebenenfalls.
- **Mehrere Quellen** stapeln nicht, der kleinste Multiplikator gewinnt.
- **Lure** zieht der Server erst nach dem Würfeln ab (5 Sekunden je Stufe) und wirkt deshalb zusammen mit dem Boost stärker: Mit Lure III und `0.5` bleiben rund `min_wait_ticks` übrig.
- Der Boost wird beim Auswerfen festgelegt. Ein Itemwechsel bei ausgeworfener Angel ändert nichts mehr.
- Creative und Spectator bekommen keinen Boost.
- **Citybuild:** Auf `citybuild`-Servern wirkt die Mechanic nur auf Plots, auf denen der Spieler Owner oder Trusted ist; `worlds.allow_everywhere: true` hebt das auf ([Plotzugriff](../plot_access.md)).
