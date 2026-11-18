# Growth

> Lässt per Rechtsklick auf einen Block Pflanzen im Quadrat um den Klickpunkt wachsen. Damit entstehen Gießkanne oder eine Axt, die Setzlinge wachsen lässt, rein über Config.

| | |
|---|---|
| **Config-Key** | `Mechanics.growth` |
| **Gilt für** | Item |
| **Listener-Klasse** | `GrowthMechanic.GrowthMechanicListener` |
| **Toggle/Sneak-Verhalten** | Immer aktiv bei Rechtsklick **auf einen Block** mit dem Item in der Haupthand (nicht in die Luft) |

## Was macht sie?

Beim Rechtsklick auf einen Block sucht die Mechanic im Quadrat `radius` um den angeklickten Block (Klickebene und die Ebene darüber, damit Klick auf Ackerland und Klick auf die Pflanze beide funktionieren) alle passenden, noch wachsbaren Pflanzen, nächste zuerst, begrenzt durch `max_blocks`. Jede davon wächst mit Wahrscheinlichkeit `chance` um `stages` Stufen:

- **Ageable-Pflanzen** (Weizen, Karotten, Kartoffeln, Rote Bete, Netzwarzen, Kürbis-/Melonenstängel, Kakao, Beerenbusch, ...): das Alter wird um `stages` erhöht, höchstens bis zur Reife. Dabei wird ein `BlockGrowEvent` ausgelöst, andere Plugins können das Wachstum also abbrechen.
- **Alle anderen Ziele** (Setzlinge u. a.): der Knochenmehl-Effekt wird `stages`-mal ausgelöst, ohne dass Knochenmehl verbraucht wird. Wie bei echtem Knochenmehl wächst ein Setzling dabei nicht garantiert.

Pro Klick wird **einmal** Cooldown und **einmal** `uses` abgezogen, egal wie viele Blöcke wachsen. Pflanzen in geschützten Bereichen (ProtectionLib) werden übersprungen.

## Wann einsetzen?

- Gießkanne: kleiner Radius, begrenzte Nutzungen, nur auf Plot-/Bauwelten
- Setzling-Axt: Timber-Axt, die zusätzlich Setzlinge wachsen lässt
- Event-Items mit hoher `chance` und langem Cooldown

## Konfiguration

| Key | Typ | Default | Beschreibung |
|---|---|---|---|
| `Mechanics.growth.radius` | `int` | `1` | `0` = nur der angeklickte Block, `1` = 3x3, `2` = 5x5 usw. (maximal `10`) |
| `Mechanics.growth.max_blocks` | `int` | gesamte Fläche | Harte Obergrenze verarbeiteter Pflanzen pro Klick, zählt auch Pflanzen, bei denen der `chance`-Wurf misslingt (mind. `1`, höchstens `200`) |
| `Mechanics.growth.chance` | `double` | `1.0` | Wahrscheinlichkeit pro Pflanze, `0.0` bis `1.0` |
| `Mechanics.growth.stages` | `int` | `1` | Wachstumsstufen pro Treffer bzw. Knochenmehl-Versuche (`1` bis `7`) |
| `Mechanics.growth.targets` | `List<Material>` | alle wachsbaren Pflanzen | Vanilla-Materialien, die wachsen sollen. Leer = alle Feldfrüchte (`Tag.CROPS`), alle Setzlinge, Netzwarzen, Kakao und Beerenbusch. Ungültige Einträge werden mit Warnung übersprungen; ist die Liste gesetzt, aber komplett ungültig, lädt die Mechanic nicht |
| `Mechanics.growth.cooldown` | `Zeit` | `0` | Cooldown pro Spieler; blanke Zahl = Sekunden, oder mit Einheit `10s`, `5min`, `500ms` |
| `Mechanics.growth.sound` | `String` | – | Optionaler Sound, einmal pro Klick am angeklickten Block |
| `Mechanics.growth.particle` | `String` | – | Optionaler Partikel pro gewachsener Pflanze (nur Partikel ohne Zusatzdaten, z. B. `HAPPY_VILLAGER`) |
| `Mechanics.growth.uses.*` | – | – | Nutzungslimit, siehe [_limits.md](../_limits.md) |
| `Mechanics.growth.worlds.*` | – | – | Weltbeschränkung, siehe [_limits.md](../_limits.md) |

> Nur die Keys, die der Loader tatsächlich liest (`ItemConfigUtil.java`, `loadGrowthMechanic`).

## Beispiel

```yaml
giesskanne:
  material: PAPER
  Mechanics:
    growth:
      radius: 2
      max_blocks: 25
      chance: 0.6
      stages: 1
      cooldown: 5
      targets: [WHEAT, CARROTS, POTATOES, BEETROOTS, OAK_SAPLING, BIRCH_SAPLING]
      particle: HAPPY_VILLAGER
      sound: ITEM_BONE_MEAL_USE
      uses:
        max: 200
        on_empty: destroy
      worlds:
        deny: [farmwelt]
```

## Hinweise & Besonderheiten

- **Farmwelt und CFW-Missbrauch:** Diese Mechanic ersetzt Wartezeit durch Items und ist in der Farmwelt ein Farming-Turbo, vor allem in Kombination mit Auto-Farm-Setups, Replant oder CFW (Custom Farm World). Immer `worlds.deny: [farmwelt]` (oder `worlds.allow` auf Bau-/Plotwelten) setzen, `uses` begrenzen und `cooldown` nicht auf `0` lassen. Auf Nutzungsstand und Cooldown vertrauen reicht nicht: ein hoher `radius` mit `chance: 1.0` und `stages: 7` macht jeden Klick zur Vollernte.
- **Nur Klick auf Blöcke:** Rechtsklicks in die Luft löst die Mechanic nicht aus, dort bleiben die Toggles von Timber, VeinMiner und BigMining frei.
- **Kombination mit Timber/VeinMiner/BigMining:** Deren Toggle schaltet auch beim Rechtsklick auf Blöcke um, überspringt den Klick aber, wenn `growth` ihn bereits verbraucht hat (`growth` läuft mit Priorität `LOW` vor den Toggles). Ein Rechtsklick auf Pflanzen wächst also nur, ein Rechtsklick in die Luft oder auf einen Block ohne wachsbare Pflanze in Reichweite schaltet um.
- **Nur bei Treffer aktiv:** Liegt keine wachsbare Pflanze im Bereich, passiert nichts und der Klick läuft normal weiter. Interaktive Blöcke (Truhen, Türen) behalten ihre Funktion, es sei denn, sie sind selbst ein Ziel.
- **Cooldown und `uses` nur bei Erfolg:** Gibt es keine wachsbare Pflanze im Bereich (alles ausgewachsen, Schutzbereich, `worlds`), werden weder Cooldown noch Nutzung verbraucht. Sobald mindestens eine Pflanze im Bereich war, zählt der Klick, auch wenn der `chance`-Wurf überall misslingt.
- **Ausgewachsene Pflanzen:** Sie zählen weder zu `max_blocks` noch verbrauchen sie Nutzungen.
- **Nexo-Blöcke:** Custom-Blöcke werden nie beeinflusst, auch wenn ihr Basis-Material in `targets` steht.
- **Sound:** Wird einmal pro Klick abgespielt (nicht pro Pflanze).
- **Nicht stapelbar:** Items mit `uses` sollten nicht stapelbar sein (z. B. mit `unstackable`).
