# Mode Switch

> Schaltet ein Item per Klick zwischen Modi um, wobei jeder Modus feste Verzauberungen setzt. Damit entsteht z. B. eine Hacke, die zwischen Behutsamkeit und Glück wechselt.

| | |
|---|---|
| **Config-Key** | `Mechanics.mode_switch` |
| **Gilt für** | Item |
| **Listener-Klasse** | `ModeSwitchMechanic.ModeSwitchMechanicListener` |
| **Toggle/Sneak-Verhalten** | Standard: Shift + Rechtsklick (Luft oder Block) mit dem Item in der Haupthand. Per `trigger` auf normalen Rechtsklick änderbar |

## Was macht sie?

Bei jedem Klick geht das Item zum nächsten Modus der Liste `modes` weiter (nach dem letzten wieder zum ersten). Dabei werden **nur Verzauberungen angefasst, die in irgendeinem Modus definiert sind**: Die der anderen Modi werden entfernt, die des neuen Modus mit genau dem konfigurierten Level gesetzt. Alle anderen Verzauberungen am Item bleiben unverändert.

Der aktive Modus liegt als Name im PDC des Items und übersteht damit Abbau, Handel, Drop und Relog. Die `lore`-Zeile des Modus ersetzt beim Wechsel die Zeile des vorherigen Modus. Pro Wechsel erscheint eine ActionBar-Meldung `Modus: <name>` und optional der Sound des neuen Modus.

Ein frisches Item hat noch keinen gespeicherten Modus: Der erste Klick aktiviert den ersten Modus der Liste, der zweite den nächsten.

## Wann einsetzen?

- Multitool-Hacke: Behutsamkeit ↔ Glück IV
- Spitzhacke: Effizienz-Modus ↔ Glück-Modus
- Schwert: Plünderung ↔ Feueraspekt
- Rüstung oder Werkzeug mit „Normal"-Modus ohne Verzauberungen (leere `enchantments`)

## Konfiguration

| Key | Typ | Default | Beschreibung |
|---|---|---|---|
| `Mechanics.mode_switch.modes` | `List<Mode>` | – | **(Pflicht)** Mindestens 2 gültige Modi, sonst lädt die Mechanic nicht. Einträge ohne eindeutigen `name` werden mit Warnung übersprungen |
| `Mechanics.mode_switch.modes[].name` | `String` | – | **(Pflicht)** MiniMessage-Name, in der ActionBar angezeigt. Dient auch als Kennung im Item, muss pro Item eindeutig sein |
| `Mechanics.mode_switch.modes[].enchantments` | `Map<String, int>` | `{}` | Verzauberung → Level, z. B. `SILK_TOUCH: 1`. Namen wie im Registry-Key (`fortune`, `silk_touch`, Groß-/Kleinschreibung egal, `minecraft:` optional). Level über dem Vanilla-Maximum sind erlaubt. Ungültige Einträge werden mit Warnung übersprungen. Leer = Modus ohne eigene Verzauberungen |
| `Mechanics.mode_switch.modes[].lore` | `String` | – | Optionale MiniMessage-Zeile, die den aktiven Modus zeigt |
| `Mechanics.mode_switch.modes[].sound` | `String` | – | Optionaler Sound beim Wechsel in diesen Modus |
| `Mechanics.mode_switch.trigger` | `String` | `shift_right_click` | `shift_right_click` oder `right_click`. Ungültig: Mechanic lädt nicht |
| `Mechanics.mode_switch.cooldown` | `Zeit` | `1` | Cooldown pro Spieler; blanke Zahl = Sekunden, oder mit Einheit `10s`, `5min` (Werte unter einer Sekunde werden gerundet, `0` = kein Cooldown) |

> Nur die Keys, die der Loader tatsächlich liest (`ItemConfigUtil.java`, `loadModeSwitchMechanic`).

## Beispiel

```yaml
multitool_hacke:
  material: DIAMOND_HOE
  Mechanics:
    mode_switch:
      trigger: shift_right_click
      cooldown: 1
      modes:
        - name: "<aqua>Behutsamkeit"
          enchantments: { SILK_TOUCH: 1 }
          lore: "<gray>Modus: <aqua>Behutsamkeit"
          sound: BLOCK_AMETHYST_BLOCK_CHIME
        - name: "<gold>Glück"
          enchantments: { FORTUNE: 4 }
          lore: "<gray>Modus: <gold>Glück IV"
          sound: BLOCK_AMETHYST_BLOCK_CHIME
```

## Zusammenspiel mit Enchantify

[Enchantify](enchantify.md) arbeitet von außen und **addiert** Level auf ein Ziel-Item (mit optionalem `limit`). Mode Switch dagegen **setzt** Level absolut. Das verträgt sich so:

- **Verzauberungen, die in keinem Modus vorkommen:** Völlig unkritisch. Mode Switch fasst sie nie an, ein per Enchantify aufgebrachtes Unbreaking oder Effizienz bleibt über alle Modiwechsel erhalten.
- **Verzauberungen, die in einem Modus vorkommen:** Enchantify wirkt nur, bis der nächste Wechsel stattfindet. Beispiel: Glück IV aus dem Modus plus ein Enchantify-Glück I ergibt Glück V. Beim Wechsel zu Behutsamkeit wird Glück entfernt, beim Wechsel zurück steht wieder Glück IV, der Bonus ist weg.
- **Empfehlung:** Enchantify-Items nur mit Verzauberungen konfigurieren, die kein Modus des Ziel-Items setzt. Soll ein Modus-Level darüber hinaus steigen, das höhere Level direkt im Modus eintragen.

Enchantify lässt sich auf ein Mode-Switch-Item anwenden, solange das Ziel kein eigenes `enchantify`-Mechanic trägt. Es ist keine zusätzliche Konfiguration nötig.

## Hinweise & Besonderheiten

- **Rechtsklick-Konflikte:** `timber`, `veinminer`, `bigmining` und `magnet` schalten bei jedem Rechtsklick um, ohne den Sneak-Zustand zu prüfen. Ein Mode-Switch-Item sollte keine davon tragen, sonst schalten beide gleichzeitig. Deshalb ist der Standard-Trigger Shift + Rechtsklick und nicht der einfache Rechtsklick.
- **Klick wird abgebrochen:** Ein passender Klick löst keinen Vanilla-Effekt aus (kein Boden-Pflügen bei Hacken, kein Platzieren). Blockklicks, die eine andere Mechanic schon verbraucht hat, werden ignoriert.
- **Cooldown:** Während des Cooldowns wechselt das Item nicht und zeigt eine ActionBar-Meldung. Der Cooldown gilt pro Spieler, nicht pro Item.
- **Modus aus der Config entfernt oder umbenannt:** Findet das Item seinen gespeicherten Modusnamen nicht mehr, wird er wie „noch kein Modus" behandelt, der nächste Klick aktiviert den ersten Modus. Zum Umbenennen eines Modus deshalb ggf. Items neu ausgeben.
- **Lore:** Die Zeile wird über den Klartext der `lore`-Einträge aller Modi gefunden und ersetzt, ohne Treffer angehängt. Haben mehrere Modi dieselbe Lore-Zeile, ist das unschädlich. Hat ein Modus keine `lore`, wird die Zeile des vorherigen Modus entfernt.
- **Nicht stapelbar:** Der Modus liegt im Item, ein Stack wechselt gemeinsam. Mode-Switch-Items sollten nicht stapelbar sein (z. B. mit `unstackable`).
