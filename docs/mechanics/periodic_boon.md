# Periodic Boon (`periodic_boon`)

> Gibt in festen Abständen zufällige positive Effekte aus einem Pool, solange die Bedingungen erfüllt sind.

| | |
|---|---|
| **Config-Key** | `Mechanics.periodic_boon` |
| **Gilt für** | Item |
| **Listener-Klasse** | `PeriodicBoonListener` |
| **Toggle/Sneak-Verhalten** | keines, passiv |

## Was macht sie?

Ein gemeinsamer Task prüft einmal pro Sekunde alle Spieler. Solange eine gültige Quelle im passenden Slot liegt, zählt er hoch und zieht nach `interval_seconds` `pick_count` Effekte gewichtet aus `effects`. Die Effekte sind nicht ambient, ohne Partikel und mit Icon.

## Wann einsetzen?

- Boni für komplette Rüstungssets
- Belohnungs-Items, die gelegentlich einen kurzen Effekt geben

## Konfiguration

| Key | Typ | Default | Bereich | Beschreibung |
|---|---|---|---|---|
| `slot` | Text | `any` | `mainhand`, `offhand`, `any`, `armor_head`, `armor_chest`, `armor_legs`, `armor_feet` | `any` meint Haupt- **oder** Nebenhand, keine Rüstungsslots |
| `interval_seconds` | int | `600` | ≥ 30 | Sekunden mit erfüllten Bedingungen zwischen zwei Gaben |
| `effects` | Liste | **(Pflicht)** | ≥ 1 Eintrag | Effekt-Pool |
| `effects[].effect` | Text | **(Pflicht)** | positive Effekte | Registry-Key oder Name |
| `effects[].amplifier` | int | `0` | 0–4 | `0` = Stufe I |
| `effects[].duration_seconds` | int | `60` | 1–300 | Laufzeit |
| `effects[].weight` | int | `1` | ≥ 1 | Gewicht bei der Ziehung |
| `pick_count` | int | `1` | 1–3 | Verschiedene Effekte je Gabe, höchstens so viele wie der Pool hat |
| `no_repeat` | bool | `true` | | Effekte der letzten Gabe erst wieder wählen, wenn sonst nicht genug übrig sind |
| `message` | Text | aus | MiniMessage | `{effect}` = Namen der gegebenen Effekte |
| `sound` | Text | aus | | Sound bei einer Gabe |
| `start_delay` | Text | `full_interval` | `full_interval`, `immediate` | Erste Gabe nach einem Intervall oder sofort |
| `worlds.allow` / `worlds.deny` | Liste | leer | | Gemeinsame Weltbedingungen |
| `requires` | Abschnitt | fehlt | | Gemeinsame Job-/Level-/Prestige-Voraussetzungen |
| `conditions.sets` | Liste | leer | | Gemeinsame [Setbedingungen](passive_effect.md#wiederverwendbare-setbedingungen) |

Werte außerhalb der Bereiche, unbekannte oder nicht positive Effekte (auch neutrale wie `glowing`), unbekannte Felder und `uses` deaktivieren die Mechanic dieses Items mit einer Warnung.

## Beispiel

```yaml
test_periodic_boon:
  itemname: "<gold>Test Periodic Boon"
  material: PAPER
  Components:
    equippable:
      slot: HEAD
  Mechanics:
    periodic_boon:
      slot: armor_head
      interval_seconds: 30
      effects:
        - { effect: haste, duration_seconds: 20 }
        - { effect: speed, duration_seconds: 20 }
        - { effect: luck, duration_seconds: 20 }
        - { effect: resistance, duration_seconds: 20 }
```

### Komplettes Rüstungsset

Jedes der vier Teile trägt `Mechanics.equipment_sets: [boon_armor]`, die Mechanic steht nur auf einem davon (hier dem Helm). `required_parts` erzwingt genau diese vier Items; ohne die Zeile zählen vier beliebige Mitglieder des Sets.

```yaml
periodic_boon:
  slot: armor_head
  effects:
    - { effect: haste }
  conditions:
    sets:
      - set: boon_armor
        min_parts: 4
        required_parts: [boon_helmet, boon_chestplate, boon_leggings, boon_boots]
```

## Hinweise & Besonderheiten

- **Pause:** Ohne gültige Quelle, im Creative/Spectator und im Tod bleibt der Zähler stehen.
- **Quit/Neustart:** Der Fortschritt wird verworfen. Ein Nexo-Reload behält ihn.
- **`immediate`:** Die sofortige Gabe kommt auch nach jedem Rejoin. Wer das nicht will, bleibt bei `full_interval`.
- **Mehrere Quellen** addieren sich nicht: Es zählt die gültige Quelle mit dem kürzesten Intervall, bei Gleichstand die erste in der Reihenfolge Haupthand, Nebenhand, Helm, Brust, Hose, Schuhe.
- **Laufende Effekte:** Ist derselbe Effekt stärker **oder** länger aktiv, bleibt er unverändert. Die Gabe entfällt dann für diesen Effekt, ohne Ersatzziehung; wurde nichts gegeben, gibt es weder Nachricht noch Sound.
- `requires.message` meldet sich bei fehlender Voraussetzung alle paar Sekunden erneut; hier besser weglassen. Auf Citybuild-Plots gilt die gemeinsame Zugriffsregel aus [`_limits.md`](../_limits.md).
