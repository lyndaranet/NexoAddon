# MechanicLimits (uses, worlds & requires)

> Gemeinsamer Helper für ein Nutzungslimit am Item (`uses`), eine Weltbeschränkung (`worlds`) und eine Job-Voraussetzung des Lyndara-JobSystems (`requires`). Jede Mechanic kann beides unverändert unter ihrem eigenen Abschnitt lesen, statt eigene Zähler oder Welt-Checks zu bauen.

| | |
|---|---|
| **Config-Key** | `Mechanics.<key>.uses` und `Mechanics.<key>.worlds` (im Abschnitt der jeweiligen Mechanic) |
| **Gilt für** | Item |
| **Klasse** | `MechanicLimits` (`items/mechanics/`), kein eigener Listener |
| **Toggle/Sneak-Verhalten** | keins – wirkt in der Mechanic, die den Helper einbindet |

## Was macht er?

`MechanicLimits.fromSection(section)` liest `uses` und `worlds` aus dem Abschnitt einer Mechanic. `isAllowed(World)` prüft die Weltbeschränkung, `tryUse(ItemStack)` zieht eine Nutzung ab und wendet bei Erschöpfung das Verhalten `on_empty` an. Der komplette Zustand (aktuelle Nutzungen, Maximum, zuletzt gerenderte Lore-Zeile) liegt im PersistentDataContainer des Items unter `nexoaddon:limits_uses`, `nexoaddon:limits_max` und `nexoaddon:limits_lore`. Es gibt keinen Zustand im Arbeitsspeicher.

## Wann einsetzen?

- Werkzeuge/Fähigkeiten mit begrenzter Anzahl Einsätze (z. B. 25 Teleports, dann weg)
- Items, die nur in bestimmten Welten funktionieren (z. B. nur `farmwelt`) oder in anderen gesperrt sind
- Statt hartkodierter Weltnamen wie bei `spawnerbreak`/`bedrockbreak` (`"Plots"`) in neuen Mechanics

## Konfiguration

| Key | Typ | Default | Beschreibung |
|---|---|---|---|
| `uses.max` | `int` | – | Maximale Nutzungen. **(Pflicht für uses)** – fehlt der Key oder ist er `<= 0`, gibt es kein Limit |
| `uses.on_empty` | `String` | `destroy` | Verhalten bei der letzten Nutzung: `destroy`, `keep` oder `consume` |
| `uses.lore` | `String` (MiniMessage) | – | Optionale Lore-Zeile mit Platzhaltern `{uses}` und `{max}`; ohne Key keine Zeile |
| `worlds.allow` | `List<String>` | `[]` | Nur in diesen Welten erlaubt; leer = überall |
| `worlds.deny` | `List<String>` | `[]` | In diesen Welten gesperrt; hat Vorrang vor `allow` |
| `requires.job` | `String` | – | Job des Lyndara-JobSystems (Enum-Name oder deutscher Name ohne Umlaute, z. B. `graeber`). **(Pflicht für requires)** |
| `requires.min_level` | `int` | `1` | Mindestlevel im Job; höheres Prestige erfüllt jedes Level |
| `requires.min_prestige` | `int` | `0` | Mindest-Prestige im Job |
| `requires.message` | `String` (MiniMessage) | – | Nachricht an den Spieler, wenn die Voraussetzung fehlt (höchstens alle 3 Sekunden); Platzhalter `<level>`, `<prestige>` |

> Die Keys liegen unterhalb des Mechanic-Abschnitts, z. B. `Mechanics.<key>.uses.max`. Weltnamen werden ohne Beachtung der Groß-/Kleinschreibung verglichen.

`on_empty`:

| Wert | Wirkung bei der letzten Nutzung |
|---|---|
| `destroy` | Der Stack wird entfernt |
| `keep` | Item bleibt mit `0` Nutzungen, weitere Nutzung wird verweigert (`EMPTY`) |
| `consume` | Ein Item des Stacks wird entfernt, ein Rest-Stack startet mit vollen Nutzungen |

## Beispiel

```yaml
mein_item:
  material: DIAMOND_PICKAXE
  Mechanics:
    <key>:
      uses:
        max: 25
        on_empty: destroy   # destroy | keep | consume
        lore: "<gray>Nutzungen: <white>{uses}/{max}"
      worlds:
        allow: [farmwelt]
        deny: []
      requires:
        job: graeber
        min_level: 20
        message: "<red>Du brauchst Gräber Level <level>."
```

Einbindung in Loader und Listener einer Mechanic:

```java
// ItemConfigUtil: Abschnitt der Mechanic übergeben, z. B. in einem Record-Feld speichern
MechanicLimits limits = MechanicLimits.fromSection(section.getConfigurationSection("Mechanics.<key>"));

// Listener
if (!limits.isAllowedFor(player)) return;   // Welt und requires; isAllowed(World) prüft nur die Welt
ItemStack item = player.getInventory().getItemInMainHand();
if (limits.tryUse(item) == MechanicLimits.UseResult.EMPTY) return;
// ... Aktion ausführen ...
player.getInventory().setItemInMainHand(item); // geänderten Stack zurückschreiben
```

## Hinweise & Besonderheiten

- **Serverwechsel/Weltwechsel:** Nutzungen hängen nur am Item-NBT und gehen daher bei Weltwechsel, Relog, Neustart und Servertausch (z. B. Farmwelt ↔ CityBuild) nicht verloren – vorausgesetzt, dein Inventar-Sync überträgt den vollständigen Stack inklusive PDC. Der Namespace ist fest `nexoaddon` und damit auf allen Servern identisch.
- **Lazy-Init:** Hat ein Item noch keinen gespeicherten Wert (frisch aus Nexo), startet `tryUse` mit `uses.max`. `init(item)` schreibt den vollen Stand samt Lore sofort, z. B. beim Geben des Items.
- **Lore & Nexo-Updates:** Baut Nexo das Item aus der Config neu auf, kann die Lore-Zeile verschwinden, die Nutzungen bleiben. `refreshLore(item)` zeichnet sie aus dem gespeicherten Stand neu. Die Zeile wird per Klartext-Vergleich gefunden, nicht per Index, und bleibt korrekt, wenn andere Plugins Lore-Zeilen einfügen.
- **Nicht stapelbar:** Items mit `uses` sollten nicht stapelbar sein (Max-Stack-Größe 1, z. B. über die `unstackable`-Mechanic), weil ein Stack den Zähler teilt.
- **Config-Änderung:** Ein später geändertes `uses.max` gilt nur für neue Items; bestehende behalten ihr gespeichertes Maximum.
- **`requires` (JobSystem):** Greift nur in Mechanics, die `isAllowedFor(player)` aufrufen: aktuell `event_trigger.on_damage`, `mob_pull`, `repair`, `block_transform`, `inventory_transform`, `durability_regen`, `totem`, `growth`, `portable_inventory`, `job_boost`, `job_trigger`, `item_seal`, `builder_wand`, `random_place`, `area_plant`, `mob_ward`, `food_regen`, `bonus_loot`, `periodic_boon`, `piercing_strike`, `fishing_boost`, `container_sort`, `item_storage` (`uses.on_empty` muss `keep` sein), `biome_locator` (`uses` nur bei angezeigtem Ergebnis) und `measure` (nur `worlds`/`requires`; `uses` wird dort abgelehnt). `furniture.ability_trigger` prüft `worlds`/`requires`, lehnt `uses` ab (kein Item, das den Zähler trägt). Ältere Mechanics prüfen es nicht; ihre Event-Handler laufen großteils auch auf abgebrochenen Events, ein zentrales Sperren per Event-Abbruch würde sie also nicht zuverlässig stoppen. Neue Mechanics rufen einfach `isAllowedFor(player)` statt `isAllowed(world)`.
- **Reparatur:** `repair` bucht `uses` nur bei erfolgreicher Reparatur zusammen mit optionalen XP-Kosten und Cooldown. Ein expliziter Nutzungszähler ersetzt dort den bisherigen Kit-Verbrauch. `durability_regen` nutzt nur Welt-/Job-Prüfungen, ohne `uses` abzuziehen. XP und Cooldown sind Optionen der aktiven Reparatur und keine allgemeinen MechanicLimits-Felder.
- **`requires` ist fail-closed:** Fehlt das JobSystem, ist der Job unbekannt oder sind die Daten des Spielers noch nicht geladen, gilt die Voraussetzung als nicht erfüllt. Ohne JobSystem auf dem Server also kein `requires` verwenden.
- **Passive Mechanics:** Mit gesetzter `requires.message` meldet z. B. `durability_regen` bei jedem Intervall erneut, dass etwas fehlt. Dort besser ohne `message`.
- `infinite` einschließlich der Aliasse `infinite_bucket` und `infinite_food` verwendet den Helper für Welt-/Job-Prüfungen und optionale Nutzungen; Items mit `uses` müssen dort einzeln verwendet werden.
- Bestehende Mechanics (`bedrockbreak`, `spawnerbreak`, `particle_aura`) nutzen den Helper (noch) nicht und behalten ihr bisheriges Verhalten.
