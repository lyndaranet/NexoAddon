# Item Seal

> Siegel-Items (Werkzeugschutz-Siegel, Bergungsmarke), die per Cursor-Klick auf ein Ziel-Item angewendet werden und ihm Ladungen eines Siegel-Typs mitgeben.

| | |
|---|---|
| **Config-Key** | `Mechanics.item_seal` |
| **Gilt für** | Item (das Siegel); wirkt auf beliebige Ziel-Items |
| **Listener-Klassen** | `ItemSealListener` (Anwenden), `BreakGuardSeal`, `SoulboundSeal` (Wirkung) |
| **Bedienung** | Siegel auf den Cursor, Linksklick oder Shift-Linksklick auf das Ziel-Item in einem Inventar |

## Was macht sie?

Wie beim Reparaturkit nimmt der Spieler das Siegel auf den Cursor und klickt mit Links auf ein Ziel-Item in einem Inventar. Der Klick wird abgebrochen (das Siegel wird nicht getauscht), das Ziel-Item bekommt Ladungen des Siegel-Typs im Item-PDC und eine Lore-Zeile. Ein eigener Listener setzt die Wirkung später um. Typen sind über `SealType` + `SealTypes` erweiterbar.

Gespeichert wird pro Typ nur die Anzahl der Ladungen und die Nexo-ID des Siegels, das sie gesetzt hat. Regeln wie `worlds`, `leave_durability` oder Meldungen liest die Wirkung zur Laufzeit aus der aktuellen Config dieses Siegels. Config-Änderungen gelten daher auch für bereits gesiegelte Items. Existiert die Siegel-ID nicht mehr, gelten die Defaults des Typs.

### Typen

- **`break_guard`** (Bruchschutz): Würde das Ziel-Item durch Haltbarkeitsverlust zerbrechen (`PlayerItemDamageEvent`), wird der Schaden so begrenzt, dass `leave_durability` (Default 1) Punkte übrig bleiben. Pro gerettetem Treffer wird eine Ladung verbraucht. Gilt für alle beschädigbaren Items mit positiver Maximalhaltbarkeit. Nexo hat in dieser Version keine eigene Haltbarkeits-Abbuchung (es setzt nur die Vanilla-Komponente), daher ist dieser Weg auch für Nexo-Items vollständig.
- **`soulbound`** (Seelenbindung): Beim Tod wird das Item aus den Drops entfernt und nach dem Respawn zurückgegeben (ursprünglicher Slot, sonst freier Slot, sonst vor die Füße). Dabei wird eine Ladung verbraucht. Zwischen Tod und Respawn liegen die Items serialisiert im Spieler-PDC und werden beim nächsten Respawn oder Join ausgeliefert (absturzsicher). Bei `keepInventory` passiert nichts und nichts wird verbraucht. In Welten, die laut `worlds` des Siegels gesperrt sind, droppt das Item normal und kostet nichts.

## Wann einsetzen?

- Premium-Shop: Werkzeugschutz-Siegel, damit teure Werkzeuge nicht endgültig zerbrechen
- Ereignis- und PvP-Welten: Bergungsmarke, die Items beim Tod behält, aber per `worlds.deny` in Event-Welten nicht greift
- Eigene Siegel-Typen später über das `SealType`-Interface

## Konfiguration

| Key | Typ | Default | Beschreibung |
|---|---|---|---|
| `Mechanics.item_seal.type` | `String` | **(Pflicht)** | `break_guard` oder `soulbound` (Registry `SealTypes`) |
| `Mechanics.item_seal.charges` | `int` | `1` | Ladungen pro Anwendung (1–1000) |
| `Mechanics.item_seal.max_charges` | `int` | `charges` (mind. 1) | Maximum dieses Typs am Ziel. Sind Ladungen vorhanden, wird nur bis zum Maximum aufgefüllt; ist es erreicht, wird nichts angewendet und nichts verbraucht |
| `Mechanics.item_seal.targets.allow` / `deny` | `List<String>` | leer | Vanilla-Material (mit oder ohne `minecraft:`), `nexo:<exakte id>` (case-sensitive, wird beim Laden gegen Nexo geprüft) oder Kategorien `tools`, `weapons`, `armor`, `damageable`, `any`. `deny` hat Vorrang, leeres `allow` = alles erlaubt. Ein Nexo-Item zählt nie als sein Trägermaterial |
| `Mechanics.item_seal.leave_durability` | `int` | `1` | Nur `break_guard`: so viele Punkte bleiben übrig |
| `Mechanics.item_seal.xp_cost` | `int` | `0` | Erfahrungspunkte pro Anwendung |
| `Mechanics.item_seal.target_lore` | MiniMessage | Typ-Default | Zeile am Ziel-Item, Platzhalter `{charges}`; leerer String = keine Zeile |
| `Mechanics.item_seal.apply_sound` / `trigger_sound` | Sound | keiner | Beim Anwenden bzw. wenn das Siegel wirkt |
| `Mechanics.item_seal.messages.<name>` | MiniMessage | Language-DB | `applied`, `full`, `denied`, `not_enough_xp`, `empty`, `single_item_only`, `triggered`; leerer String = Meldung aus |
| `Mechanics.item_seal.uses`, `worlds`, `requires` | – | – | Gemeinsame [MechanicLimits](../_limits.md). Ohne `uses` wird pro Anwendung 1 Siegel vom Stack verbraucht |

`conditions.sets` entfällt: Die Anwendung ist ein Inventarklick, keine Ausrüstungsfähigkeit.

## Beispiel

```yaml
werkzeugschutz_siegel:
  material: PAPER
  Mechanics:
    item_seal:
      type: break_guard
      charges: 3
      max_charges: 6
      targets:
        allow: [tools, weapons, armor]
bergungsmarke:
  material: NAME_TAG
  Mechanics:
    item_seal:
      type: soulbound
      targets:
        allow: [any]
      worlds:
        deny: [event]
```

Vollständig mit Testitems: [ITEM_SEAL_CONFIG_EXAMPLE.yml](../../src/main/resources/examples/ITEM_SEAL_CONFIG_EXAMPLE.yml).

## Hinweise & Besonderheiten

- **Nur einzelne Items:** Stapel (Menge > 1) werden abgelehnt (`single_item_only`). Ein Siegel lässt sich nicht auf ein anderes Siegel anwenden; `repair` und `item_seal` am selben Item schließen sich aus (der Loader warnt und lädt `item_seal` nicht).
- **Passt das Ziel nicht** (Typ oder `targets`), bleibt der Klick ein normaler Inventarklick. Abgelehnte Anwendungen (voll, zu wenig XP, `uses` leer, Welt/Job) brechen den Klick ab und kosten nichts. Mehrere Siegel desselben Typs: das zuletzt angewendete bestimmt die Regeln.
- **Totem:** Totem-Mechanic und Vanilla-Totem verhindern den Tod; es gibt kein `PlayerDeathEvent`, also wird keine Ladung verbraucht.
- **Grab-/Death-Chest-Plugins:** `soulbound` arbeitet auf `PlayerDeathEvent` mit Priorität `HIGHEST` und entfernt nur Items, die noch in `getDrops()` stehen. Plugins, die früher laufen und die Drops übernehmen, bekommen das Item, das Siegel greift dann nicht (keine doppelten Drops). Schaltet ein Plugin danach `keepInventory` ein (`MONITOR`-Prüfung), wird nichts zurückgegeben.
- **Amboss/Schleifstein:** Ladungen liegen im Item-PDC. Vanilla-Amboss und Schleifstein erhalten das PDC des Hauptitems; die Lore-Zeile wird beim nächsten Join per `SealData.refreshLore` wiederhergestellt, falls Lore verloren ging. Ein Amboss-Kombinieren zweier Items mit Siegel übernimmt nur das Ergebnis-Item. Im Spiel prüfen.
- **Lore nach Nexo-Rebuild:** Die Lore-Zeile wird per Klartext-Vergleich gefunden, nicht per Index, und beim Join neu geschrieben, falls ein Item-Update sie entfernt hat.
