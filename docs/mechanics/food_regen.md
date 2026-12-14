# Food Regen (`food_regen`)

> Füllt in festen Intervallen Hunger auf, solange das Item im konfigurierten Slot getragen oder gehalten wird.

| | |
|---|---|
| **Config-Key** | `Mechanics.food_regen` |
| **Gilt für** | Item |
| **Listener-Klasse** | `FoodRegenListener` |
| **Toggle/Sneak-Verhalten** | keines, passiv |

## Was macht sie?

Ein gemeinsamer Task prüft einmal pro Sekunde alle Spieler. Liegt eine gültige Quelle im passenden Slot, zählt er die Zeit hoch und füllt nach `interval_ticks` um `amount` Hungerpunkte auf, optional zusammen mit Sättigung. Ab `until_food_level` passiert nichts mehr, damit Essen nicht vollständig ersetzt wird.

## Wann einsetzen?

- Amulette oder Rüstungsteile, die den Hunger bei langen Arbeiten ausgleichen
- Komfort-Ausrüstung für Bau- und Farmbereiche (`worlds`)

## Konfiguration

| Key | Typ | Default | Bereich | Beschreibung |
|---|---|---|---|---|
| `slot` | Text | `any` | `mainhand`, `offhand`, `any`, `armor_head`, `armor_chest`, `armor_legs`, `armor_feet` | Slot, in dem das Item liegen muss. `any` meint Haupt- **oder** Nebenhand, keine Rüstungsslots |
| `interval_ticks` | int | `100` | ≥ 20 | Ticks zwischen zwei Auffüllungen (20 Ticks = 1 Sekunde) |
| `amount` | int | `1` | 1–4 | Hungerpunkte je Auffüllung (2 Punkte = eine Keule) |
| `saturation` | Zahl | `0.0` | 0.0–2.0 | Sättigung, die je Auffüllung addiert wird, höchstens bis zum Food-Level |
| `until_food_level` | int | `18` | 1–20 | Ab diesem Food-Level wird nicht mehr aufgefüllt |
| `pause_in_combat_ticks` | int | `0` | ≥ 0 | Pause, solange in den letzten N Ticks Schaden genommen oder ausgeteilt wurde; `0` = aus |
| `worlds.allow` / `worlds.deny` | Liste | leer | | Gemeinsame Weltbedingungen |
| `requires` | Abschnitt | fehlt | | Gemeinsame Job-/Level-/Prestige-Voraussetzungen |
| `conditions.sets` | Liste | leer | | Gemeinsame [Setbedingungen](passive_effect.md#wiederverwendbare-setbedingungen) |

Werte außerhalb der Bereiche, unbekannte Slots und unbekannte Felder (auch `uses`) deaktivieren die Mechanic dieses Items mit einer Warnung (Item-ID, Pfad, Grund).

## Beispiel

```yaml
test_food_regen:
  itemname: "<gold>Test Food Regen"
  material: PAPER
  Components:
    equippable:
      slot: CHEST
  Mechanics:
    food_regen:
      slot: armor_chest
      interval_ticks: 100
      amount: 1
      until_food_level: 18
```

## Hinweise & Besonderheiten

- **Mehrere Quellen** addieren sich nicht. Es zählt die gültige Quelle mit dem höchsten `amount / interval_ticks`, mitsamt ihrem `until_food_level`, ihrer Sättigung und ihrer Kampfpause.
- **Genauigkeit:** Geprüft wird alle 20 Ticks. Intervalle, die kein Vielfaches von 20 sind, stimmen im Mittel; die erste Auffüllung kann bis zu eine Sekunde früher kommen.
- Während Kampfpause, ab `until_food_level`, im Creative/Spectator und im Tod bleibt der Zähler stehen. Wird keine gültige Quelle mehr getragen oder der Server verlassen, beginnt er bei null.
- Die Mechanic setzt `FoodLevelChangeEvent` selbst ab. Bricht ein anderes Plugin es ab, entfallen Hunger **und** Sättigung; ein geänderter Food-Level wird übernommen.
- Liegt der Food-Level knapp unter `until_food_level`, kann `amount` ihn darüber hinaus auffüllen (höchstens bis 20).
- **Kampfpause:** Verhungerungsschaden zählt nicht, Schaden durch Sturz, Feuer usw. schon.
- `requires.message` meldet sich bei fehlender Voraussetzung alle paar Sekunden erneut; hier besser weglassen.
- **Citybuild:** Auf `citybuild`-Servern wirkt die Mechanic nur auf Plots, auf denen der Spieler Owner oder Trusted ist; `worlds.allow_everywhere: true` hebt das auf ([Plotzugriff](../plot_access.md)).
