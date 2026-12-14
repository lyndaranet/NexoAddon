# Piercing Strike (`piercing_strike`)

> Treffer ignorieren einen Teil der gegnerischen Rüstung und können mit einer Chance zu einem verstärkten Krit werden.

| | |
|---|---|
| **Config-Key** | `Mechanics.piercing_strike` |
| **Gilt für** | Item |
| **Listener-Klasse** | `PiercingStrikeListener` |
| **Toggle/Sneak-Verhalten** | keines, passiv |

## Was macht sie?

Bei einem Treffer wird zuerst berechnet, wie viel Schaden die Rüstung des Ziels (`armor` und `armor_toughness`, Vanilla-Formel) absorbiert. `armor_ignore_percent` davon kommt wieder dazu. Danach kann der Treffer mit `critical.chance` zu einem verstärkten Krit werden, der den bereits erhöhten Schaden mit `critical.multiplier` multipliziert. Der Zuschlag steckt im Schadens-Event des Treffers selbst, es gibt keinen zweiten Schadensaufruf.

## Wann einsetzen?

- Waffen gegen gepanzerte Ziele (Bosse, Rüstungsträger)
- Seltene Waffen mit spürbaren Krits

## Konfiguration

| Key | Typ | Default | Bereich | Beschreibung |
|---|---|---|---|---|
| `slot` | Text | `mainhand` | `mainhand`, `offhand`, `any`, `armor_head`, `armor_chest`, `armor_legs`, `armor_feet` | Slot, in dem das Item liegen muss |
| `armor_ignore_percent` | Zahl | `0` | 0–100 | Anteil des von der Rüstung absorbierten Schadens, der wieder aufgeschlagen wird |
| `max_bonus_damage` | Zahl | `10.0` | 0–1000 | Deckel für den Zusatzschaden aus der Rüstungsdurchdringung (ohne Krit) |
| `critical.chance` | Zahl | `0.0` | 0.0–1.0 | Chance auf den verstärkten Krit |
| `critical.multiplier` | Zahl | `1.5` | 1.0–3.0 | Faktor auf den Endschaden |
| `critical.max_bonus_damage` | Zahl | `12.0` | 0–1000 | Deckel für den Zusatzschaden aus dem Krit |
| `melee_only` | bool | `true` | | `false` lässt auch Projektiltreffer des Spielers zählen |
| `targets.pvp` | bool | `true` | | Spieler als Ziel |
| `targets.exclude_bosses` | bool | `false` | | Wither und Enderdrache ausnehmen |
| `targets.exclude_pets` | bool | `false` | | Gezähmte Tiere ausnehmen |
| `targets.allow` / `targets.deny` | Liste | leer | Entity-Typen | Zielliste, Syntax wie bei [LifeSteal](lifesteal.md) |
| `sound` | Text | aus | Sound-Name | Nur beim verstärkten Krit |
| `particle` / `particle_color` | Text | aus | Partikelname / `#RRGGBB` (nur `DUST`) | Nur beim verstärkten Krit |
| `cooldown_ticks` | int | `0` | ≥ 0 | Sperre je Angreifer und Ziel nach einem bestätigten Treffer |
| `worlds.allow` / `worlds.deny` | Liste | leer | | Gemeinsame Weltbedingungen |
| `requires` | Abschnitt | fehlt | | Gemeinsame Job-/Level-/Prestige-Voraussetzungen |
| `conditions.sets` | Liste | leer | | Gemeinsame [Setbedingungen](passive_effect.md#wiederverwendbare-setbedingungen) |

Werte außerhalb der Bereiche, unbekannte Slots und unbekannte Felder (auch `uses`) deaktivieren die Mechanic dieses Items mit einer Warnung (Item-ID, Pfad, Grund).

## Beispiel

```yaml
test_piercing_strike:
  itemname: "<gold>Test Piercing Strike"
  material: PAPER
  Mechanics:
    piercing_strike:
      slot: mainhand
      armor_ignore_percent: 30
      critical:
        chance: 0.15
        multiplier: 1.5
```

## Hinweise & Besonderheiten

- **Mehrere Quellen** addieren sich nicht. Je Treffer gewinnt die Quelle mit dem höchsten erwarteten Zuschlag (Rüstungszuschlag plus Krit-Chance × Krit-Zuschlag).
- **Deckel und Reduktionen:** Die Deckel gelten für den Schaden hinter der Rüstung. Resistenz und Schutz-Verzauberungen reduzieren den Zuschlag danach wie den übrigen Schaden.
- **Ziele ohne Rüstung** bekommen keinen Rüstungszuschlag, der Krit wirkt trotzdem.
- **Breach:** Die Rüstungsschwächung durch `breach` wird in der Berechnung nicht berücksichtigt.
- **Sweep-Treffer** zählen als Nahkampf, jedes getroffene Ziel würfelt für sich.
- **Projektile** (`melee_only: false`): Es zählt, was beim Einschlag im Slot liegt, nicht beim Abschuss.
- **Cooldown:** Während der Sperre wirkt auf dieses Ziel weder Durchdringung noch Krit.
- Folgeschaden anderer Mechanics und reflektierter Schaden lösen nichts aus. Creative und Spectator auch nicht.
- **Citybuild:** Auf `citybuild`-Servern wirkt die Mechanic nur auf Plots, auf denen der Spieler Owner oder Trusted ist; `worlds.allow_everywhere: true` hebt das auf ([Plotzugriff](../plot_access.md)).
