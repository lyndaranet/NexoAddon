# Infinite – Schema und Prüfbericht

Die gemeinsame Mechanic erhält das tatsächlich benutzte Nexo-Exemplar bei ausdrücklich unterstützten Spieleranwendungen. Config-Key: `Mechanics.infinite`. Die bisherigen Addon-Schlüssel `infinite_food` und `infinite_bucket` laden als Aliasse desselben Systems. Ihre alten Listener wurden entfernt.

## Untersuchte Grundlage und Fehler

Maven bindet **Nexo 1.22.0-dev.7** sowie **Paper API/NMS 26.1.2 build 59** ein. Untersucht wurden die tatsächlich eingebundenen lokalen JARs mit javap. Nexo-JAR SHA-256: `f6ef05d8ec261c42e90bdce43a7456d963e2d9370cae03c70e6ee8b060749db9`.

Nexos ComponentParser verarbeitet food, consumable, use_remainder und use_cooldown über native Komponenten. Infinite ruft diese Effekte nicht selbst erneut auf. Der Paper-Servercode liefert folgende konkrete Verträge:

| Befund | Konsequenz |
|---|---|
| LivingEntity.completeUsingItem installiert PlayerItemConsumeEvent.replacement als ganzen Handslot, nachdem native Effekte und Verbrauch gelaufen sind. UseRemainder kann zuvor bei verbleibender Stackmenge ein zusätzliches Restitem ins Inventar geben. | Ganzer Foodstack als Slot-Ersatz ist korrekt. Rest-Stacks über 1 werden ausdrücklich abgelehnt. |
| FireworkRocketItem verwendet getrennte Ereignisse für Elytra und Blockstart. Erst danach folgt Projectile.Delayed.attemptSpawn. | Native Verbrauchsschalter; auch den nachfolgenden ProjectileLaunchEvent-Abbruch vor Buchung prüfen. |
| CauldronInteractions liefert ein Ergebnis über PlayerBucketEmptyEvent; anschließend kann CauldronLevelChangeEvent abbrechen. | Kessel verwenden den nativen Eimeradapter. Dessen spätere Entscheidung wird mit ausgewertet. |
| SolidBucketItem platziert Pulverschnee über BlockPlaceEvent. | Kein pauschaler Eimerlistener für diesen Kontext; eigener begrenzter Abschluss. |
| BoneMealItem kann eine Einheit ohne sichtbares Wachstum verbrauchen. ItemStack.useOn stellt bei abgebrochenem Wachstum normalerweise den Verbrauch wieder her. | Erfolg anhand genau einer nativen Verbrauchseinheit am gebundenen Quellstack, nicht anhand sichtbaren Wachstums. |

Weitere durchsuchte Quellen: custom-item-mechanics, nexo-mechanics, SpawnElytra, flyfix, perk-system, jobs-system, inventory-watchdog, anti-bundle, quest-pass, PlotSquared und !nexo_files. jubi_scarab und jubi_cooked_meat in !nexo_files/items/sets/jubi_update.yml verwenden bereits infinite_food mit uses: -1 und nativen Food-/Consumable-Komponenten.

| Vorheriger Fehler | Behebung |
|---|---|
| InfiniteBucket las immer die Haupthand, setzte WATER/LAVA selbst und brach das Event ab. Wasserlogging, Dimensionseffekte und spätere Schutzentscheidungen wurden umgangen. | Event-Hand, natives Ergebnisitem und keine manuellen Blockwrites. Pulverschnee passend getrennt. |
| InfiniteFood buchte live bei HIGH vor späteren Abbrüchen; ausgeschöpfte Items wurden danach gewöhnlich verbraucht. | Frühe Ablehnung, Buchung auf Kopien, genau N akzeptierte Anwendungen mit anschließendem on_empty. |
| Food-Slotersatz plus zusätzliche native Schüsseln/Flaschen/Eimer bei Rest-Stacks. | Einzelmengen oder ausdrückliche Stack-Ablehnung; keine stillen Mengenänderungen. |
| Der alte InfiniteMechanicListener in custom-item-mechanics erriet Hände anhand von Ähnlichkeit und schrieb zwei Ticks später Items darüber. Sein „Elytra“-Listener hörte auf EntityShootBowEvent und konnte den gesamten Munitionstack zurückgeben. | InfiniteCompatibility deaktiviert genau diesen Listener, auch bei späterem Plugin-Enable. Andere Mechanics dieses Plugins bleiben aktiv. Die alte Factory darf Configs lesen, führt aber keine zweite Rückgabe mehr aus. |
| Spieler-Wurfereignis akzeptiert, nachfolgender Spawn abgebrochen. | Erst endgültige Spawnentscheidung bucht Nutzungen und Cooldown. |
| Kesselabbruch nach dem Eimerereignis; vor Dispatch kopierte Handtausch-Ergebnisstacks. | Nachfolgende Entscheidung mitprüfen und abgerechneten Stand in Swap-Ergebnisse übernehmen. |

jobs-system/SurvivalPerkListener verwendet für Raketen ebenfalls den nativen Verbrauchsschalter und ändert optional die Flugdauer. Infinite erstattet dazu nichts zusätzlich; eine akzeptierte Anwendung kostet auch bei aktivem Spar-Perk eine Nutzung. quest-pass zählt Eimerereignisse, ersetzt aber keine Items. PlotSquared entscheidet unter anderem in HIGHEST über Eimer und im PaperListener über Spielerprojektile; diese Ereignisse bleiben erhalten.

## Schema

Alle Optionen stehen unter Mechanics.infinite:

| Option | Standard | Bedeutung |
|---|---|---|
| enabled | true | false lädt dieses Profil nicht. |
| application | vom Material | rocket, bucket, bone_meal, consumable, thrown, placeable. Eigene native Consumables auf PAPER usw. benötigen ausdrücklich consumable. |
| cooldown | 0 | Sekunden oder z. B. 5s/2min; vorhandener Parser rundet auf ganze Sekunden. Pro Spieler/Nexo-ID. Native Komponenten-/Material-Cooldowns gelten zusätzlich. |
| allow_xp_bottle | false | EXPERIENCE_BOTTLE benötigt ausdrücklich true. |
| uses.max | kein Limit | Positive Ganzzahl; genau eine Nutzung pro akzeptierter Anwendung. |
| uses.on_empty | destroy | destroy: Exemplar entfernen; keep: mit null Nutzungen behalten und weitere Anwendungen ablehnen; consume: einzelne Einheit entfernen. |
| uses.lore | keine Zeile | MiniMessage mit {uses} und {max}; MechanicLimits. |
| worlds.allow / worlds.deny | leer | Listen; deny hat Vorrang. |
| requires | keine | Unveränderter MechanicLimits-Vertrag: job, min_level, min_prestige, optional message. Fehlende Jobdaten lehnen ab. |

Ohne uses bleibt der unterstützte Verbrauch unbegrenzt. Die Kurzform uses: -1 oder eine positive Ganzzahl bleibt gültig. 0, andere negative Werte, Bruchteile, fehlerhafte Listen und unbekannte Anwendungen werden mit Warnung abgelehnt. Ein ungültiges/deaktiviertes Profil ist **kein Infinite-Item** und schützt nicht vor normalem Verbrauch; Logwarnungen vor Freigabe beheben.

Vollständige Beispiele: [INFINITE_CONFIG_EXAMPLE.yml](../../src/main/resources/examples/INFINITE_CONFIG_EXAMPLE.yml). Positive/negative Staging-Items: [INFINITE_TESTSUITE_EXAMPLE.yml](../../src/main/resources/examples/INFINITE_TESTSUITE_EXAMPLE.yml).

## Eimer: Name und Lore nach dem Platzieren

Der native Pfad erhält das Exemplar serverseitig vollständig (`PlayerBucketEmptyEvent#setItemStack`, auch in Kesseln; Pulverschnee auf Blöcken über `BlockPlaceEvent`). Der Client sagt das Leeren des Eimers aber voraus. Ist der Slot auf dem Server danach unverändert, sendet Vanilla keine Korrektur, und der Spieler sieht einen leeren oder Standard-Eimer ohne Namen und Lore, obwohl das Item heil ist (Beobachtung auf Staging). Deshalb sendet `InfiniteSupport#resync` nach jeder angenommenen Eimer-Anwendung im nächsten Tick das Inventar neu (`Player#updateInventory`). Das Prinzip stammt aus BusyBee-Development/InfiniteBuckets; es wurde kein Code übernommen und kein eigener Platzierungspfad gebaut.

## Anwendungen und Stackvertrag

| Profil | Material/Kontext | Verbrauchspfad |
|---|---|---|
| rocket | FIREWORK_ROCKET: Elytra und Blockstart | PlayerElytraBoostEvent bzw. PlayerLaunchProjectileEvent, jeweils setShouldConsume(false). Flugzeit, Farben, Explosionen bleiben nativ. |
| bucket | WATER_BUCKET, LAVA_BUCKET; alle drei vollen Eimer in Kesseln | PlayerBucketEmptyEvent.setItemStack plus Inventar-Resync (siehe oben). Wasserlogging und Nether-Verdunsten bleiben nativ. |
| bucket | POWDER_SNOW_BUCKET auf Blöcken | Akzeptiertes BlockPlaceEvent plus exakt ein leerer Ergebniseimer; Abschluss unten; ebenfalls Resync. |
| bone_meal | BONE_MEAL auf Vanilla-Zielen | Genau eine native Anwendung, einschließlich Zufall und Wachstumsevents; Abschluss unten. |
| consumable | Nahrung, Milch, Honig, Suppen, Trinktränke und eigene native Consumables | PlayerItemConsumeEvent.setReplacement. Essdauer, Hunger, Sättigung, Effekte und can_always_eat entscheidet Vanilla/Nexo. |
| thrown | SNOWBALL, EGG, ENDER_PEARL, SPLASH_POTION, LINGERING_POTION, freigegebene EXPERIENCE_BOTTLE | PlayerLaunchProjectileEvent.setShouldConsume(false), danach endgültige Spawnprüfung. Der Wurf zählt, nicht der Treffer. |

Unbegrenzte Raketen, Knochenmehl, Würfe und Nahrung **ohne USE_REMAINDER** unterstützen größere vorhandene Stacks mit unveränderter Menge. Abgelehnt werden dagegen:

- Alle Items mit uses und Menge über 1: MechanicLimits führt einen gemeinsamen Stack-Zähler; individuelle Lebensdauern gestapelter Einheiten sind so nicht darstellbar.
- Volle Eimer über 1: ItemUtils.createFilledResult verbraucht eine Einheit und gibt ein Ergebnisitem; ein ganzer Stack als Ergebnis würde duplizieren.
- Consumables mit USE_REMAINDER und Menge über 1: zusätzliche native Behälter entstehen vor Installation des Ersatz-Slots. Das betrifft auch ein konfiguriertes Selbst-Remainder.

Bei Menge 1 ersetzt das tatsächliche abgerechnete Exemplar den nativen Rest. Auch bei letzter Nutzung entstehen keine zusätzlichen Behälter. Neue Beispiele verwenden Stacklimit 1.

## Abrechnung, Bindung und Schutz

Frühe Gates kontrollieren Welt, requires, Stack, Restnutzungen und Cooldown und reservieren die Anwendung gegen verschachtelte Events. Ablehnungen brechen den nativen Verbrauch ab. Meldungen verwenden Messages/Language und languages.sql; MechanicLimits behält zusätzlich die konfigurierbare Jobnachricht.

MONITOR stellt das Ergebnis bereit oder unterdrückt den Verbrauch. Die endgültige Buchung liest anschließend auch spätere Abbrüche: Spielerereignis, nachfolgenden Projektil-Spawn, gegebenenfalls Kesseländerung. Food/Eimer werden auf Kopien abgerechnet; Vanilla installiert sie nur bei akzeptierter Aktion. Raketen/Würfe behalten ihren nativen Quellstack; optionale Nutzungen werden danach an diesem Spiegel abgezogen. Dasselbe Event kann nicht doppelt buchen. Die letzte Aktion läuft einmal, danach kann kein Ersatzpfad das Item wiederbeleben.

Es wird nie ein frisches Nexo-Standarditem erzeugt. PDC, Komponenten, Exemplar-ID, Name, Lore, Modell, Verzauberungen und fremde Pluginzustände bleiben am Original beziehungsweise seiner vollständigen Kopie. Hände werden über Event-Hand oder nativen Spiegel unterschieden. Begrenzte verzögerte Wurf-Abrechnungen bekommen zusätzlich ein eigenes PDC-Bindungstoken. Ein Drop verwendet dessen endgültige Entscheidung und ausschließlich den gebundenen Drop beziehungsweise Rückgabe-Slot; kein Inventar-Fallback per Nexo-ID.

Vor Slotwechsel/Handtausch/Logout werden offene Vorgänge abgeschlossen. Swap-Ergebnisstacks übernehmen den abgeschlossenen Stand. Inventarklick/Drag während eines offenen Abschlusses werden für diesen Übergang abgebrochen; danach kann erneut geklickt werden.

Die Mechanic lässt Vanilla die Blöcke setzen, spawnt keine Projektile und wiederholt keine abgebrochenen Aktionen. Zusätzlich zu nativen Schutzentscheidungen verwendet sie BlockStateAccess.mayModify: gehärtete PlotSquared-/WorldGuard-/ProtectionLib-Provider-Abfragen einschließlich Straßen und fremder Plots. Knochenmehl prüft alle gemeldeten Änderungen in BlockFertilizeEvent/StructureGrowEvent; Wachstum über Schutzgrenzen wird abgelehnt. Projektile/Perlen bleiben im nativen Spawn-, Treffer- und Teleportvertrag.

### Der begrenzte verzögerte Erhaltungspfad

Knochenmehl, normale Pulverschneeplatzierung und TNT besitzen hier keinen direkten Ergebnisitem-Schalter. Der konkrete Klick und das Exemplar werden festgehalten. Nach Vanilla wird nur ein exakt passender Verbrauch verarbeitet:

- Knochenmehl: native USE_ITEM-Bestätigung über PlayerStatisticIncrementEvent für BONE_MEAL, derselbe rohe NMS-Quellstack im erfassten physischen Slot (auch bei Menge null) und exakt eine Einheit weniger. Eine beliebige leere Hand oder fremde Itementfernung genügt nicht. Gültige Versuche ohne sichtbares Wachstum zählen. Ein Abbruch nur der Statistikbuchung hebt die native Anwendung nicht auf.
- Pulverschnee: endgültig erlaubtes BlockPlaceEvent aus derselben Hand und ein einzelner leerer Standardeimer. Ein bloßer Klick oder ein fremdes Ersatzitem genügt nicht.

Abschluss im nächsten Entity-Tick oder vor einem weiteren relevanten Eingriff/Logout. Ein Drop während dieses engen Übergangs wird abgebrochen, damit Vanilla seinen bereits begonnenen Inventarsplit zurückrollt; danach schließt der vorhandene Auftrag ab. Tod verarbeitet ausschließlich einen bereits belegten Verbrauch und dessen gebundene Drops. Abweichende Quellen werden nicht durch andere Exemplare ersetzt. Kein globaler Inventarscan und keine pauschale Rückgabe nach jedem Rechtsklick.

## Grenzen und Kompatibilität

- **Armbrust ausdrücklich gesperrt:** PlayerReadyArrowEvent bietet Infinite-Raketen nicht als Munition an; EntityShootBowEvent verhindert auch bereits geladene Infinite-Raketen. Laden und Schießen werden nicht beide erstattet.
- **Entity-Eimer ausgeschlossen:** Fisch, Axolotl, Kaulquappe usw. benötigen einen eigenen Vertrag gegen Entity-Vervielfältigung.
- Eigene Consumables benötigen einen nativen Consume-Abschluss mit positiver Dauer. Instant-Komponenten mit Dauer null überspringen dieses Event und werden nicht als Infinite geladen. Die Addon-Mechanic consumable darf bei trigger: eat einmal normal mitlaufen; Instant-Rechtsklicktrigger werden als Konflikt abgelehnt. Infinite führt deren Effekte nicht zusätzlich aus.
- Components.fertilizer und Mechanics.growth werden nicht mit Infinite-Vanilla-Knochenmehl kombiniert.
- infinite_fluid_bucket bleibt ein veralteter separater Moduswechsel. Bei demselben Item hat das neue Infinite-Profil Vorrang; der alte Listener greift dann nicht. Sein alleinstehender synthetischer Flüssigkeitspfad wurde hier nicht umgebaut. infinite_shears bleibt separate Haltbarkeitslogik.
- Keine Rückgabe bei Crafting, Handel/Verkauf, Brennstoff, Lagern, Inventarverschiebungen, Drop/Tod ohne offenen belegten Auftrag, Spendern/Werfern oder Automation. Spätere Flüssigkeitsausbreitung bleibt Vanilla.
- Creative/Spectator erzeugen keine Rückerstattung und verbrauchen keine Infinite-Nutzungen. Cooldowns sind backendlokal im Speicher, bleiben beim Relog auf diesem Backend erhalten, werden bei Plugin-/Serverneustart aber nicht persistiert. Nutzungen bleiben im Item-PDC übertragbar.
- Fremdplugins, die nach dem Addon Ergebnisitems/Verbrauchsschalter überschreiben, sowie Inventaränderungen außerhalb normaler Spielerereignisse brauchen einen gemeinsamen Vertrag. Kein Such-/Reparaturscan kaschiert diese Konflikte. Hot-Unload und Folia-Mehrregionsfälle sind nicht durch den lokalen Probelauf belegt.

## Alte Configs

infinite_food und infinite_bucket laden mit Deprecation-Warnung. Priorität: infinite, danach infinite_bucket, danach infinite_food; genau ein Profil wird installiert. uses: N bedeutet jetzt genau N Anwendungen, danach destroy; früher gab es bei ausgeschöpftem Stand noch gewöhnlichen Verbrauch.

Vorhandene infinite_food_uses/infinite_bucket_uses werden lazy in MechanicLimits übernommen, ohne Auffüllen des Reststands. Erkannte alte Nutzungs-Lore wird zur Aktualisierung wiedergefunden. Fremdes PDC und Komponenten bleiben erhalten.

## Mögliche Erweiterungen (nicht gebaut)

| Anwendung | Hooks | Aufwand/fehlender Vertrag |
|---|---|---|
| Tierfütterung | PlayerInteractEntityEvent, EntityEnterLoveModeEvent, EntityBreedEvent | mittel bis hoch; Fütterung kann auch nur heilen, kein allgemeiner Verbrauchsnachweis. |
| Saatgut | BlockPlaceEvent, BlockMultiPlaceEvent, Interact | mittel; Schutz-/Pflanzentscheidung vorhanden, aber kein allgemeiner Verbrauchsschalter und weitere Entity-Verwendungen. |
| Farbstoffe | SheepDyeWoolEvent, weitere Interact-Pfade für Schilder/Blöcke | mittel bis hoch; mehrere Ergebnis- und Verbrauchsverträge. |

Keine dieser Erweiterungen erfüllt bereits allein durch Konfiguration denselben sicheren Vertrag.

## Verifikation

Infinite*Test verwendet echte Eventobjekte mit Mockito-Spielern/Stacks: Config, Gates, Reservierungen, späte Abbrüche, letzte Nutzungen, größere Stacks, PDC, Legacy-Zustand, Hände, Drops und Swap. Das sind **keine vollständigen Bukkit-Integrationen**. Die YAML-Beispielsuite wird durch den tatsächlichen Config-Loader geprüft.

[PaperInfiniteProbe](../../src/integration/java/zone/vao/nexoAddon/items/mechanics/PaperInfiniteProbe.java) läuft zusätzlich auf isoliertem echtem **Paper 26.1.2 build 59**: synthetischer ServerPlayer, echte ItemStacks, NMS-Verbrauch, natives Eventdispatch und kontrolliert abgearbeitete Abschlussqueue. Er prüft angenommene Aktionen statt allein unveränderter Mengen. **NexoAddon-/Nexo-Bootstrap, echte Clients, Jobdaten, Folia, PlotSquared und WorldGuard sind dadurch nicht als integriert getestet.**

Vorbereitung: [Prepare-PaperInfiniteProbe.ps1](../../scripts/Prepare-PaperInfiniteProbe.ps1), vollständiges lauffähiges Paper-JAR, Maven-Pfad, frisches Verzeichnis außerhalb eines !-Pfades und bereits akzeptierte EULA-Datei angeben. Im isolierten server-Verzeichnis java -Xmx1G -jar paper.jar --nogui starten. PASS/FAILED und Log prüfen; das Probeplugin stoppt den Testserver. Die vom NMS-Build abgespeckte Paperclip-Datei allein ist kein vollständiger Serverlauncher.

Ergebnisse und echte Serverfälle: [gemeinsame Staging-Liste](infinite_staging.md). Kein Commit und kein Deployment auf einen bestehenden Server.


## Milcheimer und TNT

Bestandsbewertung: `MILK_BUCKET` war bereits korrekt als `CONSUMABLE` eingeordnet. Der bestehende native `PlayerItemConsumeEvent#setReplacement`-Vertrag erhält die komplette normale Trinkdauer und Milchwirkung; ein gesonderter Rückgabe-Listener würde hier Duplikationen riskieren und wurde nicht ergänzt. Ein spätes Cancel verhindert nativ die Effekte und Itemänderung. Das vollständige Originalexemplar einschließlich Nexo-ID/PDC/Komponenten wird im Event als Ersatz gesetzt, ohne zusätzlichen leeren Eimer. Keine Inventarsuche und keine Wiederherstellung anhand alter Slot-Snapshots. Beide Hände, voller Speicher und native Unterbrechung bei Slotwechsel sind geprüft. Rest-Stacks über Menge 1 bleiben wie bisher abgelehnt.

Für TNT fehlten ein Platzierungspfad und persistente Herkunft. Das neue Profil `application: placeable` gilt nur für TNT und nur mit ausdrücklich konfigurierter `Mechanics.infinite`-Sektion. Die Materialableitung erkennt ebenfalls TNT; `enabled: false` deaktiviert das Profil. Alte Infinite-Configs/Legacy-Aliasse bleiben gültig.

TNT wird ausschließlich durch Vanilla platziert, initial ungezündet. Vorhandene Gates für Welt/Job/Verwendungen/Cooldown und BlockStateAccess-Platzierungsrechte bleiben wirksam. Der begrenzte Abschluss verlangt ein endgültig akzeptiertes `BlockPlaceEvent` derselben Hand und exakt eine verbrauchte Einheit desselben rohen NMS-Quellstacks im gebundenen physischen Slot. Ohne diese Bestätigung gibt es keine Rückgabe; fremde Ersatzitems/Slotinhalte werden nie überschrieben. Abschluss vor weiterem Klick, Slot-/Handwechsel, Logout oder im nächsten Entity-Tick; doppelter Abschluss ist ausgeschlossen. Bei Reconnect steht kein alter Auftrag mehr offen. Reload ändert die Itemdefinitionen; ein schon nativ akzeptierter Verbrauch schließt noch mit seiner erfassten Definition genau einmal ab.

`InfiniteTntOrigins` speichert sortierte lokale Positionen im Chunk-PDC unter `nexoaddon:infinite_tnt`. Herkunft überlebt Chunk-Unload und Neustart. Markiertes TNT ist nicht abbaubar, verschiebbar oder durch Entity-/native Blockzerstörung als Item gewinnbar; Drop-Fallbacks entfernen TNT-Loot. Das verhindert auch Addon-Flächenabbau/Telekinese über deren reguläre Break-Events. Normale Zündung, Kettenzündung und Explosionen bleiben Vanilla. Markierungen werden während abbrechbarer Entfernungsereignisse bewusst nicht gelöscht: Auch spät abgesagte Zündung/Explosion darf einen noch vorhandenen TNT-Block nicht freigeben. Veraltete Positionen sind harmlose Herkunftsreste und werden bei normaler TNT-Neuplatzierung bzw. bei Kapazitätsprüfung bereinigt. Bei 4096 lebenden markierten Positionen pro Chunk wird weitere Infinite-TNT-Platzierung abgelehnt. Kein Chunk wird dafür nachgeladen.

Milch- und TNT-Items stehen in [INFINITE_CONFIG_EXAMPLE.yml](../../src/main/resources/examples/INFINITE_CONFIG_EXAMPLE.yml) (`infinite_milk`, `infinite_tnt`). Native Prüfergebnisse und ausstehende Serverintegration: [combat_fluid_infinite_verification.md](combat_fluid_infinite_verification.md).

Die Herkunftssperre ist für Spielerplatzierung gebaut. Dispenser, WorldEdit, direkte Plugin-Welt-/Inventaränderungen und Admin-Kopien sind keine unterstützten Infinite-Anwendungen. Werden Herkunftsdaten extern gelöscht oder Blöcke ohne Events umkopiert, kann der Dienst das nicht erkennen. Normale Chunk-Persistenz gilt; ein harter Prozess-/Datenträgerverlust vor Speicherung ist kein zugesicherter Journaling-Commit.
