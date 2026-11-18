# Inventory Transform

> Wandelt per Rechtsklick Zutaten im Inventar des Spielers anhand konfigurierter Rezepte um (z. B. 9 Kohle zu 1 Kohleblock). Wiederverwendbar für Kompressor, Schmelz-Beutel, Edelstein-Presse oder Ähnliches rein über Config.

| | |
|---|---|
| **Config-Key** | `Mechanics.inventory_transform` |
| **Gilt für** | Item |
| **Listener-Klasse** | `InventoryTransformMechanic.InventoryTransformMechanicListener` |
| **Toggle/Sneak-Verhalten** | Immer aktiv bei Rechtsklick mit dem Item in der Haupthand |

## Was macht sie?

Beim Rechtsklick mit dem Item in der Haupthand wird das **erste vollständig ausführbare Rezept in YAML-Reihenfolge** genau einmal ausgeführt. Ausführbar heißt: Alle Zutaten sind in den regulären Inventarslots (Slot 0-35, ohne Rüstung und Nebenhand) vorhanden **und** alle Ausgaben passen vollständig hinein. Das auslösende Item ist nie Zutat und nie Ausgabeziel, solange es im Slot bleibt.

Die Planung läuft auf einer Kopie der Slots: erst werden die Zutaten aus allen passenden Stacks abgezogen (Slot-Reihenfolge), dann die Ausgaben einsortiert (zuerst vorhandene Stacks mit identischem Item inkl. Metadaten bis zum Stacklimit auffüllen, dann leere Slots, auch solche, die durch den Verbrauch frei wurden). Erst wenn alles aufgeht, wird der Plan in einem Schritt übernommen; sonst bleibt das Inventar unverändert. Nutzung (`uses`), Cooldown, Sound und Erfolgsmeldung werden nur bei erfolgreicher Umwandlung gebucht.

Ist es die **letzte Nutzung** und verschwindet das auslösende Item (`on_empty: destroy`, bzw. `consume` bei einem einzelnen Item), steht sein Slot der Ausgabe zur Verfügung.

## Wann einsetzen?

- Kompressor: 9 Kohle/Eisen/Gold zum jeweiligen Block
- Presse für eigene Nexo-Items (z. B. Edelstein-Splitter zu Edelstein)
- Mehrstufige Rezepte mit mehreren Zutaten und mehreren Ausgaben

## Konfiguration

| Key | Typ | Default | Beschreibung |
|---|---|---|---|
| `Mechanics.inventory_transform.recipes` | `List<Recipe>` | – | **(Pflicht)** Rezepte in Prioritätsreihenfolge. Ohne gültiges Rezept lädt die Mechanic nicht |
| `recipes[].name` | `String` | `#<Nummer>` | Name für Logs und die Erfolgsmeldung (`<recipe>`) |
| `recipes[].inputs` | `List<{item, amount}>` | – | **(Pflicht)** Zutaten, nicht leer |
| `recipes[].outputs` | `List<{item, amount}>` | – | **(Pflicht)** Ausgaben, nicht leer |
| `...item` | `String` | – | **(Pflicht)** Vanilla-Material (`COAL`, `mc:COAL`, `minecraft:coal`) oder exakte Nexo-ID. Ein Name, der Material und Nexo-ID sein könnte, ist Vanilla; `nexo:<id>` erzwingt Nexo |
| `...amount` | `int` | – | **(Pflicht)** Positive ganze Zahl (zusammen je Item höchstens `100000`) |
| `Mechanics.inventory_transform.cooldown` | `Zeit` | `0` | Cooldown pro Spieler und Item; blanke Zahl = Sekunden, oder mit Einheit `10s`, `5min`, `500ms` |
| `Mechanics.inventory_transform.sound` | `String` | – | Optionaler Sound am Spieler, nur bei Erfolg |
| `Mechanics.inventory_transform.messages.success` | `MiniMessage` | `<green>Umgewandelt: <white><recipe>` | Action-Bar bei Erfolg; leerer Text = aus |
| `Mechanics.inventory_transform.messages.missing` | `MiniMessage` | `<red>Dir fehlen Zutaten.` | Action-Bar, wenn kein Rezept genug Zutaten hat; leerer Text = aus |
| `Mechanics.inventory_transform.messages.no_space` | `MiniMessage` | `<red>Nicht genug Platz im Inventar.` | Action-Bar, wenn Zutaten da sind, aber keine Ausgabe passt; leerer Text = aus |
| `Mechanics.inventory_transform.uses.*` | – | – | Nutzungslimit, siehe [_limits.md](../_limits.md) |
| `Mechanics.inventory_transform.worlds.*` | – | – | Weltbeschränkung, siehe [_limits.md](../_limits.md) |
| `Mechanics.inventory_transform.requires.*` | – | – | JobSystem-Voraussetzung, siehe [_limits.md](../_limits.md) |

> Nur die Keys, die der Loader tatsächlich liest (`ItemConfigUtil.java`, `loadInventoryTransformMechanic`).

## Beispiel

Lokale Testkonfiguration mit zwei Rezepten: 9 Kohle zu 1 Kohleblock und ein Rezept mit Nexo-ID (`test_gem` und `test_gem_block` sind Platzhalter für eigene Nexo-Items).

```yaml
test_kompressor:
  material: PAPER
  Mechanics:
    inventory_transform:
      cooldown: 2
      sound: BLOCK_ANVIL_USE
      messages:
        success: "<green>Gepresst: <white><recipe>"
      recipes:
        - name: kohle_zu_block
          inputs:
            - item: COAL
              amount: 9
          outputs:
            - item: COAL_BLOCK
              amount: 1
        - name: gem_zu_block
          inputs:
            - item: nexo:test_gem
              amount: 4
          outputs:
            - item: nexo:test_gem_block
              amount: 1
      uses:
        max: 50
        on_empty: destroy
      worlds:
        deny: []
```

## Hinweise & Besonderheiten

- **Zutaten-Matcher:** Eine Vanilla-Referenz (`COAL`, `mc:COAL`, `minecraft:coal`) passt nur auf ein Item, das bis auf die Menge einem frischen Stack desselben Materials entspricht (`ItemStack#isSimilar`). Umbenannte Items, Items mit Lore, Verzauberungen oder Plugin-Daten (PDC) und alle Nexo-Items (auch mit gleichem Trägermaterial) sind keine Vanilla-Zutat und bleiben beim Abzug im Inventar liegen. `nexo:<id>` wählt exakt die Nexo-ID (Groß-/Kleinschreibung zählt).
- **Ausgabe-Stacking:** Vorhandene Stacks werden nur aufgefüllt, wenn sie dem Ausgabe-Item inklusive Metadaten entsprechen (`ItemStack#isSimilar`). Mengen über dem Stacklimit werden auf mehrere Slots verteilt.
- **Ungültige Einträge:** Beim Laden meldet der Log Item-ID, Rezept und Grund (unbekanntes Material/Nexo-ID, Luft, kein Item, fehlende/nichtpositive Menge, leere Liste). Ein ungültiger Eintrag verwirft das **ganze Rezept**, damit nichts gratis oder verschluckt wird. Gleiche Items innerhalb von `inputs`/`outputs` werden zusammengezählt.
- **Überlappende Rezepte:** Jedes Rezept wird gegen den unveränderten Inventarzustand geprüft; das erste ausführbare gewinnt, die anderen laufen im selben Klick nicht. Ein Rezept ohne Ausgabeplatz fällt auf das nächste durch.
- **Klick bleibt unangetastet bei Fehlschlag:** Nur bei erfolgreicher Umwandlung wird der Klick abgebrochen (kein Platzieren/Interagieren). Bei Cooldown, fehlenden Zutaten oder fehlendem Platz gibt es nur die Action-Bar-Meldung.
- **Cooldown:** gilt pro Spieler und Item-ID und wird nur bei Erfolg gestartet.
- **Aufgebrauchtes Item** (`on_empty: keep`, 0 Nutzungen): keine Umwandlung.
- **Test:** Die Planungs- und Matcher-Logik (`InventoryTransformPlanner`) ist serverfrei in `InventoryTransformPlannerTest` abgedeckt. Der Vergleich mit echten Bukkit-Items (`isSimilar`) braucht einen Server:
  1. `test_kompressor` geben, ins Inventar legen: 4x `COAL` unverändert, 20x `COAL` umbenannt (Amboss), 20x `COAL` mit Lore, 20x `COAL` mit PDC-Wert (z. B. per Befehl/anderem Plugin), 20x ein Nexo-Item mit Trägermaterial `COAL`.
  2. Rechtsklick: Nachricht `missing`, nichts verändert.
  3. 5x unveränderte `COAL` dazu, Rechtsklick: genau 9 Standard-Kohle weg, 1 `COAL_BLOCK` da; umbenannte, Lore-, PDC- und Nexo-Stacks haben unveränderte Mengen und Meta.
