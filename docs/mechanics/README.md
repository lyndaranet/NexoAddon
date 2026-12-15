# NexoAddon – Mechanics-Dokumentation

Übersicht über alle Mechaniken des NexoAddon-Plugins. Jede Mechanic wird in einer Nexo-Item-YAML
unter einem `Mechanics:`-Abschnitt pro Item-ID konfiguriert und beim Serverstart bzw. Reload von
`ItemConfigUtil.java` eingelesen. Jede Datei in diesem Ordner deckt genau eine Mechanic ab: was sie
tut, wann man sie einsetzt, welche Config-Keys es gibt und ein einsatzbereites YAML-Beispiel.

Neue Mechanic-Doku schreiben? Struktur und Tiefe orientieren sich an [`_TEMPLATE.md`](_TEMPLATE.md)
und [`timber.md`](timber.md) als Referenzbeispiel.

[Mob Capture](mob_capture.md): konfigurierbare Fangbälle, gemeinsames SQL-Journal, ME4-Zustand,
Netzwerkinventare und dokumentierte Crash-Recovery.

## Abbau & Ressourcen

Werkzeug-Mechaniken, die das Abbau-/Ernteverhalten erweitern.

| Mechanic | Beschreibung |
|---|---|
| [BigMining](bigmining.md) | Bricht beim Abbau zusätzlich alle Blöcke in einem Radius/Tiefe-Quader um den Ursprungsblock mit ab. |
| [VeinMiner](veinminer.md) | Bricht die gesamte zusammenhängende "Ader" gleichartiger Blöcke auf einmal ab. |
| [Timber](timber.md) | Fällt beim Abbau eines Baumstamms den ganzen Baum auf einmal. |
| [BedrockBreak](bedrockbreak.md) | Erlaubt das Abbauen von Bedrock mit konfigurierbarer Abbauzeit (nur Welt "Plots"). |
| [SpawnerBreak](spawnerbreak.md) | Erlaubt das Abbauen von Monster-Spawnern mit konfigurierbarer Drop-Chance (nur Welt "Plots"). |
| [Telekinesis](telekinesis.md) | Abgebaute Blöcke wandern direkt ins Inventar statt zu droppen. |
| [Crafting Protection](crafting_protection.md) | Schützt Nexo-Items vor versehentlichem Verbrauch als Vanilla-Craftingzutat; explizite Nexo-Zutaten bleiben erlaubt. |
| [Area Harvest](area_harvest.md) | Erntet reife Pflanzen auf einer begrenzten horizontalen Fläche mit Einzelprüfungen, Telekinese und bestätigtem Erntekontext. |
| [Auto Replant](auto_replant.md) | Pflanzt nach bestätigter Flächen- oder Einzelernte mit genau einem Saatgut aus Drops oder optional dem Hauptinventar nach. |
| [SandSmelt](sandsmelt.md) | Baut Sand-Blöcke ab und droppt direkt Glas statt Sand. |
| [GlassBreaker](glassbreaker.md) | Baut Glasblöcke sofort ab, ganz ohne Abbauzeit. |
| [WideHoe](widehoe.md) | Pflügt beim Rechtsklick ein ganzes quadratisches Areal statt nur einem Block. |
| [BetterMine](better_mine.md) | Schnelleres Abbauen (Haste) und Chance auf Bonus-Drops, je mit eigener Blockliste. |

## Custom-Block & Furniture Verhalten

Wirken auf den Nexo-Block/das Furniture selbst (Note-, String-, Chorus-Block oder Furniture), nicht
auf ein Werkzeug.

| Mechanic | Beschreibung |
|---|---|
| [MiningTools](miningtools.md) | Beschränkt einen Custom Block darauf, nur mit bestimmten Werkzeugen abbaubar zu sein. |
| [DropExperience](dropexperience.md) | Lässt einen Custom Block beim Abbau zusätzlich Erfahrung droppen. |
| [Infested](infested.md) | Spawnt beim Abbau Vanilla-Mobs und/oder MythicMobs, ähnlich Vanilla "Infested Stone". |
| [Decay](decay.md) | Lässt einen Custom Block nach einer Wartezeit verfallen, wenn er nicht mit einem Basis-Material verbunden ist. |
| [Shiftblock](shiftblock.md) | Tauscht einen Block/Furniture per Platzieren/Interagieren/Abbauen temporär oder dauerhaft gegen eine andere Nexo-ID aus. |
| [Signal](signal.md) | Kabelloses, redstone-artiges Signalsystem zwischen Furniture-Objekten (Sender/Empfänger auf einem Kanal). |
| [Remember](remember.md) | Merkt sich Name/Lore des platzierten Items an einem Furniture und gibt sie beim Abbauen zurück. |
| [Stackable](stackable.md) | Baut einen String-Block/ein Furniture per Rechtsklick schrittweise zur nächsten Stufe aus. |
| [Unstackable](unstackable.md) | Gegenstück zu Stackable: baut eine Stufe zurück und gibt ein Item dafür zurück. |
| [InventoryType](inventorytype.md) | Öffnet per Rechtsklick ein virtuelles Inventar eines bestimmten Typs (Werkbank, Amboss, Endertruhe, ...). |

## Item-Ökonomie & Komfort

Utility-Mechaniken, die den Umgang mit einzelnen Items komfortabler machen.

| Mechanic | Beschreibung |
|---|---|
| [Repair](repair.md) | Repariert ein Item, wenn ein Reparatur-Item per Linksklick darauf abgelegt wird. |
| [Mob Pull](mob_pull.md) | Zieht per Rechtsklick genau einen anvisierten Mob heran; mit begrenztem Impuls und Schutzprüfung über den Zugweg. |
| [Infinite](infinite.md) | Raketen, Wasserhahn, Knochenmehl, Nahrung/Getränke und Würfe beliebig oft, mit Cooldown und optionalen Nutzungen. |
| [Container Sort](container_sort.md) | Sortiert Truhen, Doppelkisten und Fässer sowie das eigene Inventar (Slots 9–35) nach Typ, Menge oder Kategorie unter Beachtung der Containerrechte. |
| [Item-Kategorien](item_categories.md) | Gemeinsames Register `categories.yml`, das Items (Vanilla und Nexo) Kategorien zuordnet; Grundlage für `container_sort: category`. |
| [Item Storage](item_storage.md) | Item mit eigenem Inventar im PDC (Beutel/Rucksack), dupe-sicher, mit Filter; vom Magneten befüllbar. |
| [Biome Locator](biome_locator.md) | Sucht ein gewähltes Biom oder scannt alle Biome im Umkreis, budgetiert pro Tick und ohne Chunks zu laden. |
| [Furniture Ability Trigger](furniture_ability_trigger.md) | Ein Nexo-Furniture löst bei Klick einen Strahl aus (Cooldown je Spieler und Instanz, Obergrenzen für Reichweite/Partikel). |
| [Material Counter](material_counter.md) | Zeigt Materialmengen im konfigurierten Inventarbereich an; festes Vanilla-/Nexo-Ziel oder aktuelles Haupthandmaterial. |
| [Charged Ability](charged_ability.md) | Lädt eine Fähigkeit durch gültigen Abbau/Treffer/Schaden auf und löst bestätigte Buffs mit persistentem Spieler-Cooldown aus. |
| [Low Health Trigger](low_health_trigger.md) | Einmalige Aktion bei bestätigtem Lebensverlust über die Schwelle, mit persistenter Erholungssperre und Cooldown. |
| [Hit Combo](hit_combo.md) | Zählt bestätigte Treffer je Ziel und Fähigkeit; Jägerbogen mit Abschussbindung, negativen Zieleffekten und persistentem Cooldown. |
| [Reactive Effect](reactive_effect.md) | Belegt nach bestätigtem Gesundheitsverlust den gültigen Angreifer mit einem Effekt; Schutzprüfung und persistenter Cooldown je Fähigkeits-ID. |
| [Retaliation Pulse](retaliation_pulse.md) | Verteilt nach bestätigtem Gesundheitsverlust negative Trankeffekte an nahe feindliche Ziele (Radius, Zielgrenze, Sichtkontakt, Chance, persistenter Cooldown je Fähigkeits-ID). |
| [Projectile Reflect](projectile_reflect.md) | Kurzes Schild-Parierfenster für einen frontalen Vanilla-Pfeil; kontrollierter Rückflug mit erneuter Schutzprüfung und persistentem Erfolgscooldown. |
| [Combat Recovery](combat_recovery.md) | Heilt nach bestätigtem Kampf schrittweise mit Wartezeit, endlichem Heilbudget und Laufzeit; neuer Schaden unterbricht die Erholung. |
| [Hunger Efficiency](hunger_efficiency.md) | Reduziert den Erschöpfungszuwachs prozentual, global und je Ursache (z. B. Sprinten, Sprintspringen); füllt Nahrung und Sättigung nie auf. |
| [Mob Ward](mob_ward.md) | Schützt den Träger vor ausgewählten Mobs (Phantome spawnen nicht, kein Anvisieren, kein Schaden). |
| [Bonus Loot](bonus_loot.md) | Chance auf Zusatz-Items aus einem gewichteten Pool beim Abbau gelisteter Blöcke, mit Minutenlimit und Ausschluss platzierter Blöcke. |
| [Food Regen](food_regen.md) | Füllt in festen Intervallen Hunger (und optional Sättigung) auf, bis zu einem einstellbaren Food-Level, auf Wunsch mit Kampfpause. |
| [Periodic Boon](periodic_boon.md) | Gibt in festen Abständen zufällige positive Effekte aus einem gewichteten Pool, solange Slot- und Set-Bedingungen erfüllt sind. |
| [Fishing Boost](fishing_boost.md) | Verkürzt die Wartezeit bis zum Anbiss, solange das Item im konfigurierten Slot liegt; Lure bleibt erhalten. |
| [Air Supply](air_supply.md) | Vergrößert die maximale Atemluft in Ticks (Kapazität, nicht Verbrauch); stärkste Quelle gewinnt, Anlegen unter Wasser erzeugt keine Luft, kein Ersticken-Schutz. |
| [Absorption Shield](absorption_shield.md) | Endlicher Schutz mit eigenen Restmengen, nicht additiven Quellen und gemessenem Erfolg; auch als Charged-Ability-Aktion. |
| [Block Locator](block_locator.md) | Sucht per Rechtsklick budgetiert nach dem nächsten Vanilla- oder exakten Nexo-Zielblock in geladenen Chunks. |
| [Block State](block_state.md) | Dreht Facing, wechselt Achsen oder schaltet Openable-Zustände an erlaubten Vanilla-Blöcken; Türen werden als Paar geprüft. |
| [Temporary Blocks](temporary_blocks.md) | Ersetzt Vanilla-Blöcke oder setzt Plattformen/Linien auf Zeit, mit persistierter Wiederherstellung und Ressourcensperre. |
| [Enchantify](enchantify.md) | Überträgt fest konfigurierte Verzauberungen auf ein anderes Item. |
| [BottledExp](bottledexp.md) | Wandelt Spieler-Erfahrung per Klick in Erfahrungsflaschen um. |
| [AutoCatch](autocatch.md) | Automatisiert das Angeln (Anschlag bei Biss, optional automatisches Neuauswerfen). |
| [UniqueId](uniqueid.md) | Vergibt jedem Item-Exemplar eine eigene, dauerhafte UUID. |
| [Kill Message](kill_message.md) | Ersetzt die Todesnachricht durch einen eigenen Text bei Kills mit diesem Item. |
| [InfiniteBucket](infinite_bucket.md) | Eimer platziert Flüssigkeit, ohne verbraucht zu werden. |
| [InfiniteFood](infinite_food.md) | Lebensmittel wird gegessen, ohne aus dem Inventar zu verschwinden. |
| [InfiniteShears](infinite_shears.md) | Verhindert Haltbarkeitsverlust einer Schere. |
| [InfiniteFluidBucket](infinite_fluid_bucket.md) | Ein Eimer-Item, das per Rechtsklick zwischen Wasser-/Lava-Modus umschaltet. |

## Partikel & Ambiente

Drei ähnlich benannte, aber unterschiedliche Mechaniken – Abgrenzung siehe jeweilige Doku.

| Mechanic | Beschreibung |
|---|---|
| [Aura](aura.md) | Item erzeugt permanent Partikel um den Spieler, solange gehalten/getragen. |
| [Block Aura](block_aura.md) | Platzierter Custom Block/Furniture erzeugt dauerhaft Partikel an seinem Standort. |
| [Particle Aura](particle_aura.md) | Mehrschichtige, animierte Partikel-Aura (mehrere unabhängige "Layer") für ein Item in einem Ausrüstungsslot. |

## Bewegung

| Mechanic | Beschreibung |
|---|---|
| [Dash](dash.md) | Einfacher Sprint-Dash per Rechtsklick mit Cooldown, Partikeln und Sound. |
| [Extra Jump](extra_jump.md) | Endliche Luftsprünge per Doppeldruck, Budget erst nach bestätigter Landung und ohne temporäre Flugrechte. |
| [Magnet](magnet.md) | Zieht lose Items automatisch zum Spieler oder legt sie mit `collect` direkt ins Inventar bzw. in einen Item-Speicher. |
| [Grappling Hook](grappling_hook.md) | Enterhaken zieht den Spieler mit Partikel-Seil zum anvisierten Block. |
| [Spiderman](spiderman.md) | Wandklettern per Schleichen + Netz-Schwung per Rechtsklick. |

> `Dash` (`Mechanics.dash.power`) und die MMO-Fähigkeit `Dash Ability` (`Mechanics.dash.mode`, siehe
> unten) teilen sich denselben YAML-Abschnitt `Mechanics.dash`, schließen sich aber gegenseitig aus –
> nur eine der beiden kann pro Item aktiv sein.

## Kampf-Utility

Einfache, nicht Trigger-basierte Kampf-Ergänzungen.

| Mechanic | Beschreibung |
|---|---|
| [LifeSteal](lifesteal.md) | Heilt aus bestätigtem Gesundheitsverlust; alte Defaults bleiben erhalten, Chance/Cooldown, Zielregeln und gebundene Projektile sind optional. |
| [Piercing Strike](piercing_strike.md) | Holt einen Teil der gegnerischen Rüstungsabsorption zurück, optional mit verstärktem Krit; beides gedeckelt. |
| [On Hit](on_hit.md) | Verpasst dem Ziel bei Nahkampftreffern konfigurierte Statuseffekte. |
| [Damage Guard](damage_guard.md) | Reduziert oder fängt eingehenden Spielerschaden ab; optional mit festen Schutzfenstern, getrennten Auslöser-/Schutzarten, Setbedingungen und persistentem Cooldown. |
| [Effect Resistance](effect_resistance.md) | Verkürzt oder blockiert neue Potion-Anwendungen über ausgerüstete Items, mit gemeinsamen Setbedingungen und Schutz bestehender Effektquellen. |
| [Area Mining](area_mining.md) | Baut beim Abbau zusätzliche Blöcke in einer konfigurierten Form (Linie, Ader, Fläche) mit ab. |

## MMO-Ability-Baukasten

Gemeinsamer Fähigkeiten-Baukasten mit Trigger (z. B. `right_click`, `sneak`), Cooldown, Conditions
(Sneak/Health/Permission ...) und wiederverwendbaren Effect-/Partikel-/Sound-Bausteinen. Ideal für
Custom-Waffen und Skill-Items.

| Mechanic | Beschreibung |
|---|---|
| [Passive Effect](passive_effect.md) | Dauerhafte Potion-Effekte/Attribut-Boni, solange ein Item im Ausrüstungsslot getragen wird. |
| [Consumable](consumable.md) | Sofortheilung/-schaden, Effekte, Befehle und Nachrichten beim Essen oder Rechtsklick. |
| [Area Ability](area_ability.md) | Trifft alle Wesen in einem Radius mit Heilung, Schaden, Effekten, Launch und Kommandos. |
| [Teleport](teleport.md) | Teleportiert den Spieler (Blickrichtung, zum Ziel, aufwärts, zufällig) mit Feedback. |
| [Beam](beam.md) | Sofortiger, sichtbarer Partikelstrahl in Blickrichtung, optional durchdringend. |
| [Projectile](projectile.md) | Simuliertes Projektil mit Schwerkraft, Homing, Abprallen, Durchdringung und Explosion. |
| [Shape Wave](shape_wave.md) | Trifft alle Wesen in einer 3D-Form (Kegel, Zylinder, Keil, Nova, Fächer, Linie). |
| [Bow](bow.md) | Erweitert einen Bogen um passive Pfeil-Modifikationen und eine Shift-Rechtsklick-Spezialfähigkeit. |
| [Dash Ability](dash_ability.md) | Dash/Gleit-/Flug-/Blink-Modus mit Phasen-Effekten, Invincibility-Fenster und Einschlag. |
| [Block Trigger Launch](block_trigger_launch.md) | Aktivierter Zeit-Buff: jeder Schritt auf einen konfigurierten Block löst einen Launch aus. |
| [Wither Skull](witherskull.md) | Schießt per Trigger einen (optional aufgeladenen) Witherkopf in Blickrichtung, mit Cooldown. |
| [Thor](thor.md) | Schlägt per Trigger einen oder mehrere Blitze an der anvisierten Stelle ein, mit Streuung und Cooldown. |
| [Block Transform](block_transform.md) | Wandelt per Rechtsklick Blöcke anhand einer from→to-Liste um (Vanilla/Nexo, Radius, Flüssigkeiten). |
| [Inventory Transform](inventory_transform.md) | Wandelt per Rechtsklick Zutaten im Inventar nach Rezepten um (z. B. 9 Kohle zu Kohleblock), atomar mit Platzprüfung, Vanilla/Nexo-ID, Cooldown und `uses`. |
| [Durability Regen](durability_regen.md) | Repariert passiv im Takt Haltbarkeit an Werkzeugen in Haupt-/Nebenhand, solange das Item im Slot liegt. |
| [Event Trigger](event_trigger.md) | Kill-Belohnungen, Reaktionen auf eingehenden Schaden und bedingter Schadensmultiplikator (Tag/Nacht, Mob, Biom). |
| [Totem](totem.md) | Fängt tödliche Treffer ab, heilt auf `heal_to` und verbraucht eine Nutzung (mehrfach nutzbares Totem). |
| [Growth](growth.md) | Lässt per Rechtsklick auf einen Block Pflanzen im Radius wachsen (Gießkanne, Setzling-Axt) mit Chance, Stufen und Knochenmehl-Effekt. |
| [Mode Switch](mode_switch.md) | Schaltet per Klick zwischen Modi um, die jeweils feste Verzauberungen setzen (Behutsamkeit ↔ Glück). |
| [Job Boost](job_boost.md) | Erhöht XP, Job-Geld und Perk-Chance des Lyndara-JobSystems, solange das Item im Slot liegt (Soft-Dependency, Stacking `highest`/`sum`, `min_level`). |
| [Job Trigger](job_trigger.md) | Befehle, Nachricht und Sound bei Level-Up, Prestige oder erledigtem Tagesauftrag des JobSystems, solange das Item im Slot liegt. |
| [Portable Inventory](portable_inventory.md) | Öffnet per Rechtsklick mit dem Item ein Vanilla-Inventar (mobile Werkbank, Amboss, Endertruhe, ...), Variante von InventoryType zum Mitnehmen. |

---

**Alle 62 Mechaniken** dieses Ordners sind 1:1 aus den Loader-Methoden in
`src/main/java/zone/vao/nexoAddon/utils/ItemConfigUtil.java` sowie den zugehörigen Klassen in
`src/main/java/zone/vao/nexoAddon/items/mechanics/` dokumentiert – Config-Keys und Defaults sind
daher verbindlich. Bekannte Code-Eigenheiten (z. B. tote Config-Keys, nicht durchgesetzte Filter)
sind in den jeweiligen "Hinweise & Besonderheiten"-Abschnitten vermerkt, nicht verschwiegen.

## Ergänzungen: Kampf, Lava und Flüssigkeiten

| Mechanic | Beschreibung |
|---|---|
| [Bleeding](bleeding.md) | Bestätigte Blutung mit Auffrischung, festem Schadensbudget und Schutzprüfung pro Takt. |
| [Double Strike](double_strike.md) | Verzögerter Zusatztreffer mit gebundener Ausrüstung, Frame-Prüfung und Erfolgscooldown. |
| [Lava Walk](lava_walk.md) | Automatische Lava-Plattformen über die persistente temporary_blocks-Wiederherstellung. |
| [Special Sponge](special_sponge.md) | Begrenztes zusammenhängendes Aufsaugen mit Einzelrechten, Wasserlogging und Erfolgskosten. |
| [Infinite: Milch und TNT](infinite.md#milcheimer-und-tnt) | Native Milch und optional platzierbares TNT mit persistenter Herkunftssperre. |
| [Hit Combo: Nächster-Treffer-Bonus](hit_combo.md#nächster-treffer-bonus-action-next_hit) | `action.next_hit` verstärkt den nächsten bestätigten Treffer (Polarjäger), auch ohne Effekte. |
| [Magnet: XP-Orbs](magnet.md#erfahrung-xp-orbs-und-reiner-xp-magnet) | `experience`/`items`: zieht Erfahrungskugeln an, auch als reiner XP-Magnet. |

[Prüfbericht und verbleibende Integrationstests](combat_fluid_infinite_verification.md).

## Ergänzungen: Werkzeuge (Welle 2)

| Mechanic | Beschreibung |
|---|---|
| [Item Seal](item_seal.md) | Siegel per Cursor-Klick auf ein Ziel-Item: `break_guard` (Bruchschutz) und `soulbound` (Seelenbindung), erweiterbare Typen. |
| [Builder Wand](builder_wand.md) | Baumeisterstab: setzt per Rechtsklick Fläche, Linie oder Reihe des angeklickten Blocks aus dem Inventar, mit Vorschau und Undo. Baustein: [PlacementService](../placement_service.md). |
| [Random Place](random_place.md) | Bauwürfel: setzt einen zufälligen Block aus Hotbar, Inventarzeile oder fester Palette; nutzt den PlacementService. |
| [Area Plant](area_plant.md) | Aussaat-Handschuh/Setzlingsbeutel: pflanzt Saatgut im Quadrat um den Klickpunkt, mit Raster, Hacken und Kombination mit Area Harvest. |
| [Measure](measure.md) | Messstab: zwei Punkte, Maße und Volumen in der Actionbar, Partikelrahmen nur für den Spieler, optionale Blockzählung. Reines Anzeige-Werkzeug. |
