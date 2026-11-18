# Portable Inventory

> Öffnet beim Rechtsklick mit dem Item ein virtuelles Inventar (Werkbank, Amboss, Endertruhe, ...). Das Gegenstück zu [InventoryType](inventorytype.md) zum Mitnehmen: gleiche Öffnungs-Logik, nur ausgelöst durch ein Item statt durch einen Block oder ein Furniture.

| | |
|---|---|
| **Config-Key** | `Mechanics.portable_inventory` |
| **Gilt für** | Item |
| **Listener-Klasse** | `PortableInventoryMechanic.PortableInventoryMechanicListener` |
| **Toggle/Sneak-Verhalten** | Kein Toggle – jeder Rechtsklick (Luft oder Block) mit dem Item in der Haupthand öffnet das Inventar |

## Was macht sie?

Rechtsklick in die Luft oder auf einen Block mit dem Item in der Haupthand öffnet das Inventar des konfigurierten `type`. Geöffnet wird über `InventoryType.open(Player)`, dieselbe Methode, die auch die `inventoryType`-Mechanic nutzt. Welche Typen echte Vanilla-Menüs sind und welche nur eine leere GUI liefern, steht deshalb in [InventoryType](inventorytype.md).

Echte, funktionsfähige Menüs: `WORKBENCH`, `ANVIL`, `ENDER_CHEST`, `SMITHING`, `CARTOGRAPHY`, `LOOM`, `STONECUTTER`, `GRINDSTONE`, `ENCHANTING`. `ENDER_CHEST` öffnet die **echte Enderkiste des Spielers**, kein neues Inventar. Jeder andere Typ liefert nur eine leere Generic-GUI.

Das Item selbst wird nie platziert oder benutzt: Der Item-Teil des Klicks wird immer abgebrochen, zusätzlich wird `BlockPlaceEvent` für diese Items abgebrochen.

## Wann einsetzen?

- Mobile Werkbank, mobiler Amboss, Rucksack-Enderkiste als Item
- Belohnungen oder Shop-Items mit begrenzten Nutzungen (`uses`)
- Premium-Items, die per `permission` auf einen Rang beschränkt sind

## Konfiguration

| Key | Typ | Default | Beschreibung |
|---|---|---|---|
| `Mechanics.portable_inventory.type` | `String` (Bukkit `InventoryType`) | `WORKBENCH` | Zu öffnender Inventar-Typ. Ungültiger Wert: Mechanic lädt nicht (Warnung im Log) |
| `Mechanics.portable_inventory.title` | `String` (MiniMessage) | Standardtitel des Typs | Titel des geöffneten Inventars |
| `Mechanics.portable_inventory.cooldown` | `Zeit` | `0` | Cooldown pro Spieler; blanke Zahl = Sekunden, oder mit Einheit `10s`, `5min` (`0` = kein Cooldown) |
| `Mechanics.portable_inventory.cancel_block_interaction` | `boolean` | `false` | `true`: Rechtsklick auf interaktive Blöcke (Truhen, Türen, ...) öffnet das Item-Inventar und die Block-Interaktion wird abgebrochen. `false`: interaktive Blöcke behalten ihre Interaktion, das Item öffnet dann nichts |
| `Mechanics.portable_inventory.permission` | `String` | – | Optionale Permission. Fehlt sie, kommt eine ActionBar-Meldung und nichts öffnet sich. `require_permission` wird als Alias gelesen |
| `Mechanics.portable_inventory.worlds.allow` / `.deny` | `List<String>` | `[]` | Weltbeschränkung, `deny` hat Vorrang. Siehe [Limits](../_limits.md) |
| `Mechanics.portable_inventory.uses.*` | Abschnitt | unbegrenzt | Nutzungslimit (`max`, `on_empty`, `lore`). Siehe [Limits](../_limits.md) |

> Nur die Keys, die der Loader tatsächlich liest (`ItemConfigUtil.java`, `loadPortableInventoryMechanic`).

## Beispiel

```yaml
mobile_werkbank:
  material: PAPER
  Mechanics:
    portable_inventory:
      type: WORKBENCH
      cooldown: 2
      cancel_block_interaction: true
      worlds:
        deny: [event]

mobile_enderkiste:
  material: ENDER_EYE
  Mechanics:
    portable_inventory:
      type: ENDER_CHEST
      title: "<dark_purple>Mobile Enderkiste"
      permission: lyndara.portable.enderchest
      uses:
        max: 25
        on_empty: destroy
        lore: "<gray>Nutzungen: <white>{uses}/{max}"
```

## Hinweise & Besonderheiten

- **Basismaterial:** Es sollte ein nicht platzierbares Material sein (z. B. `PAPER`, `ENDER_EYE`, `STICK`). Ist es doch platzierbar, wird das Platzieren trotzdem abgebrochen.
- **Sneaken:** Mit gedrückter Shift-Taste überspringt Vanilla die Block-Interaktion, das Item öffnet das Inventar dann auch bei `cancel_block_interaction: false`.
- **Reihenfolge der Prüfungen:** Weltbeschränkung, Permission, Cooldown, dann `uses`. Eine Nutzung und der Cooldown werden erst verbraucht, wenn das Inventar tatsächlich geöffnet wird.
- **Furniture/Entities:** Die Mechanic hängt am `PlayerInteractEvent`. Rechtsklick auf Furniture oder Entities (die kein Block-Klick sind) löst sie nicht aus.
- **`require_not_in_combat`:** Wird **nicht unterstützt**, weil NexoAddon kein Kampf-Tag kennt. Der Key wird ignoriert (Warnung im Log). Ein Kampf-Tag eines anderen Plugins (z. B. CombatLogX) ließe sich über dessen API ergänzen, falls gewünscht.
- **Nicht stapelbar bei `uses`:** Der Nutzungsstand liegt im Item. Items mit `uses` sollten nicht stapelbar sein.
- **LOOM:** `LOOM` wird jetzt vom gemeinsamen `InventoryType.open` als echtes Menü geöffnet. Das gilt auch für die `inventoryType`-Mechanic (vorher leere Generic-GUI).
