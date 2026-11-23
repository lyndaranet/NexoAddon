# Material Counter

`Mechanics.material_counter` zeigt die Gesamtmenge eines Materials in der Actionbar an, solange das Zähler-Item im konfigurierten Ausrüstungsslot liegt. Es verändert oder verbraucht keine Items. Ein Beispiel ist **Materialblick** in der Nebenhand: Das Item in der Haupthand bestimmt, welches Material gezählt wird.

## Konfiguration

| Key | Default | Bedeutung |
|---|---|---|
| `slot` | `offhand` | Aktivierung: `mainhand`, `offhand`, `armor_head`, `armor_chest`, `armor_legs`, `armor_feet`, `any`. Wie bei den bestehenden Ausrüstungsprüfungen bedeutet `any` Haupt- oder Nebenhand. Ein Item im Rucksack aktiviert nichts. |
| `target` | `mainhand` | Aktuelles Haupthanditem, Vanilla-Material wie `STONE` / `minecraft:stone` oder **exakte**, case-sensitive Nexo-ID wie `nexo:lyndara_crystal`. Feste Nexo-IDs werden beim Laden validiert. |
| `scope` | `[storage]` | Nicht leere Liste der unten beschriebenen Bereiche. Überlappende Slots werden genau einmal gezählt. |
| `include_nexo` | `false` | Nur bei einem Vanilla-Ziel: auch Nexo-Items mit gleichem Trägermaterial zählen. Ein Nexo-Ziel bleibt unabhängig davon auf seine exakte ID beschränkt. |
| `actionbar` | `"<gray><material>: <white><amount>"` | MiniMessage mit `<material>` (Name als Adventure-Komponente) und `<amount>` (Gesamtmenge, einschließlich **0**). Leerer Text deaktiviert diese Anzeigequelle. |
| `worlds`, `requires` | keine Einschränkung | Bestehende [MechanicLimits](../_limits.md): Weltfreigaben/-sperren und Job-/Level-/Prestige-Voraussetzungen. |
| `conditions.sets` | keine | Bestehende [Setbedingungen](passive_effect.md), einschließlich `set`, `min_parts`, `slots` und `required_parts`. |

Unbekannte Felder, ungültige Ziele/Bereiche oder fehlerhafte Setbedingungen laden die Mechanic nicht und erzeugen eine Warnung mit Item-ID und Konfigurationspfad. `uses` ist für die rein lesende Anzeige nicht vorgesehen.

| Bereich in `scope` | Physische Spielerinventarslots |
|---|---|
| `storage` | Hauptinventar **inklusive Hotbar**, 0–35 |
| `hotbar` | 0–8 |
| `main_inventory` | Rucksack ohne Hotbar, 9–35 |
| `mainhand` | aktuell ausgewählter Hotbar-Slot |
| `offhand` | Nebenhand, 40 |
| `armor` | Rüstung, 36–39 |

Cursor, offene Truhen, Endertruhe, Crafting-Slots sowie Inhalte von Shulkern, Bundles oder anderen verschachtelten Containern werden nie durchsucht. Ein Container-Item selbst zählt nur, wenn es auf das Ziel passt. Der Zähler summiert **Stackmengen**, nicht belegte Slots. Namen, Lore, PDC, Haltbarkeit oder Verzauberungen teilen ein Vanilla-Material bzw. eine Nexo-ID nicht in getrennte Zählziele auf.

Bei `target: mainhand` wird ein Vanilla-Haupthanditem zum Vanilla-Ziel, ein Nexo-Item zum exakten Nexo-Ziel. Ein leeres Haupthanditem blendet diese Quelle aus. Ein festes Ziel bleibt auch bei leerer Haupthand und Bestand 0 sichtbar. Ohne `include_nexo: true` zählt ein Vanilla-Ziel keine Nexo-Trägermaterialien mit.

## Beispiele

Vollständige Nexo-Datei mit beiden Werkzeugen und einem Beispielziel: [MATERIAL_COUNTER_CONFIG_EXAMPLE.yml](../../src/main/resources/examples/MATERIAL_COUNTER_CONFIG_EXAMPLE.yml).

```yaml
materialblick:
  material: SPYGLASS
  itemname: "<aqua>Materialblick"
  Mechanics:
    material_counter:
      slot: offhand
      target: mainhand
      scope: [storage]
      actionbar: "<aqua><material> <dark_gray>» <white><amount>"

kristallzaehler:
  material: COMPASS
  itemname: "<light_purple>Kristallzähler"
  Mechanics:
    material_counter:
      slot: offhand
      target: "nexo:lyndara_crystal"
      scope: [storage]
      actionbar: "<light_purple><material> <dark_gray>» <white><amount>"
```

`lyndara_crystal` muss als Nexo-Item existieren. Für einen festen Vanilla-Zähler etwa `target: AMETHYST_SHARD` verwenden. Um die Nebenhand ausdrücklich einzubeziehen: `scope: [storage, offhand]`.

## Integration und Aktualisierung

Vor der Implementierung geprüft: `InventoryUtil`, `InventoryTransformMechanic`/`InventoryTransformPlanner`, `DurabilityRegenMechanic`, `PassiveEffectMechanic`, `EquipmentConditions`, `EquipmentSetEvaluator`, `EquipmentSetConfig`, `MechanicLimits`, `Messages`, `BossBarUtil` und die Reload-/Registrierungswege. Die bestehenden Inventarhelfer bieten keine passende lesende Bereichszählung: `InventoryUtil` entfernt Teilstacks; die Transformationsplanung verändert Inventare. Daher zählt die neue Mechanic nur ausdrücklich gewählte Slots und übernimmt deren Vanilla-/Nexo-Trennung. Slot-, Set- und Welt-/Jobprüfungen werden direkt wiederverwendet.

Inventarklicks (einschließlich Shift-/Nummerntasten-/Creative-Aktionen), Drag, Schließen, Ausrüstungswechsel, Hotbar-/Handwechsel, Aufheben, Wegwerfen, Verbrauch, Bruch, Platzieren und Interaktionen merken den Spieler vor. **Eine gemeinsame Aufgabe im Folgetick** liest den übernommenen Inventarzustand; Events desselben Ticks werden pro Spieler gebündelt. Abgebrochene Aktionen werden nicht verändert. Ein gemeinsamer synchroner Abgleich alle **20 Ticks** erfasst zusätzlich ereignislose Pluginänderungen, prüft Bedingungen erneut und hält die Actionbar sichtbar. Unveränderte Texte werden höchstens alle 20 Ticks erneut gesendet. Bei Serverlag entsprechen Ticks nicht exakt einer Sekunde.

Auch Bogenschüsse, Projektilstarts sowie Füllen und Leeren von Eimern lösen ein gebündeltes Update nach dem Verbrauch aus.

Mehrere passende Items erzeugen keine eigenen Anzeigetasks. Die erste berechtigte, nicht leere Quelle gewinnt in der bestehenden Reihenfolge **Haupthand → Nebenhand → Kopf → Brust → Beine → Füße**. Entfernen oder Sperren der Quelle lässt die nächste übernehmen. Pro Spieler existiert höchstens eine Zähleranzeige. Logout, Tod, Deaktivierung, Reload und Shutdown entfernen die Anzeigezustände; ausstehende Aufgaben werden abgebrochen bzw. gegen veraltete Ausführung abgesichert. Reload leert auch die zwischengespeicherten Namen fester Ziele.

Es gibt im Bestand keine zentrale Actionbar-Prioritätsverwaltung. `Messages` versendet einzelne MiniMessages, `BossBarUtil` verwaltet den getrennten Bossbar-Kanal. Der Zähler verwendet wie bestehende Mechaniken Adventure/MiniMessage und fasst ausschließlich seine eigenen Quellen zusammen. Andere Plugins oder Mechaniken können dieselbe Actionbar weiterhin überschreiben; deren Priorisierung ist damit nicht zentral lösbar. Die vorhandenen Bossbars werden nicht beansprucht.

Vanilla-Namen sind für feste Ziele clientseitig übersetzbare Materialnamen, Nexo-Namen stammen vom konfigurierten Item. Für dynamische Ziele wird der Anzeigename des tatsächlichen Haupthanditems verwendet. Der Materialplatzhalter wird als Komponente eingesetzt und interpretiert keine zusätzlichen MiniMessage-Tags im Namen.

## Verifikation und verbleibende Servertests

Verifiziert am 22.11.2026 mit dem lokalen IntelliJ-Maven: gezielter Lauf `mvn -o -Dtest=MaterialCounterMechanicTest test`, anschließend vollständiger Build `mvn -o package`: **519 Tests erfolgreich**, davon **23 Material-Counter-Tests**, keine Fehler oder übersprungenen Tests. Das erzeugte `target/NexoAddon-1.17.0.jar` enthält die Mechanic, den Listener und die Beispiel-YAML. `git diff --check` ist sauber. Im Build bleiben bestehende Deprecation-/JDK-Warnungen anderer Klassen und Bibliotheken.

`MaterialCounterMechanicTest` prüft Mengen über mehrere Stacks, Vanilla/Nexo und exakte IDs, umbenannte Vanilla-Items, alle Bereiche und Überschneidungen, ausgeschlossene Container-/Cursor-/Ausrüstungsslots, Menge 0, Material-/ID-/Hotbarwechsel, gebündelte Inventar-/Pickup-/Drop-/Consume-Updates, feste Quellreihenfolge, stille Änderungen, Anzeigeintervall, gemeinsame Bedingungen, Aktivierung/Deaktivierung, mehrere Spieler, Tod/Respawn, Logout und Reload inklusive veralteter Callbacks. Auch die ausgelieferte YAML wird eingelesen.

Auf einem Paper-/Nexo-Stagingserver verbleiben:

1. Beide Beispiele ausrüsten; echte Nexo-IDs mit gleichem Trägermaterial, benannte Vanilla-Items, volle/teilweise Stacks und Bestand 0 prüfen.
2. Shift-/Doppelklick, Nummerntasten, Creative, Drag, F-Tausch, Pickup, Q/Strg-Q, Essen/Trinken, Platzieren, Eimer, Crafting und fremde Inventaränderungen prüfen. Nach normalen Events im Folgetick, nach ereignislosen Änderungen spätestens beim 20-Tick-Abgleich aktualisieren.
3. Shulker-/Bundle-Inhalte, geöffnete Container, Cursor, Rüstung und Nebenhand ausschließen; ausdrücklich konfigurierte Bereiche und überlappende Bereiche dagegen genau einmal zählen.
4. Welt-/Job-/Setbedingungen ändern, mehrere Zähler in verschiedenen Ausrüstungsslots tragen, Gewinner entfernen, sterben/respawnen, ausloggen und wieder einloggen. Reload mit entferntem/geändertem Zähler bzw. geändertem Nexo-Anzeigenamen durchführen.
5. Actionbar-Verhalten zusammen mit vorhandenen Fähigkeiten und anderen Plugins sowie Last mit mehreren Spielern prüfen. Die Tests starten keinen Minecraft-Server und bestätigen keine Folia-Kompatibilität; die synchrone Ausführung folgt den vorhandenen Bukkit-Ausrüstungsmechaniken.
