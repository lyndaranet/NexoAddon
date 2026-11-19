# Repair

> Repariert ein beschädigtes Item, indem der Spieler ein Reparatur-Item aus der Cursor-Hand per Linksklick auf das Ziel-Item im Inventar "ablegt".

| | |
|---|---|
| **Config-Key** | `Mechanics.repair` |
| **Gilt für** | Item (das Reparatur-Material/-Werkzeug, nicht das zu reparierende Item) |
| **Listener-Klasse** | `Repair.RepairListener` |
| **Toggle/Sneak-Verhalten** | Kein Toggle – Linksklick im Inventar mit dem Repair-Item auf dem Cursor über einem beschädigten Item löst die Reparatur direkt aus |

## Was macht sie?

Die Mechanic hängt am **Reparatur-Item** (z. B. ein "Reparatur-Kit" oder ein Material). Hält der Spieler dieses Item mit dem Mauszeiger (Cursor) in einem Inventar und klickt links auf ein beschädigtes Item, wird der Klick abgefangen (`InventoryClickEvent` wird gecancelt). Repariert werden das angeklickte Vanilla- oder Nexo-Werkzeug, Waffen oder Rüstung, sofern der Ziel-Filter passt. Es gibt hier keinen `slot`-/`target`-Key; diese gehören zur passiven [Durability Regen](durability_regen.md).

Entweder wird ein Prozentsatz (`ratio`, aufgerundet) des aktuellen Schadens entfernt oder ein fester Wert (`fixed_amount`). Der Schaden sinkt höchstens bis `0`: Die maximale Haltbarkeit des Ziel-Items wird nie überschritten. Das Ziel muss `Damageable` sein, positiven Schaden und eine positive maximale Haltbarkeit besitzen (ItemMeta-`max_damage`, sonst Vanilla-Material). Papier mit nur einem Schadenswert ohne Haltbarkeit ist beispielsweise kein Reparaturziel.

Ohne `uses` bleibt der bisherige Kit-Verbrauch erhalten: Ein Reparatur-Werkzeug verliert pro erfolgreicher Reparatur einen Haltbarkeitspunkt; ohne eigene Haltbarkeit wird ein Stück verbraucht. Explizite `uses` ersetzen diesen Verbrauch durch MechanicLimits. Optional kostet jede **erfolgreiche Aktivierung** zusätzlich `xp_cost` Erfahrungspunkte. Nur wenn tatsächlich Schaden entfernt und die Reparatur übernommen wird, werden Kit-Verbrauch bzw. Nutzung, XP und Cooldown gemeinsam gebucht. Voll reparierte oder ungeeignete Ziele, fehlende XP, leere Nutzungen, gesperrte Welt/Job oder laufender Cooldown verursachen keinen Verbrauch. Bei fehlenden XP bleibt die Ausrüstung unverändert.

## Wann einsetzen?

- Reparatur-Kits im Shop, die pro Nutzung nur einen Teil des Schadens beheben (Ratio-basiert)
- Verbrauchsmaterialien, die eine feste Anzahl Durability-Punkte auffüllen (z. B. "Eisenbarren repariert 50 Punkte")
- Gezielte Beschränkung, welche Werkzeuge/Rüstungen mit einem bestimmten Reparatur-Item repariert werden dürfen (Whitelist/Blacklist)

## Konfiguration

| Key | Typ | Default | Beschreibung |
|---|---|---|---|
| `Mechanics.repair.ratio` | `double` | `0.0` | Anteil (0.0–1.0) des aktuellen Schadens, der pro Reparatur entfernt wird, z. B. `0.5` = 50 % des Restschadens. Hat Vorrang vor `fixed_amount`, sobald größer als 0 |
| `Mechanics.repair.fixed_amount` | `int` | `0` | Feste Anzahl an Durability-Punkten, die pro Reparatur entfernt wird (greift nur, wenn `ratio` nicht gesetzt bzw. `0` ist) |
| `Mechanics.repair.whitelist` | `List<String>` | `[]` (leer) | Vanilla-Materials oder Nexo-IDs, die als Ziel-Item repariert werden dürfen. Leer = alle Items erlaubt (sofern nicht per Blacklist ausgeschlossen) |
| `Mechanics.repair.blacklist` | `List<String>` | `[]` (leer) | Vanilla-Materials oder Nexo-IDs, die **nicht** repariert werden dürfen. Hat Vorrang vor der Whitelist |
| `Mechanics.repair.xp_cost` | `int` | `0` | Erfahrungspunkte pro erfolgreicher Aktivierung, **keine Level**. Fehlend/`0` = kostenlos; negative Werte werden auf `0` begrenzt. Auch eine Teilreparatur nahe voller Haltbarkeit kostet den gesamten Betrag |
| `Mechanics.repair.cooldown_seconds` | `int` | `0` | Cooldown pro Spieler und Reparatur-Nexo-ID, beginnt nur nach erfolgreicher Reparatur. Fehlend/`0` = keiner; negative Werte werden auf `0` begrenzt |
| `Mechanics.repair.uses.*` | Abschnitt | – | Optionaler Nutzungszähler des Reparatur-Items, siehe [MechanicLimits](../_limits.md). Ersetzt den bisherigen Item-/Haltbarkeitsverbrauch |
| `Mechanics.repair.worlds.*` | Abschnitt | – | Optionale Weltbeschränkung aus MechanicLimits |
| `Mechanics.repair.requires.*` | Abschnitt | – | Optionale Job-Voraussetzung aus MechanicLimits |

> Mindestens `ratio` oder `fixed_amount` muss im YAML vorhanden sein, damit die Mechanic überhaupt geladen wird.

## Beispiel

```yaml
repair_kit_diamond:
  material: DIAMOND
  Mechanics:
    repair:
      ratio: 0.5
      whitelist:
        - DIAMOND_PICKAXE
        - DIAMOND_SWORD
        - custom_nexo_tool

repair_kit_fixed:
  material: IRON_INGOT
  Mechanics:
    repair:
      fixed_amount: 50
      blacklist:
        - NETHERITE_SWORD
```

Testkonfiguration (wird im automatisierten Test durch den tatsächlichen Loader geladen):
[`src/test/resources/repair-xp.yml`](../../src/test/resources/repair-xp.yml)

```yaml
xp_repair_kit:
  material: PAPER
  Mechanics:
    repair:
      fixed_amount: 50
      xp_cost: 25
      cooldown_seconds: 10
      whitelist: [DIAMOND_PICKAXE, IRON_SWORD]
      blacklist: [ELYTRA]
      uses:
        max: 3
        on_empty: keep
      worlds:
        deny: []
```

Bei 24 XP bleibt ein beschädigtes Ziel unverändert. Bei mindestens 25 XP werden bis zu 50 Schadenspunkte entfernt, genau 25 XP und eine Nutzung abgezogen und 10 Sekunden Cooldown gestartet. Auch bei nur einem Schadenspunkt kostet die erfolgreiche Reparatur 25 XP. Ein voll repariertes Ziel verbraucht nichts. Ohne `xp_cost`, `uses`, `cooldown_seconds`, `worlds` und `requires` gelten die bisherigen kostenlosen Reparaturen mit normalem Kit-Verbrauch. Items mit `uses` sollten eine maximale Stackgröße von 1 haben.

## Language

Wie `container_sort` nutzt die Mechanic Lyndaras `language-spigot` / `LanguagePlayer` mit deutschen MiniMessage-Fallbacks als Actionbar. Die Schlüssel sind `nexoaddon.repair.not_enough_xp` (`{0}` = erforderliche Erfahrungspunkte), `nexoaddon.repair.empty` und `nexoaddon.repair.cooldown` (`{0}` = verbleibende Sekunden, aufgerundet). DE-/EN-Einträge stehen zum manuellen Import in [`repair_languages.sql`](../../src/main/resources/repair_languages.sql). Ohne Language-Plugin oder Übersetzung funktionieren die Fallbacks.

Das aktuelle XP-Guthaben wird mit Papers `calculateTotalExperiencePoints()` aus Level und Fortschrittsbalken geprüft; der historische Wert `getTotalExperience()` wird nicht als Guthaben verwendet. Der Abzug erfolgt mit `giveExp(-xp_cost, false)`, ohne Mending.

## Hinweise & Besonderheiten

- Das Ziel-Item darf selbst **kein** eigenes `repair`-Mechanic besitzen – so kann ein Reparatur-Item nicht auf ein anderes Reparatur-Item angewendet werden.
- Die Reparatur funktioniert in jedem Inventar, in dem ein `InventoryClickEvent` ausgelöst wird (Spielerinventar, Kisten, Custom-GUIs usw.), nicht nur im eigenen Inventar.
- Die vorhandene `isLeftClick()`-Auswahl bleibt erhalten: Linksklick und Shift-Linksklick können auslösen; Rechtsklick wird ignoriert. Wie bisher läuft der Handler auch bei bereits abgebrochenen Events; geschützte Custom-GUIs müssen deshalb im Staging geprüft werden.
- Whitelist/Blacklist beziehen sich auf das **Ziel-Item** (das beschädigte Item), nicht auf das Reparatur-Item selbst.
- Der Repair-Loader erkennt zuerst Vanilla-Materialien, sonst vorhandene Nexo-IDs ohne `nexo:`-Präfix; unbekannte Einträge werden wie bisher ignoriert. Der `nexo:`-Präfix der passiven Regeneration ist hier nicht verfügbar.
- Cooldowns sind im Arbeitsspeicher und werden beim Logout entfernt; Nutzungen bleiben im Item-PDC gemäß MechanicLimits erhalten.

## Prüfung und offene Staging-Fälle

Automatisierte Tests prüfen ausreichende/fehlende/exakt ausreichende XP, volle und ungeeignete Ausrüstung, Reparatur nahe voller Haltbarkeit, Ratio-Rundung/Vorrang, wirkungslose Reparaturen, abgelehnte ItemMeta-Übernahme, Welt-Sperren, `uses` einschließlich aller drei `on_empty`-Modi, erfolgsgebundenen Cooldown, bisherigen Kit-Verbrauch ohne XP-Option sowie den echten YAML-Loader. Bukkit-Spieler, Inventar und ItemStacks werden dabei simuliert; MechanicLimits wird unverändert verwendet.

Noch auf einem Paper-/Nexo-Staging-Server zu prüfen:

- Echte Vanilla- und Nexo-Items mit eigener `max_damage`, Waffen/Rüstung und Filter nach Nexo-ID; keine Überreparatur und keine Reparatur anderer Repair-Kits.
- XP-Balken/Levelwechsel bei exakt ausreichenden Punkten und über Levelgrenzen; gleichzeitige XP-Plugins und mehrfach schnelle Klicks.
- Spieler-, Kisten- und Custom-GUI-Inventare, Shift-Linksklick sowie Events, die andere Plugins abbrechen.
- Language mit DE/EN-Datenbankeinträgen, fehlenden Übersetzungen und deaktiviertem Plugin.
- Nutzungs-PDC/Lore nach Relog, Nexo-Itemupdate und Inventar-Sync; Job-Voraussetzungen mit echten JobSystem-Daten.
