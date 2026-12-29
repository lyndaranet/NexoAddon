# Mob Ward

> Schützt den Träger vor ausgewählten Mobarten, solange das Item im konfigurierten Slot liegt (z. B. Phantom-Talisman).

| | |
|---|---|
| **Config-Key** | `Mechanics.mob_ward` |
| **Gilt für** | Item |
| **Listener-Klasse** | `MobWardListener` |
| **Toggle/Sneak-Verhalten** | Immer aktiv, solange das Item im `slot` liegt |

## Was macht sie?

- **Phantome spawnen nicht** für den Träger (nur wenn `PHANTOM` in `mobs` steht). Andere Mobs spawnen nicht pro Spieler und
  erscheinen weiterhin.
- Die aufgeführten Mobs **visieren den Träger nicht an**.
- Ihr Nahkampf, ihre Geschosse und ihre Explosionen **schaden ihm nicht**. Ein vorher erfasstes Ziel wird beim ersten
  Treffer gelöscht.

## Konfiguration

| Key | Typ | Default | Beschreibung |
|---|---|---|---|
| `Mechanics.mob_ward.mobs` | `List<String>` | – (Pflicht) | Mobarten (Bukkit-`EntityType`, z. B. `PHANTOM`). Unbekannt oder kein Mob: Mechanic lädt nicht (Warnung) |
| `Mechanics.mob_ward.slot` | `String` | `offhand` | `mainhand`, `offhand`, `any` (beide Hände), `armor_head`, `armor_chest`, `armor_legs`, `armor_feet` |
| `Mechanics.mob_ward.worlds.*` | – | – | Weltbeschränkung, siehe [_limits.md](../_limits.md) |
| `Mechanics.mob_ward.requires.*` | – | – | Job-Voraussetzung, siehe [_limits.md](../_limits.md) |

Unbekannte Keys verhindern das Laden.

## Beispiel

```yaml
phantom_talisman:
  material: PAPER
  Mechanics:
    mob_ward:
      slot: offhand
      mobs: [PHANTOM]
      worlds:
        allow_everywhere: true
```

## Hinweise & Besonderheiten

- **Citybuild:** Auf `citybuild`-Servern wirkt die Mechanic nur auf Plots, auf denen der Spieler Owner oder Trusted ist;
  `worlds.allow_everywhere: true` hebt das auf ([Plotzugriff](../plot_access.md)).
- **Mitspieler:** Phantome, die für andere Spieler in der Nähe spawnen, bleiben sichtbar, greifen den Träger aber nicht an.
- **Schlaflosigkeit:** Der Zähler wird nicht zurückgesetzt. Wer das Item nach mehreren Nächten ohne Schlaf ablegt,
  bekommt wieder ganz normal Phantome.
- **Nur Schutz, kein Verbot:** Der Träger kann geschützte Mobs weiterhin angreifen, ohne dass sie ihn treffen. Bei
  Bossen oder starken Mobs in `mobs` entsprechend vorsichtig sein.
- **Nicht abgedeckt:** Flächenwolken (z. B. Drachenatem) und Statuseffekte ohne direkten Treffer (Warden-Dunkelheit,
  Elder Guardian).
