# Durability Regen

> Repariert passiv in festen Abständen Haltbarkeit an den Werkzeugen in Haupt- und/oder Nebenhand, solange das Item im konfigurierten Slot liegt (Talisman der Erneuerung).

| | |
|---|---|
| **Config-Key** | `Mechanics.durability_regen` |
| **Gilt für** | Item |
| **Listener-Klasse** | `DurabilityRegenMechanic.DurabilityRegenMechanicListener` |
| **Toggle/Sneak-Verhalten** | Immer aktiv, solange das Item im `slot` liegt |

## Was macht sie?

Liegt das Item im konfigurierten `slot`, läuft pro Spieler ein wiederkehrender Task. Alle `interval_seconds` Sekunden wird die Haltbarkeit der Items in der `target`-Hand um `amount` verringert (also repariert). Der Task startet beim Join, beim Slotwechsel (Hotbar, Hand-Tausch, Inventarklick/-drag) und stoppt beim Logout oder sobald das Item den Slot verlässt. Die Slot-Erkennung entspricht [Passive Effect](passive_effect.md). Mehrere Talismane stapeln sich nicht: pro Spieler zählt nur der erste passende (Reihenfolge: Haupthand, Nebenhand, Helm, Brustpanzer, Hose, Schuhe).

## Wann einsetzen?

- Talisman der Erneuerung in der Nebenhand, der das Werkzeug in der Haupthand langsam repariert
- Rüstungs- oder Accessoire-Slot-Items, die die Haltbarkeit von Waffen und Werkzeugen erhalten
- Mit `blacklist` Items wie Elytra oder bestimmte Premium-Items ausnehmen

## Konfiguration

| Key | Typ | Default | Beschreibung |
|---|---|---|---|
| `Mechanics.durability_regen.slot` | `String` | `offhand` | Slot, in dem das Item liegen muss: `mainhand`, `offhand`, `armor_head`, `armor_chest`, `armor_legs`, `armor_feet`. Ungültig: Mechanic lädt nicht (Warnung) |
| `Mechanics.durability_regen.target` | `String` | `mainhand` | Welche Hand repariert wird: `mainhand`, `offhand`, `both`. Ungültig: Mechanic lädt nicht (Warnung) |
| `Mechanics.durability_regen.interval_seconds` | `int` | `10` | Sekunden zwischen zwei Reparaturen (mindestens `1`) |
| `Mechanics.durability_regen.amount` | `int` | `1` | Haltbarkeit pro Intervall (mindestens `1`) |
| `Mechanics.durability_regen.exclude_self` | `bool` | `true` | Das Talisman-Item selbst wird nie repariert (weder Slot des Talismans noch Items mit gleicher Nexo-ID) |
| `Mechanics.durability_regen.whitelist` | `List<String>` | leer | Nur diese Items werden repariert; Vanilla-Material oder Nexo-ID. Leer = alle |
| `Mechanics.durability_regen.blacklist` | `List<String>` | leer | Diese Items werden nie repariert; Vanilla-Material oder Nexo-ID. Vorrang vor `whitelist` |
| `Mechanics.durability_regen.worlds.*` | – | – | Weltbeschränkung, siehe [_limits.md](../_limits.md) |

> Nur die Keys, die der Loader tatsächlich liest (`ItemConfigUtil.java`, `loadDurabilityRegenMechanic`). `uses` wird von dieser Mechanic nicht ausgewertet.

`xp_cost` und `cooldown_seconds` werden hier ebenfalls nicht gelesen. Optionale XP-Kosten gibt es bei der aktiven Inventar-Reparatur unter [`Mechanics.repair`](repair.md). Die passive Regeneration behält ihre bisherigen kostenlosen Intervalle; ihr Takt ist kein erfolgsabhängiger Cooldown. `worlds` und `requires` werden über MechanicLimits geprüft, ohne Nutzungen abzuziehen.

## Beispiel

```yaml
talisman_der_erneuerung:
  material: PAPER
  Mechanics:
    durability_regen:
      slot: offhand
      target: mainhand
      interval_seconds: 10
      amount: 1
      exclude_self: true
      blacklist: [ELYTRA]
      worlds:
        deny: []
```

Nur bestimmte Nexo-Werkzeuge, beide Hände:

```yaml
werkstatt_amulett:
  material: PAPER
  Mechanics:
    durability_regen:
      slot: armor_head
      target: both
      interval_seconds: 5
      amount: 2
      whitelist: [DIAMOND_PICKAXE, nexo:bedrock_bohrer]
```

## Hinweise & Besonderheiten

- **Haltbarkeit der Nexo-Werkzeuge:** Nexo-Items führen ihre Haltbarkeit nicht in einem eigenen Zähler, sondern wie Vanilla-Items im `Damageable`-Schaden des ItemMeta (`getDamage`/`setDamage`). Das Maximum kommt aus Nexos `max_damage`-Komponente, sonst aus dem Vanilla-Material. `BedrockBreak` (`BlockHardnessHandler`) und `SpawnerBreak` erhöhen genau diesen Schaden; `Repair` senkt ihn. Diese Mechanic nutzt denselben Weg wie `Repair` (`setDamage(max(0, schaden - amount))`), daher funktionieren Vanilla- und Nexo-Werkzeuge identisch. Das Maximum wird zum Reparieren nicht gebraucht, die Haltbarkeit kann also nie über das Maximum steigen.
- **Nur beschädigte Items:** Items ohne Schaden oder ohne `Damageable`-Meta (z. B. Papier, Blöcke) werden übersprungen.
- **Keine Stapelung:** Mehrere Talismane (auch mit unterschiedlichen Werten) wirken nicht doppelt, es zählt nur der erste passende in der Slot-Reihenfolge.
- **Filter:** Bei `whitelist`/`blacklist` hat ein Vanilla-Material Vorrang vor einer gleichnamigen Nexo-ID; mit Präfix `nexo:` wird die Nexo-ID erzwungen. Unbekannte Einträge werden mit Warnung ignoriert.
- **Timer:** Das erste Intervall beginnt beim Anlegen des Talismans; ein Wechsel auf einen anderen Slot startet den Timer neu. Liegt das Item in einer per `worlds` gesperrten Welt, läuft der Task weiter, repariert aber nichts.
- **Hotbar-Wechsel:** Mit `slot: mainhand` und `target: both` gilt die Haupthand wegen `exclude_self` als Talisman-Slot und wird nicht repariert.
- **`prevent_breaking`:** Die Mechanic verändert nur den Schaden nach unten und greift nicht in Nexos `prevent_breaking` ein.
