# area_harvest

Erntet beim Rechtsklick mit einem einzelnen Werkzeug in der Haupthand vollständig ausgewachsene Vanilla-Pflanzen auf derselben Y-Ebene. Standard: 3×3, Weizen, Karotten, Kartoffeln und Rote Bete. Unreife oder geschützte Pflanzen werden übersprungen. Der Klick muss eine gelistete Pflanze treffen; auch eine unreife Mittelpflanze darf die reifen Nachbarn auswählen. Kein Klick auf Ackerland, keine vertikale Suche, kein Nachladen von Chunks.

## Vorhandene Bausteine und Zuständigkeit

Nexo besitzt bereits [`harvesting`](https://docs.nexomc.com/mechanics/all-mechanics#harvesting). Die hier eingebundene Version **1.22.0-dev.7** wurde direkt im Dependency-JAR geprüft (`HarvestingMechanicListener`, `javap -c -p`): Rechtsklick, Radius/Höhe, `Ageable`-Reife, ProtectionLib-Break/Buildprüfung, direktes Zurücksetzen auf Alter 0, eigener Drop-/Inventarpfad und Timer vor der Flächenverarbeitung. Dieser Pfad bietet nicht den gemeinsamen, bestätigten Ernteabschluss des Addons. Aussagen beziehen sich auf diese Version, nicht auf künftige Nexo-Versionen.

`area_harvest` erweitert deshalb die Addon-Pipeline. Wiederverwendet werden `EquipmentConditions`/`EquipmentSetEvaluator`, `MechanicLimits`, `ProtectionLib.canBreak`, native Werkzeug-Drops (`Block.getDrops(tool, player)`), `DropFilter.route` und die aus Telekinese extrahierte gemeinsame `Telekinesis.deliverDrops`-Verteilung. `area_mining` liefert das Vorbild für Einzelereignisse und erfolgreichen Verschleiß, wird aber nicht selbst gestartet: seine Geometrie und sein verzögerter Zusatzabbau passen nicht zum Ernteabschluss. `growth` verändert Reifestufen und wird ebenfalls nicht für Ernten verwendet.

**Nie `Mechanics.harvesting` und `Mechanics.area_harvest` am selben Item konfigurieren.** Der Loader verweigert in diesem Fall `area_harvest` mit Warnung; Nexo bleibt zuständig. Ebenso werden `growth`, `block_transform`, `block_state` und `temporary_blocks` wegen gemeinsamer Rechtsklickzuständigkeit abgelehnt. Die Definitionen werden nicht automatisch verändert. Für die Erntesichel Nexos `harvesting` entfernen. Auch andere Rechtsklickfähigkeiten sollten ein eigenes Item erhalten.

## Konfiguration

Siehe [vollständiges Erntesichel-Beispiel](../../src/main/resources/examples/AREA_HARVEST_CONFIG_EXAMPLE.yml).

| Schlüssel | Standard | Bedeutung |
|---|---|---|
| `slot` | `mainhand` | `mainhand` oder `any`; Aktivierung erfolgt ausschließlich aus der Haupthand |
| `radius` | `1` | 0–4; horizontales Quadrat mit Seitenlänge `2 * radius + 1`, höchstens 9×9 |
| `max_blocks` | gesamte Fläche | Erfolgslimit inkl. Mittelpunkt; 1 bis Flächengröße, höchstens 81 |
| `crops` | vier Standardpflanzen | Nicht leere Liste mit Vanilla-Materialnamen und `Ageable`-Blockdaten; Tippfehler verweigern die Mechanic |
| `consume_durability` | `true` | Ein nativer Schadensversuch pro erfolgreicher Ernte; Unbreaking, Unbreakable und `PlayerItemDamageEvent` gelten |
| `cooldown` | `0` | Ganze Sekunden, 0–86400; pro Spieler/Item-ID, persistent |
| `uses`, `worlds`, `requires` | keine | Gemeinsame Nutzungskosten, Welt- und Jobvoraussetzungen |
| `conditions.sets` | keine | Gemeinsame Setbedingungen, AND-Verknüpfung |

Reife ist immer `age == maximumAge`, auch bei Roter Bete mit Maximum 3. Materialien ohne Altersstufen werden beim Laden abgelehnt. Nexo-Träger und temporäre Blöcke werden nie geerntet. Stängel und mehrteilige Pflanzen sind nicht als fertige Frucht zu interpretieren; Zuckerrohr, Kakteen und eigene Nexo-Früchte benötigen einen gesonderten Ernteadapter.

## Ablauf, Drops und Kosten

1. Haupt-/Nebenhand-Dopplung und erneute Eventzustellung werden ignoriert. Der Klick wird an der finalen Interaktionsgrenze (`MONITOR`, wie `block_state`) übernommen; andere MONITOR-Listener müssen Bukkits Nur-Lesen-Vertrag einhalten. Bereits verweigerte Interaktionen aktivieren nichts.
2. Positionen werden vom Mittelpunkt nach außen betrachtet. Vor jedem Blockzugriff müssen Chunk und aktuelle Folia-Region verfügbar/eigen sein. Andere Regionen werden übersprungen.
3. Jede reife Pflanze erhält nach Schutzprüfung genau einen `HarvestContext.BreakAttempt`, eine Unterklasse von `BlockBreakEvent` mit dessen normaler Handlerliste. Nach vollständiger Eventzustellung werden Abbruch, Pflanze, Werkzeugbindung, Voraussetzungen und Schutz erneut geprüft. Fremde Änderungen gelten nicht als eigene Ernte.
4. Ausgereifte Drops werden genau einmal mit Werkzeug und Spieler ermittelt. Fortune/Silk Touch folgen den nativen Loot-Tabellen der jeweiligen Pflanze. `setDropItems(false)` unterdrückt die Ermittlung vollständig. Keine zusätzliche `breakNaturally`- oder `Player.breakBlock`-Ausführung. Anschließend wird die Pflanze entfernt und die Entfernung bestätigt.
5. Erst nach Erfolg werden `uses` und Haltbarkeit belastet und der Cooldown gesetzt. **Eine Nutzung pro Pflanze**, nicht pro Klick. Abbruch, Schutzverweigerung und Unreife kosten nichts. Letzte Nutzung und Werkzeugbruch beenden die Fläche sofort; das zerstörte Werkzeug wird nicht zurückgeschrieben. Stapel mit mehr als einem Werkzeug werden nicht aktiviert. Eine ausgeschöpfte `keep`-Nutzung kann nicht ernten.
6. Genau ein nicht abbrechbares `AreaHarvestEvent` je eigener erfolgreicher Ernte liefert den gemeinsamen `HarvestContext`, bevor Drops verteilt werden. Danach gehen erlaubte Telekinese-Drops ins Inventar. Abgewiesene Items und jede Restmenge fallen am ursprünglichen Block; auch ein volles Inventar verliert nichts. Ohne Telekinese fallen alle Drops dort. Im Abbauereignis gesetzte Erfahrung wird einmal erzeugt; die vier Standardpflanzen haben keinen nativen Block-XP-Drop.

## Jobs, Quests und Ladungen

`BreakAttempt` ist ausschließlich die abbrechbare Schutz-/Vorprüfungsphase. `successful()` wird erst nach eigener bestätigter Entfernung wahr. Die Addon-Ladungsmechanic `charged_ability` erfasst diese Bestätigung und zählt jeden Versuch höchstens einmal; auch eine direkte spätere Neubepflanzung verfälscht den Erfolg nicht. Ihre bisherigen Ausrüstungs-/Setprüfungen beim verzögerten Abschluss bleiben erhalten: ein inzwischen abgelegtes oder zerbrochenes Ladungsitem ist keine aktive Quelle.

Neue Jobs-/Questadapter sollen `BreakAttempt` aus ihren generischen `BlockBreakEvent`-Zählern ausschließen und ausschließlich **ein** `AreaHarvestEvent` pro `context.id()` verbuchen. Das Addon vergibt keine zusätzlichen direkten Job-/Questbelohnungen und sendet keinen zweiten BlockBreakEvent. Vorhandene JobBoost-/JobTrigger-Hooks bleiben beim JobSystem.

**Integrationsgrenze:** Fremde Plugins können normale `BlockBreakEvent`s bereits vor dem tatsächlichen Abbau zählen oder belohnen. Das Addon kann fremde Buchungen nicht zurückrollen. Solche Plugins müssen den Versuchstyp erkennen oder auf das bestätigte Ereignis adaptiert werden; ungeprüfte Kompatibilität mit Jobs-/Questplugins wird nicht zugesichert. Nur auf `AreaHarvestEvent` basierende Adapter garantieren auch bei späteren Abbrüchen und fremden Blockänderungen ausschließlich erfolgreiche Ernten. Native `BlockDropItemEvent`-/Nexo-Custom-Block-Dropmodifikatoren werden durch diese manuelle Zusatzblockpipeline nicht aufgerufen. BetterMine-Bonusdrops und direkte Fremdplugin-Drops im Vorereignis gehören nicht zur einmaligen Loot-Ermittlung.

Im lokalen Integrationsquelltext geprüft: `jobs-system/FarmerListener` und `quest-pass/BlockBreakListener` zählen bei MONITOR mit `ignoreCancelled=true`, dennoch vor der bestätigten Entfernung. `jobs-system/BlockPerkListener` kann bereits im Vorereignis eigene Bonusdrops erzeugen. `daily-quests/PlayerEvents` zählt im normalen BlockBreak-Listener sogar ohne Abbruchprüfung. Diese Projekte wurden nicht verändert; ihre bisherigen Listener sind noch keine bestätigten `AreaHarvestEvent`-Adapter. Vor Freigabe im vollständigen Stack müssen deren Versuchs-/Erfolgswege entsprechend getrennt und getestet werden. Im benachbarten `custom-item-mechanics` ist Crop Harvest lediglich als Ideenkommentar verzeichnet, kein wiederverwendbarer Erntepfad.

Rekursive Ernteaufrufe innerhalb des Ablaufs werden pro Thread blockiert. BigMining, VeinMiner, Timber und AreaMining ignorieren Ernteversuche ausdrücklich; Telekinese legt dafür keine zweite ausstehende Gutschrift an.

## auto_replant und Erntekontext

[`auto_replant`](auto_replant.md) verwendet diesen Kontext jetzt für bestätigte Flächen- und native Einzelernte. Siehe das [kombinierte Erntesichel-Beispiel](../../src/main/resources/examples/AUTO_REPLANT_CONFIG_EXAMPLE.yml). `area_harvest` selbst erzeugt weiterhin kein kostenloses Saatgut und pflanzt ohne diese zusätzliche Mechanic nicht nach.

`HarvestContext` enthält eine eindeutige Ernte-ID, den ursprünglichen reifen `BlockState`, eine Kopie des Werkzeugs und Kopien der einmal berechneten Drops. Reservierungen werden atomar aus **derselben Dropmenge** entnommen, ohne zweite Loot-Berechnung. Reichen die Drops nicht, wird nichts reserviert. Item-Metadaten werden nicht in Vanilla-Saatgut umgewandelt. Der `auto_replant`-Listener reserviert genau eine metadatentreue Einheit nach seiner typisierten Saatgutzuordnung; die bestehende öffentliche `reserve(Material, amount)`-API bleibt erhalten.

Erst nach eigener Pflanz-/Buildschutzprüfung, Prüfung der ursprünglichen Position und ggf. abbrechbarem Pflanzereignis pflanzen. Bei gescheitertem Pflanzen die reservierte Menge mit `context.release(seed)` zurückgeben. Nach dem synchronen Ernteereignis ist der Kontext versiegelt; spätere Reservierungen und doppelte Auslieferung werden abgelehnt. `area_harvest` selbst pflanzt nicht zurück und erzeugt kein kostenloses Saatgut.

- **Aussaat per Rechtsklick:** Zusammen mit [Area Plant](area_plant.md) am selben Item erlaubt: Klick auf eine Pflanze (Block aus `area_harvest.crops`) = Ernte, Klick auf freien Boden = Pflanzen. Nie beides bei einem Klick.
