# Block Transform

> Wandelt per Rechtsklick den angeklickten Block anhand einer `from -> to`-Liste in einen anderen Block um. Damit entstehen Betonmischer, Oxidierungstalisman, Sprühdose oder Frostgriff rein über Config.

| | |
|---|---|
| **Config-Key** | `Mechanics.block_transform` |
| **Gilt für** | Item |
| **Listener-Klasse** | `BlockTransformMechanic.BlockTransformMechanicListener` |
| **Toggle/Sneak-Verhalten** | Immer aktiv bei Rechtsklick mit dem Item in der Haupthand |

## Was macht sie?

Beim Rechtsklick mit dem Item in der Haupthand sucht die Mechanic für den angeklickten Block den ersten passenden Eintrag in `transforms` und ersetzt den Block durch `to`. `from` und `to` akzeptieren Vanilla-Materialien oder Nexo-Block-IDs. Pro Klick wird genau ein Schritt gemacht: Ketten wie `COPPER_BLOCK -> EXPOSED_COPPER -> WEATHERED_COPPER -> OXIDIZED_COPPER` werden daher mit mehreren Klicks durchlaufen. Mit `radius` werden zusätzlich die Nachbarn in der Klickebene umgewandelt (nächste zuerst, begrenzt durch `max_blocks`). Jeder einzelne Block wird gegen ProtectionLib geprüft (`canBreak` und `canBuild`); geschützte Blöcke werden übersprungen, auch wenn die Fläche über eine Plotgrenze reicht. Blockzustände wie Ausrichtung oder Achse bleiben erhalten, soweit der Zielblock sie kennt (bei Nexo-Zielblöcken nicht). Pro Klick wird einmal `uses` abgezogen, egal wie viele Blöcke sich ändern.

## Wann einsetzen?

- Betonmischer: Trockenbeton (Nexo-Block) wird zu Beton
- Oxidierungstalisman oder Wachs-Entferner: Kupfer schrittweise oxidieren
- Sprühdose: färbt Wolle, Glas oder Beton in eine Zielfarbe
- Frostgriff: Wasser zu Eis, Lava zu Obsidian

## Konfiguration

| Key | Typ | Default | Beschreibung |
|---|---|---|---|
| `Mechanics.block_transform.transforms` | `List<{from, to}>` | – | **(Pflicht)** Umwandlungsregeln; `from`/`to` sind Vanilla-Material oder Nexo-Block-ID. Ungültige Einträge (unbekannter Name, Item statt Block, Nexo-Item ohne Block, `from` = `to`, `from` = Luft) werden mit Warnung samt Item-ID, Eintragsnummer und Grund übersprungen; ohne gültigen Eintrag lädt die Mechanic nicht |
| `Mechanics.block_transform.radius` | `int` | `0` | `0` = nur der angeklickte Block, `1` = 3x3 in der Klickebene, `2` = 5x5 usw. (maximal `10`) |
| `Mechanics.block_transform.max_blocks` | `int` | gesamte Fläche | Harte Obergrenze umgewandelter Blöcke pro Klick (mind. `1`, höchstens die Fläche des Radius) |
| `Mechanics.block_transform.cooldown` | `Zeit` | `0` | Cooldown pro Spieler; blanke Zahl = Sekunden, oder mit Einheit `10s`, `5min`, `500ms` |
| `Mechanics.block_transform.sound` | `String` | – | Optionaler Sound, einmal pro Klick am angeklickten Block |
| `Mechanics.block_transform.particle` | `String` | – | Optionaler Partikel pro umgewandeltem Block (nur Partikel ohne Zusatzdaten, z. B. `WAX_OFF`) |
| `Mechanics.block_transform.uses.*` | – | – | Nutzungslimit, siehe [_limits.md](../_limits.md) |
| `Mechanics.block_transform.worlds.*` | – | – | Weltbeschränkung, siehe [_limits.md](../_limits.md) |

> Nur die Keys, die der Loader tatsächlich liest (`ItemConfigUtil.java`, `loadBlockTransformMechanic`).

## Beispiel

```yaml
oxidierungstalisman:
  material: PAPER
  Mechanics:
    block_transform:
      cooldown: 1
      radius: 0
      max_blocks: 1
      transforms:
        - from: COPPER_BLOCK
          to: EXPOSED_COPPER
        - from: EXPOSED_COPPER
          to: WEATHERED_COPPER
        - from: WEATHERED_COPPER
          to: OXIDIZED_COPPER
      sound: BLOCK_COPPER_PLACE
      particle: WAX_OFF
      uses:
        max: 50
        on_empty: destroy
      worlds:
        deny: []
```

Flüssigkeiten und Nexo-Blöcke:

```yaml
frostgriff:
  material: PAPER
  Mechanics:
    block_transform:
      radius: 1
      cooldown: 3
      transforms:
        - from: WATER
          to: ICE
        - from: LAVA
          to: OBSIDIAN
        - from: nexo:trockenbeton   # nexo: erzwingt eine Nexo-ID
          to: WHITE_CONCRETE
```

## Hinweise & Besonderheiten

- **Nicht kombinierbar mit `widehoe`:** Beide reagieren auf Rechtsklick auf Blöcke in der Haupthand. Ein Item sollte nicht beide Mechanics tragen, sonst entscheidet die Listener-Reihenfolge (Block Transform überspringt bereits abgebrochene Klicks, WideHoe bricht Klicks auf Erde/Gras ab). Dasselbe gilt für andere Rechtsklick-Block-Mechanics mit gleichem Ziel-Block.
- **Nur bei Treffer aktiv:** Passt der angeklickte Block zu keinem `from`, passiert nichts und der Klick läuft normal weiter (Truhen öffnen, Türen bedienen). Der Klick wird nur abgebrochen, wenn mindestens ein Block tatsächlich umgewandelt werden darf (oder der Cooldown läuft).
- **Cooldown und `uses` nur bei Erfolg:** Wird kein Block umgewandelt (kein Treffer, alle Blöcke geschützt, `worlds`, `requires`), werden weder Cooldown noch Nutzung verbraucht. Ist die Welt per `worlds` gesperrt, reagiert das Item ohne Meldung nicht.
- **Eine Stufe pro Klick:** Pro Block gilt nur der erste passende Eintrag aus `transforms`; ein umgewandelter Block wird im selben Klick nicht weiter umgewandelt.
- **Flüssigkeiten:** Nur Quellblöcke werden umgewandelt, keine fließenden. Weil Vanilla Flüssigkeiten beim Klick durchreicht, nutzt die Mechanic (sobald ein `from` WATER oder LAVA ist) einen eigenen Raytrace auf Quellblöcke; das funktioniert auch beim Klick in die Luft auf eine Wasseroberfläche.
- **Klickebene:** `radius` wirkt senkrecht zur angeklickten Fläche (Klick auf Oberseite = X/Z-Ebene, auf eine Seitenwand = Höhe und Breite der Wand).
- **Nexo-Blöcke:** `from` prüft die Nexo-ID des Blocks; ein Vanilla-`from` wie `NOTE_BLOCK` trifft keine Nexo-Blöcke. Bei Namensgleichheit mit einem Vanilla-Material gewinnt Vanilla, mit dem Präfix `nexo:` wird die Nexo-ID erzwungen. Nexo-Blöcke werden synchron und ohne Drops ersetzt (Entfernen mit leerem Drop). Der Wechsel gilt erst als erfolgreich, wenn die Nexo-ID am Zielblock tatsächlich steht; sonst wird der Originalblock wiederhergestellt (nur wenn die Position noch leer oder unverändert ist, sonst Warnung im Log). Nutzung und Cooldown werden erst nach mindestens einer bestätigten Änderung gebucht, eine Fläche zählt als eine Aktivierung, und die Nutzung wird nur am auslösenden Item abgezogen. **Nicht unterstützt** (Eintrag wird beim Laden mit Warnung übersprungen): Nexo-Storage-Blöcke als `from` (Inhalt ginge verloren) und Nexo-Stringblöcke als `from` mit Nexo-Block als `to`.
- **Sound:** Wird einmal pro Klick abgespielt (nicht pro Block), damit er bei großem `radius` nicht übereinander lärmt.
- **Nicht stapelbar:** Items mit `uses` sollten nicht stapelbar sein (z. B. mit `unstackable`).
