# Container Sort

`Mechanics.container_sort` sortiert per Rechtsklick mit einem Nexo-Item in der **Haupthand** die angeklickte Truhe, Redstone-Truhe, Doppelkiste oder das Fass (`target: container`, Default), das eigene Inventar (`target: inventory`) oder beides (`both`). Die Blockinteraktion wird dabei unterdrückt. Nebenhand-Events werden ignoriert; zusätzliche Events im selben Tick werden pro Spieler entprellt.

## Schema

| Key unter `Mechanics.container_sort` | Default | Bedeutung |
|---|---|---|
| `mode` | `type` | `type`: Materialname alphabetisch, danach exakte, case-sensitive Nexo-ID (Vanilla zuerst). `amount`: Stackmenge absteigend **nach** Zusammenlegen, bei Gleichstand nach Typ. `category`: nach der Kategorie aus [`categories.yml`](item_categories.md), unbekannte Items in `other` am Ende. Ungültiger Modus lädt die Mechanic nicht und erzeugt eine Warnung. |
| `then` | `type` | Sortierung **innerhalb** einer Kategorie bei `mode: category`: `type` oder `amount`. |
| `target` | `container` | `container`: Rechtsklick auf Behälter. `inventory`: Rechtsklick in die Luft sortiert **nur die Slots 9–35** des Spielers (Hotbar, Rüstung, Nebenhand bleiben unberührt). `both`: beides. |
| `inventory_trigger` | `shift_right_click_air` | Auslöser für das eigene Inventar: `right_click_air`, `shift_right_click_air` oder `shift_left_click_air`. |
| `cooldown` | `0` | Bestehender Zeitparser: Zahl in Sekunden oder z. B. `2s`, `5min`. Pro Spieler und auslösender Nexo-ID. |
| `permission` | keine | Zusätzliche Permission für das Werkzeug. Ersetzt keine Containerrechte. |
| `sound` | keiner | Bukkit-Sound bei tatsächlicher Änderung. |
| `messages.success` | Language / deutscher Fallback | Erfolgsnachricht als MiniMessage in der ActionBar. |
| `messages.unchanged` | Language / deutscher Fallback | Bereits sortiert. |
| `messages.denied` | Language / deutscher Fallback | Fehlende Permission oder verweigerte/fehlgeschlagene Zugriffsprüfung. |
| `messages.changed` | Language / deutscher Fallback | Konflikt mit dem Ausgangszustand bzw. nicht ausführbarer Plan. |
| `messages.empty` | Language / deutscher Fallback | Keine Nutzungen verfügbar. |
| `messages.inventory_success` / `inventory_unchanged` | Language / deutscher Fallback | Meldungen für das eigene Inventar. |
| `messages.cooldown` | Language / deutscher Fallback | Restzeit; `{0}` = aufgerundete Sekunden. |
| `uses`, `worlds`, `requires` | unbegrenzt / keine Einschränkung | Unveränderte [MechanicLimits](../_limits.md), einschließlich Job-/Level-/Prestige-Voraussetzungen. |

Ein leerer `messages.*`-String unterdrückt die Meldung. Ohne Override wird optional `language-spigot` über dessen `LanguagePlayer`-API wie in `virtual-storage` verwendet: Keys `nexoaddon.container_sort.<name>`. Die DE-/EN-Einträge stehen in [`languages.sql`](../../src/main/resources/languages.sql) und müssen in die bestehende Language-Datenbank importiert werden. Ohne Language bzw. bei fehlendem Key gilt der deutsche Fallback. NexoAddon hatte bisher keine eigene Language-Abstraktion; andere Mechanics verwenden direkte MiniMessages.

## Zwei Testkonfigurationen

Vollständige, kopierbare Datei: [`CONTAINER_SORT_CONFIG_EXAMPLE.yml`](../../src/main/resources/examples/CONTAINER_SORT_CONFIG_EXAMPLE.yml).

```yaml
test_container_sort_type:
  material: STICK
  itemname: "<green>Sortierstab: Typ"
  Mechanics:
    container_sort:
      mode: type
      cooldown: 2s
      sound: BLOCK_NOTE_BLOCK_PLING
      messages:
        unchanged: ""

test_container_sort_amount:
  material: BLAZE_ROD
  itemname: "<gold>Sortierstab: Menge"
  Mechanics:
    container_sort:
      mode: amount
      cooldown: 5s
      permission: lyndara.container_sort
      uses:
        max: 25
        on_empty: keep
        lore: "<gray>Nutzungen: <white>{uses}/{max}"
      worlds:
        deny: [event]
```

Bei `uses` sollten die Werkzeuge nicht stapelbar sein, da der Nutzungsstand wie bei den anderen Mechanics am ItemStack liegt.

## Sortierung und Übernahme

- `ContainerSortPlanner` ist unabhängig von Bukkit wiederverwendbar. Sein ItemStack-Adapter verwendet `clone()`, `isSimilar()`, die **exakte** Nexo-ID und `ItemStack.getMaxStackSize()`, zusätzlich begrenzt durch das Inventarlimit. Weder Material-Templates noch neu gebaute Nexo-Items werden als Ersatz verwendet.
- Kompatible Stacks werden in ursprünglicher Slotreihenfolge aufgefüllt. Metadaten, PDC, Haltbarkeit, Verzauberungen, Item-Komponenten und individuelle Daten bleiben über die geklonten Originale erhalten. Verschiedene UUIDs oder andere Metadaten verhindern Zusammenlegen.
- Danach erfolgt eine stabile Sortierung; gleiche Sortierschlüssel behalten ihre Reihenfolge. Leere Slots stehen am Ende. Auch übergroße Ausgangsstacks werden nur dann aufgeteilt, wenn alles in die vorhandenen Slots passt; andernfalls wird der Plan verworfen.
- Der Listener prüft Welt/Job/Permission, Cooldown und verfügbare Nutzungen vor dem Eingriff. Er plant auf vollständig geklonten Inhalten und berechnet die Nutzung nur auf einer Werkzeugkopie.
- Unmittelbar vor der synchronen Übernahme werden Blocktyp/Doppelkisten-Zuordnung, Zugriffsrechte, ausgewählter Hotbar-Slot, Werkzeug und jeder Container-Slot inklusive Menge und Metadaten erneut geprüft. Bei Abweichung wird die Aktion ohne Verbrauch beendet; es gibt keinen automatischen Retry.
- Nur ein geänderter, erfolgreich übernommener Plan schreibt die Werkzeugkopie zurück und startet den Cooldown. Leere, bereits sortierte, abgelehnte oder während der Prüfung veränderte Container verbrauchen nichts.

## Verwendete Zugriffskontrollen

`ContainerAccess.mayModify` prüft **jede Hälfte** einer Doppelkiste vor der Planung und erneut vor der Übernahme. Eine Ablehnung oder ein Fehler beendet die gesamte Aktion.

| Integration | Prüfung |
|---|---|
| Bukkit-Interaktion | Bereits verweigerte Block-/Item-Interaktionen werden bei `HIGHEST` respektiert. |
| ProtectionLib | Bestehende registrierte Adapter: `canInteract` **und** `canUse`. Aufrufe erfolgen direkt, da die öffentliche ProtectionLib-Fassade 1.0.7/1.0.8 Ausnahmen schluckt und dann `true` liefert. Die interne Adapterliste wird deshalb gezielt reflektiv gelesen; bei inkompatibler API oder fehlendem Adapter eines bekannten aktivierten Providers wird abgelehnt. |
| PlotSquared | Zusätzliche native `checkPlayerBlockEvent(INTERACT_BLOCK)`-Prüfung **an der Containerposition**, inklusive Mitgliedern/Trusted mit Online-Eigentümer-Regeln, `use`-Flags, zusammengeführten Plots, Straßen, unbeanspruchten Plots und Admin-Interaktionsrechten. Denied-Spieler werden abgelehnt. Der schwächere ProtectionLib-Plot-Adapter wird ersetzt. |
| WorldGuard | Native RegionQuery mit `CHEST_ACCESS` einschließlich Build-/Membership-Fallback und Session-Bypass. Der allgemeine ProtectionLib-WorldGuard-Adapter wird ersetzt. |
| Vanilla-Lock | `Container.isLocked()`: gesperrte Container werden immer abgelehnt, auch mit passendem Schlüssel. Diese erste Version emuliert keine Lock-Key-Prüfung. |
| QuickShop-Hikari / QuickShop | Bestehende Hikari-API aus dem benachbarten QuickShop-/quickshop-lyndara-Projekt: `getShop(location, true)`, dann `playerAuthorize(ACCESS_INVENTORY)` oder `quickshop.other.open`. Kauf-/Vorschau-Rechte genügen nicht. Auch Shops auf nur einer Doppelkistenhälfte werden geprüft. Eine inkompatible ältere QuickShop-API wird abgelehnt. |
| LWC | Optionale API `findProtection` und `canAccessProtection`; keine bloße Prüfung, ob ein Lock existiert. |
| LockettePro | Optionale API `isLocked`, `isOwner`/`isUser`. |

Optionale Plugins sind in `paper-plugin.yml` mit Classpath-Verknüpfung registriert. Reflektive API-Fehler und Runtime-/Linkage-Fehler werden abgefangen; die Aktion wird abgelehnt und maximal alle 30 Sekunden eine Warnung protokolliert. Es werden keine künstlichen Interact-/InventoryOpen-Events ausgelöst, die unbeabsichtigt Shops bedienen oder Inventare öffnen könnten. Andere Shop-/Lock-Plugins benötigen einen passenden Adapter; ein beliebiges Plugin ohne solche Prüfung ist durch diese Liste nicht abgedeckt.

## Bestand und Verifikation

Geprüft wurden `InventoryTransformMechanic`/`InventoryTransformPlanner`, `PortableInventoryMechanic`, `MechanicLimits`, Magnet-Plotregeln sowie `virtual-storage` (`ItemQuery`, `ItemHash`, `StorageAccess`, `Lang`). `virtual-storage` sortiert aggregierte DB-Zeilen mit anderen Filtern und Favoriten; dessen Sortierung bzw. Serialisierung wird für physische Container nicht übernommen. Wiederverwendet werden Konventionen für Registrierung, Zeitparser, MiniMessage-Overrides und MechanicLimits; der neue Planer erhält die vollständigen Stacks über einen Adapter.

Automatisiert in `ContainerSortPlannerTest` (15 Tests, serverloser Stack-Adapter):

- Mengenerhaltung pro Material/Nexo-ID/Metadatenvariante und unveränderte Eingabe.
- Gleiche Materialien mit unterschiedlichen Namen, PDC-/UUID-Daten, Verzauberungen und Haltbarkeit als opake Metadaten; Kopien statt Rekonstruktion.
- Exakte, case-sensitive Nexo-IDs bei gleichem Trägermaterial, getrennt von Vanilla; auch bei zu großzügiger Similarity-Prüfung.
- Individuelle Limits 1/7/16/64, Inventarlimit, Aufteilen übergroßer Stacks, Platzmangel und ungültige Limits.
- Typ-/Mengenreihenfolge, stabile Gleichstände, leere Slots, No-op und Konflikt ohne Writer-Aufruf.
- 500 reproduzierbare Zufallsinventare je Modus mit 54 Slots: Mengenerhaltung, Limits und idempotentes Wiederholen.

Die Tests ersetzen keinen Bukkit-/Plugin-Integrationstest: echte Item-Komponenten/PDC-Serialisierung, Eventreihenfolge und Schutz-APIs müssen auf Staging überprüft werden. Build: `mvn -o package` (lokales Maven aus IntelliJ verwenden, falls `mvn` nicht im PATH liegt).

## Offene Staging-Fälle

1. **Fremde Plots:** Eigentümer, Trusted, Mitglied mit Eigentümer online/offline, Fremder ohne Denied-Eintrag, Denied-Spieler, öffentliche `use`-Flags, Admin-Bypass; Straßen, freie und zusammengeführte Plots. Ein Fremder ohne Zugriffsrecht darf trotz permissiver ProtectionLib nicht sortieren.
2. **Doppelkisten:** Beide Klickseiten, unterschiedliche Rechte je Hälfte, Plot-/WG-Grenze, Lock oder Shop nur auf der anderen Hälfte; jede Ablehnung verhindert die komplette Änderung. Truhe/Redstone-Truhe/Fass, volle und leere Inventare prüfen.
3. **WorldGuard:** `chest-access deny` bei erlaubtem `interact/use`, Mitglied/Nichtmitglied, globale/überlappende Regionen, Bypass; Verhalten bei nicht verfügbarer Regionabfrage.
4. **Shopkisten:** QuickShop-Hikari mit Besitzer, autorisiertem Mitarbeiter, normalem Käufer und Admin; beide Hälften und Fässer. Keine Kauf-/Vorschauaktion auslösen. Cache-/Bestandsanzeige nach Sortierung prüfen; Original-QuickShop ohne Hikari-API muss sicher ablehnen.
5. **Locks:** Vanilla-Lock mit/ohne Schlüssel muss immer ablehnen. LWC privat/öffentlich/Passwort und LockettePro Eigentümer/Nutzer/Fremder sowie API-Ausfall prüfen. Andere eingesetzte Lock-/Shop-Plugins benötigen gegebenenfalls einen weiteren Adapter.
6. **Daten und Abrechnung:** Echte Nexo-Items mit gleichem Trägermaterial, reparierte/umbenannte/verzauberte Items, PDC, individuelle UUIDs und Stacklimit-Komponenten vorher/nachher vergleichen. Erste Änderung kostet genau eine Nutzung; wiederholter sortierter Klick, Cooldown, fehlender Job/Welt/Permission und `uses: 0` kosten nichts. Letzte Nutzung mit `keep`, `destroy`, `consume` prüfen.
7. **Konflikt/Events:** Hopper, zweiter Spieler, Pluginänderung während einer Zugriffsabfrage, Wechsel des gehaltenen Slots, Umbau einer Doppelkiste, beide Hände und schnelle Klicks; bei Konflikt keine Übernahme/Nutzung. Auf Folia zusätzlich regionale Ausführung an Chunk-/Regiongrenzen testen.

## Kategorie-Modus und eigenes Inventar

- `mode: category` ordnet nach dem Rang der Kategorie (`ItemCategories.rank`, O(1)); der Rang wird je Stack einmal berechnet, nicht pro Vergleich. Ein Nexo-Item wird nur über seine ID eingeordnet, nie über das Trägermaterial.
- Das eigene Inventar wird mit denselben Regeln geplant, aber nur auf den Slots 9–35. Der Plan prüft, dass die Gesamtmenge je Item erhalten bleibt; bei Abweichung wird abgebrochen und nichts geschrieben. „Bereits sortiert“ verbraucht keine Nutzung und startet keinen Cooldown.
- Im Luft-Klick-Modus wird das Event nach erkanntem Auslöser abgebrochen (kein Platzieren, kein Essen). Rechtsklick-Konflikt: `right_click_air` kollidiert mit Items, die ebenfalls auf Rechtsklick reagieren (Magnet-Umschalter, Timber, VeinMiner, BigMining); der Default `shift_right_click_air` vermeidet das.
- Beispiel: [`CONTAINER_SORT_CONFIG_EXAMPLE.yml`](../../src/main/resources/examples/CONTAINER_SORT_CONFIG_EXAMPLE.yml) (`test_container_sort_category`).
