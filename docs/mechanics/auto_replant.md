# auto_replant

Pflanzt nach einer bestätigten reifen Ernte genau eine junge Pflanze an derselben Position. Ein passendes Saatgut wird zuerst aus den endgültigen Erntedrops reserviert; optional folgt das Hauptinventar einschließlich Hotbar. Ohne Saatgut bleibt die erfolgreich geerntete Stelle leer. Abgebrochene Ernten lösen weder Pflanzen noch Saatgutverbrauch aus.

## Bereits vorhandene Funktionen und Wiederverwendung

Nexos [`harvesting`](https://docs.nexomc.com/mechanics/all-mechanics#harvesting) setzt Pflanzen bereits direkt auf Alter 0 zurück. Der in NexoAddon eingebundene Stand 1.22.0-dev.7 verwendet dafür seinen eigenen Ernte-/Drop-/Timerpfad; er ist kein Saatgutadapter für den bestätigten Addon-Kontext. Auch im benachbarten `custom-item-mechanics` war Crop Harvest nur als Idee verzeichnet. Das Addon hatte bisher `HarvestContext.reserve/release`, aber keinen vollständigen Pflanzablauf.

Die neue Mechanic verwendet diesen Kontext weiter, erweitert ihn um metadatentreue Einzelreservierungen und nutzt den vorhandenen `InventoryTransformMechanic.ItemRef`-Datentyp, `EquipmentConditions`, `EquipmentSetEvaluator`, `MechanicLimits`, die Schutzbibliothek und `PlacementSupport` für Vanilla-/Regionsprüfung. Der allgemeine Placement-Helper für volle Baublöcke eignet sich wegen seiner absichtlich ausgeschlossenen Wachstumsblöcke nicht direkt zum Pflanzen. Hier werden deshalb gezielt Boden, leere Position und Pflanzereignisse geprüft. Die Telekinese-Verteilung wird weiterverwendet.

**Nicht mit `Mechanics.harvesting` am selben Item kombinieren.** Der Loader verweigert dann `auto_replant` mit Warnung, Nexo bleibt zuständig. Nexos `harvesting` entfernen, um die Addon-Kombination zu verwenden. Ein eigener Nexo-Farming-/Custom-Block-Pflanzpfad wird nicht parallel gestartet.

## Konfiguration

[Kombiniertes Erntesichel-Beispiel](../../src/main/resources/examples/AUTO_REPLANT_CONFIG_EXAMPLE.yml) für Weizen, Karotten, Kartoffeln und Rote Bete. Für ausschließlich normale Einzelernte den Abschnitt `area_harvest` weglassen; `auto_replant` benötigt ihn nicht.

| Schlüssel | Standard | Bedeutung |
|---|---|---|
| `slot` | `mainhand` | `mainhand` oder `any`; Quelle ist immer das bei der Ernte verwendete Haupthand-Werkzeug |
| `crops` | vier Standardzuordnungen | Nicht leere Zuordnung von Vanilla-Pflanzenblöcken zu typisierten Saatgut-Items |
| `inventory_fallback` | `false` | Erst nach fehlendem passenden Drop-Saatgut Slots 0–35 prüfen; keine Nebenhand, Rüstung oder Cursor |
| `worlds`, `requires` | keine | Gemeinsame Welt-/Jobvoraussetzungen |
| `conditions.sets` | keine | Gemeinsame Setvoraussetzungen |

Es gibt keine zusätzlichen Nutzungskosten, Haltbarkeitsschäden oder Cooldowns für das Nachpflanzen. `uses` wird in diesem Abschnitt abgelehnt. Die Ernte behält ihre eigenen Kosten; beim Nachpflanzen ist genau ein Saatgut der Preis.

Unterstützt sind ausschließlich einteilige Vanilla-Pflanzen: `WHEAT`, `CARROTS`, `POTATOES`, `BEETROOTS` auf `FARMLAND`, optional `NETHER_WART` auf `SOUL_SAND`. Mehrteilige Pflanzen, Stängel, Kakteen, Zuckerrohr, Kakao, Beeren und Nexo-Custom-Pflanzen sind in dieser Version nicht unterstützt. Diese Ziele werden als Konfigurationsfehler abgelehnt. Keine Trägermaterial-Interpretation von Custom-Blöcken. Die ursprünglichen Blockdaten werden kopiert und ausschließlich das Alter auf 0 gesetzt.

Ein konfigurierter `crops`-Abschnitt ersetzt die vier Standardzuordnungen vollständig. Für Netherwarzen beispielsweise `minecraft:NETHER_WART: minecraft:NETHER_WART` ergänzen.

## Eindeutige Item-Zuordnung

```yaml
auto_replant:
  inventory_fallback: true
  crops:
    minecraft:WHEAT: minecraft:WHEAT_SEEDS
    minecraft:CARROTS: nexo:magische_karotte
```

Materialnamen ohne Präfix sowie `minecraft:`/`mc:` bedeuten Vanilla. **Nexo-Saatgut muss immer `nexo:<exakte ID>` verwenden.** IDs sind case-sensitive und werden beim Laden gegen Nexo geprüft. Ein unpräfixierter unbekannter Name wird nicht still als Nexo-ID interpretiert. Custom-Pflanzen-IDs links sind nicht unterstützt.

Vanilla-Saatgut darf weder Nexo-ID noch eigene Item-Metadaten tragen. Damit werden benannte, PDC-markierte oder andere Custom-Items mit gleichem Basismaterial nicht versehentlich verbraucht. Ein explizites Nexo-Saatgut passt ausschließlich auf seine Nexo-ID; seine Metadaten bleiben bei Reservierung und Rückgabe erhalten. Die Zuordnung definiert die Ressource bewusst: ein Nexo-Saatgut darf für eine unterstützte Vanilla-Pflanze konfiguriert werden, ohne eine Custom-Pflanze zu erzeugen.

## Gemeinsamer bestätigter Ernteablauf

- `area_harvest`: Der bestehende, einmal berechnete Loot liegt im `HarvestContext`. Nach bestätigter Entfernung läuft genau ein `AreaHarvestEvent`, danach wird der Kontext versiegelt und der verbleibende Loot an Telekinese/Welt verteilt.
- Native Einzelernte: `SingleHarvestListener` merkt beim ursprünglichen `BlockBreakEvent` die reife Vanilla-Pflanze und das verwendete Werkzeug vor. Nach dem tatsächlichen Abbau übernimmt er bei `BlockDropItemEvent` an der finalen MONITOR-Grenze die bis HIGHEST veränderte Drop-Liste. Telekinese wartet auf diesen Abschluss. Es gibt keinen zweiten `BlockBreakEvent` und keinen zweiten Loot-Wurf.
- Die Einzelernte sendet dasselbe `AreaHarvestEvent` mit demselben Kontextvertrag. Der historische Eventname bleibt aus API-Kompatibilität erhalten; er bezeichnet nun beide Erntequellen. Native Item-Entities samt Position, Geschwindigkeit und Metadaten werden erhalten. Nach der Reservierung werden nur ihre Mengen reduziert/Entities aus der Liste entfernt; anschließend läuft die vorhandene Telekinese-Verteilung.
- Ohne natives Drop-Ereignis (z. B. `setDropItems(false)`) bestätigt der Folgetick konservativ nur eine noch leere, geladene/eigene Position. Der Kontext enthält keine Drops; optionales Inventar-Saatgut ist dann möglich. Bei inzwischen veränderter Position, veralteter Definition oder abgebrochenem Abbau wird nichts nachgepflanzt. Abgebrochene Drop-Ereignisse liefern ebenfalls kein Saatgut; die bereits erfolgreiche Ernte kann noch erlaubtes Inventar-Saatgut verwenden.

Die finale native Drop-Grenze setzt wie die vorhandenen Addon-Abschlusslistener voraus, dass andere MONITOR-Listener ihre Nur-Lesen-Rolle einhalten. Späte Änderungen entgegen diesem Vertrag und bereits separat gespawnte Bonusdrops liegen außerhalb des gemeinsamen Pools. Synthetische Zusatzabbauten anderer Mehrblockplugins ohne nativen `BlockDropItemEvent` sind kein zugesicherter Dropadapter; zugesichert sind die native Einzelernte und `area_harvest`.

## Saatguttransaktion und Pflanzschutz

1. Reife, unterstützte Originalpflanze, ursprüngliches Werkzeug, gemeinsame Slot-/Welt-/Job-/Setbedingungen prüfen. Eine durch diese Ernte zerbrochene oder verbrauchte Quelle darf ihre letzte erfolgreiche Ernte noch nachpflanzen. Ein ersetztes, anderes gehaltenes Werkzeug aktiviert das Nachpflanzen nicht; andere Setteile werden aktuell geprüft.
2. Geladenen/eigenen Chunk, Vanilla-Zuordnung, unverändert freie AIR-Position, passenden Boden und `ProtectionLib.canBuild` prüfen. Kein Nachladen fremder Chunks und kein Ersetzen einer zwischenzeitlich platzierten Pflanze/eines anderen Blocks.
3. `BlockCanBuildEvent` für die jungen Blockdaten zustellen; nach dem Event Position und Rechte erneut prüfen.
4. Genau eine passende Einheit aus dem Kontext reservieren, vor jeder Telekinese-/Inventar-/Bodengutschrift. Nur wenn kein passender Drop verfügbar ist, optional eine Inventarquelle auswählen. Beim Inventar bleiben Slot und Menge während aller Plugin-Callbacks unverändert vorgemerkt.
5. Junge Pflanze ohne Physik vorläufig setzen und `AutoReplantListener.ReplantPlaceEvent` zustellen. Diese Unterklasse verwendet die normale `BlockPlaceEvent`-Handlerliste. Abbruch und `canBuild=false` werden berücksichtigt. Danach Pflanze, Boden, Rechte, Voraussetzungen und Quelldefinition unmittelbar erneut prüfen.
6. Nur nach bestätigter eigener Pflanzung wird die vorgemerkte Inventarquelle um genau eins reduziert. Bei einer während der Callbacks veränderten Quelle abbrechen und sie unangetastet lassen. Bei Fehlschlag die unveränderte eigene Jungpflanze zurücknehmen und Drop-Saatgut vollständig in denselben Erntepool zurückgeben. Fremde Positions-/Bodenänderungen bleiben erhalten.

Eine Dropreservierung kann nur einmal zurückgegeben werden; veränderte, fremde oder bereits zurückgegebene Reservierungen werden abgelehnt. Nach Versiegelung ist keine weitere Reservierung/zweite Lieferung möglich. Fehlgeschlagenes Pflanzen versucht nicht zusätzlich eine zweite Saatgutquelle, sondern lässt die Ernte normal abschließen.

## Belohnungen, Ladungen und bekannte Integrationslücken

Das Nachpflanzen sendet weder ein weiteres Abbau- noch ein zweites Ernteereignis. Rekursive Ernten während des bestätigten Abschlusses sind gesperrt. Der Ladungslistener erkennt auch bestätigte native Ernten nach sofortiger Neubepflanzung und zählt die ursprüngliche Ernte genau einmal; ein Pflanzereignis fügt keine Ladung hinzu. Seine bisherigen Ausrüstungsvoraussetzungen beim verzögerten Abschluss gelten weiterhin.

**Die offenen externen Jobs-/Quest-Vorabzählungen sind nicht behoben.** `jobs-system/FarmerListener` und `quest-pass/BlockBreakListener` zählen im Abbau-MONITOR vor der bestätigten Entfernung; `daily-quests/PlayerEvents` zählt sogar ohne Abbruchprüfung. JobSystem-Perks und BetterMine können eigene Bonusdrops außerhalb des Pools erzeugen. Diese Projekte wurden nicht verändert. Externe Adapter müssen für die Flächenversuche deren Typ ausschließen und bestätigte Ernten ausschließlich einmal zählen; für native Einzelernte nicht gleichzeitig ursprüngliches `BlockBreakEvent` und `AreaHarvestEvent` buchen.

Normale BlockPlace-Listener sehen das Nachpflanzen und können eigene Markierungen oder Belohnungen vergeben. Das Addon erzeugt selbst keine zusätzlichen Erntebelohnungen und kann fremde Nebenwirkungen oder verfrühte Buchungen nicht zurückrollen. Auf dem Zielserver deshalb auch Platzierungs-Tracker, Pflanzquests, Schutzplugins, Custom-Durability und den Nexo-Farming-Stack gemeinsam prüfen.

- **Aussaat per Rechtsklick:** Zusammen mit [Area Plant](area_plant.md) am selben Item erlaubt: Klick auf eine Pflanze (Block aus `area_harvest.crops`) = Ernte, Klick auf freien Boden = Pflanzen. Nie beides bei einem Klick.
