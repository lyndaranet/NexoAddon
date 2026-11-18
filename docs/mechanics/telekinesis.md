# Telekinesis

> Lässt abgebaute Blöcke direkt ins Spielerinventar wandern, statt am Boden zu droppen.

| | |
|---|---|
| **Config-Key** | `Mechanics.telekinesis` |
| **Gilt für** | Item (Werkzeug) |
| **Listener-Klasse** | `Telekinesis.TelekinesisListener` |
| **Toggle/Sneak-Verhalten** | Kein Toggle – immer aktiv, solange `enabled: true` |

## Was macht sie?

Baut ein Spieler mit einem Telekinesis-Werkzeug einen Block ab, greift die Mechanic mit höchster Event-Priorität in das `BlockBreakEvent` ein (nur wenn der Block regulär Drops erzeugen würde). Statt die berechneten Drops am Boden zu droppen, werden sie direkt dem Spielerinventar hinzugefügt; ist das Inventar voll, fallen nur die überschüssigen Items regulär am Block-Standort zu Boden. Über eine optionale Whitelist (`materials`/`nexo_ids`) lässt sich Telekinesis auf bestimmte Blocktypen beschränken – sind beide Listen leer, greift die Mechanic für alle abgebauten Blöcke.

## Wann einsetzen?

- Premium-Werkzeuge, die das Aufsammeln von Drops überflüssig machen
- Kombination mit BigMining/VeinMiner/Timber, um zu verhindern, dass Blöcke außerhalb der eigentlichen Whitelist (z. B. Nachbarblöcke im Radius) versehentlich mit ins Inventar wandern
- Abbau in gefährlichem Terrain (Lava, Wasser, Abgründe), wo Drops sonst verloren gehen könnten

## Konfiguration

| Key | Typ | Default | Beschreibung |
|---|---|---|---|
| `Mechanics.telekinesis.enabled` | `bool` | `true` | **(Pflicht, Abschnitt `Mechanics.telekinesis` muss vorhanden sein)** Ob Telekinesis aktiv ist |
| `Mechanics.telekinesis.materials` | `List<String>` | `[]` (leer) | Vanilla-Blocktypen, für die Telekinesis greift. Leer (zusammen mit `nexo_ids`) = alle Blöcke |
| `Mechanics.telekinesis.nexo_ids` | `List<String>` | `[]` (leer) | Nexo-Custom-Block-IDs, für die Telekinesis greift |


## Drop-Filter (`drop_filter`, optional)

| Key | Beschreibung |
|---|---|
| `mode` | `allowlist` (nur gelistete Items) oder `denylist` (alle außer den gelisteten) |
| `items` | Liste aus Vanilla-Materialien (`STONE`, `mc:STONE`, `minecraft:stone`) und exakten Nexo-IDs (`nexo:<id>`) |

- Ohne `drop_filter` bleibt das Verhalten unverändert. Leere Allowlist lässt nichts durch, leere Denylist alles.
- Vanilla-Einträge prüfen den Materialtyp von Nicht-Nexo-Items (Name/Lore egal). Nexo-Items werden nur über ihre ID zugeordnet – ihr Trägermaterial zählt nicht (`PAPER` trifft kein Nexo-Item auf Papier-Basis).
- Nexo-Items müssen als `nexo:<id>` geschrieben werden; ein fehlerhafter Filter (fehlender/ungültiger `mode`, `items` keine Liste, unbekanntes Item) wird mit Item-ID, Config-Pfad und Grund geloggt und die **ganze Mechanic wird nicht geladen**.
- Telekinesis: Der Filter prüft jeden Drop-Stack einzeln, *nach* der Block-Whitelist (`materials`/`nexo_ids`). Abgewiesene Stacks fallen normal am Block zu Boden; ist nichts aufnehmbar, bleibt das Event unverändert (inkl. `BlockDropItemEvent`). Bei vollem Inventar fallen die Restmengen ebenfalls am Block.

## Beispiel

```yaml
super_pickaxe:
  material: NETHERITE_PICKAXE
  Mechanics:
    telekinesis:
      enabled: true
      materials:
        - IRON_ORE
        - DEEPSLATE_IRON_ORE
      nexo_ids:
        - nexo_custom_ore
      drop_filter:            # optional
        mode: denylist
        items:
          - COBBLESTONE
          - nexo:slag
```

## Hinweise & Besonderheiten

- Wird `event.setDropItems(false)` bereits durch eine andere Mechanic/ein anderes Plugin vorher gesetzt (z. B. Silk-Touch-Ersatzlogik), greift Telekinesis nicht, da keine Drops mehr vorhanden sind.
- Ist eine Whitelist gesetzt, wird zuerst gegen `materials` geprüft; nur wenn `nexo_ids` zusätzlich gefüllt ist, wird für Nexo-Custom-Blöcke zusätzlich deren Block-ID geprüft.
- Kombiniert sich problemlos mit BigMining, VeinMiner und Timber, da jede zusätzlich gebrochene Blockfläche ihr eigenes reguläres `BlockBreakEvent` auslöst und somit ebenfalls von Telekinesis erfasst wird.

- **Zeitpunkt der Gutschrift:** Erst nach bestätigtem Abbau. Vanilla-Abbau: im `BlockDropItemEvent` (aufgenommene Items werden aus der Drop-Liste entfernt, es entsteht nie ein Item-Entity). Das Drop-Event kennt den Block-Whitelist-Treffer (Nexo-ID) nicht mehr, deshalb merkt der `BlockBreakEvent` den Versuch je Spieler+Position vor; die Vormerkung wird beim Abschluss verbraucht, bei spätem Abbruch (MONITOR) verworfen und spätestens am Tickende aufgeräumt. Jeder neue Versuch ersetzt die alte Vormerkung seiner Position, Zusatzblöcke haben andere Positionen und berühren die des Hauptblocks nicht.
- **Zusatzblöcke** von BigMining/VeinMiner/Timber/AreaMining (`Telekinesis.completeExtraBreak`): Drops werden am noch vorhandenen Block ermittelt, der Block wird entfernt, und nur wenn er wirklich weg ist, wird gutgeschrieben. Scheitert die Entfernung, bleiben Block und Inventar unverändert.
- **BetterMine:** `bonus_drops` wird nicht ausgelöst, wenn Telekinesis die Drops dieses Abbaus übernimmt (wie vor der Umstellung). Nimmt der `drop_filter` nichts auf, gilt der normale Drop-Pfad inklusive Bonus.
