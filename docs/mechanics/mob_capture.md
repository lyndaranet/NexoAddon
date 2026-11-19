# Mob Capture

`Mechanics.mob_capture` macht ein Nexo-Item zum Fangball. Haupthand-Rechtsklick auf einen Mob fängt ihn; Rechtsklick auf die Oberseite eines festen Blocks lässt ihn frei. Ein Ball enthält höchstens einen Fang. Auch leere Bälle haben Stackgröße 1, damit Nutzungsstand und Netzwerkidentität eindeutig bleiben.

Die Funktion ist in der globalen `config.yml` zunächst mit `mob_capture.enabled: false` ausgeschaltet. Aktivierung und Änderungen dieses globalen Schalters erfordern einen Neustart. Itemprofile werden mit dem vorhandenen Itemloader neu geladen.

## Bestand und konkrete Abhängigkeiten

Im Addon existierten keine persistente Fangmechanik und kein Entity-Transportjournal. `mob_pull` liefert Entity-/Rift-/Plot-/WorldGuard-Prüfungen; `MechanicLimits` liefert Nutzungen, Lore, Welt- und Jobvoraussetzungen. `Infested` kann MythicMobs erzeugen, erhält aber keinen aktiven Mobzustand und ist kein Transportcodec. `PortableInventoryMechanic` speichert Inventarinhalte, keine Entities.

| Abhängigkeit | Tatsächlicher Befund |
|---|---|
| Paper API/NMS im Modul | `26.1.2.build.59-stable` / gleichnamiger NMS-Snapshot, Compiler-Release 21 |
| Echte Paper-Prüfung | Paper `26.1.2-74`, Java 25.0.3, zwei separate JVMs |
| Nexo im Modul | `1.22.0-dev.7`; dessen `ItemUpdater$Companion` übernimmt fremde Item-PDC mit `copyTo(..., true)` |
| ProtectionLib | Compile `1.0.7`, vorhandener `NALoader` lädt `1.0.8` |
| PlotSquared / WorldGuard | Aufgelöst `7.5.6` / `7.0.12` |
| ModelEngine | Bisher keine Compile-Abhängigkeit. Lokal R4.0.8/R4.0.9/R4.1.0/R4.2.0 vorhanden; neuer optionaler ME4-Adapter, tatsächlich mit **R4.2.0** geprüft |
| MythicMobs | Compile `Mythic-Dist:5.6.1`; lokale neuere JARs ändern diese Compile-Version nicht |
| Lyndara DBM | `net.lyndara.dbm.spigot.DbmPlugin.databaseProvider()`, `connected()`, `source()`; geprüft an lokalem DBM-JAR und Nachbarprojekten |
| HuskSync | Lokaler Quellstand `3.9.0`; `isLocked(UUID)`, `isDisabling()`, `getServerName()`, Settings/Identifier-Vertrag |
| Language | Vorhandene `language-spigot`-/`LanguagePlayer`-Konvention, deutsche Actionbar-Fallbacks |

Die privaten Lyndara-Plugins werden über ihre vorhandenen APIs und deren Plugin-Classloader angebunden. Es werden keine privaten Artefakte gebündelt, keine DB-Zugangsdaten dupliziert und keine neue Redis-Verbindung eingerichtet. SQL arbeitet direkt auf DBMs `DataSource`: bedingte Updates, betroffene Zeilen und Commitfehler müssen sichtbar bleiben und dürfen nicht durch Komfortmethoden verschluckt werden.

## Voraussetzungen des Netzwerks

1. Alle beteiligten Server müssen denselben transaktionalen MySQL-/MariaDB-Datenbankbestand über DBM erreichen. Das Schema `nexoaddon` und seine drei Tabellen werden idempotent angelegt; der DB-Benutzer braucht entsprechende Rechte. Ein Defaultschema in DBMs JDBC-URL ist nicht erforderlich. **InnoDB** wird angefordert und vorhandene Tabellen werden darauf geprüft. Keine Read-Replica für Journal-Lesezugriffe.
2. HuskSync muss aktiv sein, Inventarsynchronisierung eingeschaltet haben und im Modus **LOCKSTEP** laufen. Diese Einstellungen sowie Spielersperre und Abschaltung werden über dessen API geprüft. `server.yml` braucht auf jedem Server einen unterschiedlichen, dauerhaft stabilen Namen; der Fallback `server` wird abgelehnt. Dieselbe Plotwelt darf nicht gleichzeitig auf mehreren Servern laufen. Rechneruhren für den Ball-Cooldown synchronisieren.
3. Gleiche HuskSync-Gruppe, passende gemeinsame Redis-/HuskSync-Datenbankkonfiguration und konsistente Itemprofile/Nexo-IDs auf allen Teilnehmern sind Betreiber-Voraussetzungen. Der Adapter prüft keine Zugangsdaten oder Konfiguration anderer Server. Ein Serverwechsel bleibt Aufgabe des bestehenden Netzwerks; es werden keine zusätzlichen Transferpakete gesendet.
4. Der lokale `BukkitSerializer.Inventory` speichert mit `setItemStackArray` vollständige Item-NBT-Daten und den ausgewählten Slot. Item-PDC ist darin enthalten. Die separate HuskSync-Funktion `persistent_data` betrifft Spieler-PDC und ersetzt **nicht** `inventory`. Handelsplugins müssen den vollständigen Stack übernehmen, statt nur eine neue Nexo-ID zu erzeugen.
5. Nexo übernimmt fremde PDC beim Update. Der Itemloader setzt zusätzlich am tatsächlichen Nexo-Builder `maxStackSize(1)` und regeneriert dessen Vorlage. SQL gleicht alte Inventarsnapshots beim nächsten Benutzen ab; ein älterer PDC-Nutzungswert kann keine Nutzung zurückholen. Bereits bestehende Stapel müssen vor ihrer ersten Verwendung einzeln aufgeteilt werden.
6. Die Mechanic und ihre Entity-Guards müssen auf allen Servern mit diesen Welten aktiv bleiben. Nicht per PlugMan abschalten. Nur **Paper**, keine Freigabe auf Folia. Ein vollständiger produktiver DBM/HuskSync/Nexo/Schutzplugin-Verbund wurde lokal nicht gestartet.

Die SQL-/Weltgrenzen laufen absichtlich geordnet auf Papers Hauptthread. Es gibt keine verspätete asynchrone Inventarmutation nach einem Serverwechsel. DBM-Verbindungsaufnahme ist auf 250 ms begrenzt, geliehene Verbindungen bekommen 2 s Netzwerk-Timeout und Statements 2 s Query-Timeout; Verbindungs-/Timeoutfehler öffnen eine fünfsekündige Fehlersperre. Spät eintreffende Verbindungen werden geschlossen. Welt-Speicherung bleibt synchron und kann Ticks verzögern. Das ist kein für große Entity-Lademengen optimierter Hintergrunddienst; niedrige DB-Latenz und die normale Paper-Speicherfunktion sind erforderlich.

## YAML-Schema

Alle folgenden Schlüssel liegen unter `Mechanics.mob_capture`. Der Abschnitt muss die **einzige** Mechanic dieses Items sein: weitere Mechanics könnten Nutzungen eigenständig abrechnen oder den Stack verwandeln. Fehler nennen Item-ID, Feld und Grund und deaktivieren dieses Profil. Unbekannte Schlüssel, ungültige Listen, NaN/Infinity und falsche Typen werden abgelehnt.

| Schlüssel | Typ / Default | Bedeutung |
|---|---|---|
| `entities.allow`, `entities.deny` | Stringlisten / `[]` | Bukkit-`EntityType`, nur `Mob`-Untertypen; leeres Allow erlaubt geeignete Typen; Deny gewinnt |
| `models.allow`, `models.deny` | Stringlisten / `[]` | Exakte, case-sensitive ME-Modell-IDs; alle Bindungen eines Mobs müssen ausdrücklich erlaubt sein; leeres Allow erlaubt keine Modellmobs |
| `mythic.allow`, `mythic.deny` | Stringlisten / `[]` | Reservierte Typfilter; eine Freigabe umgeht **nicht** die unten beschriebene Mythic-Lebenszyklussperre |
| `chance` | Zahl `[0,1]` / `1` | Fangwahrscheinlichkeit; ein Fehlwurf setzt den Cooldown, verbraucht keine Nutzung |
| `max_health_fraction` | Zahl `[0,1]` / `1` | Fang nur bei `health / max_health <= Wert` |
| `range` | Zahl `[0.01,32]` / `5` | Augenabstand zum tatsächlichen Basis-Mob bzw. Freilassort; Sichtlinie beim Fang |
| `cooldown` | ganze Sekunden `[0,86400]` / `5` | Dauerhaft pro Ball über Serverwechsel hinweg; gültiger Fangversuch und Freilassversuch setzen ihn |
| `owners` | `self`, `untamed`, `any` / `self` | Gezähmte Tiere: nur eigener Besitzer, nur ungezähmt oder ausdrücklich auch fremde; tatsächlicher Tierbesitzer bleibt erhalten |
| `bind_to_catcher` | bool / `false` | Ball bei der ersten erfolgreichen Fangreservierung dauerhaft an diesen Fänger binden; SQL erzwingt dies auch bei Kopien |
| `capture.worlds.allow/deny` | Stringlisten / `[]` | Quellwelten |
| `release.worlds.allow/deny` | Stringlisten / `[]` | Zielwelten |
| `capture.servers.allow/deny` | Stringlisten / `[]` | Quellserver, Namen aus HuskSync `server.yml` |
| `release.servers.allow/deny` | Stringlisten / `[]` | Zielserver |
| `worlds.allow/deny` | Stringlisten / `[]` | Zusätzliche gemeinsame Weltregel von `MechanicLimits` |
| `uses.max` | positive ganze Zahl / ohne Limit | Bei vorhandenem `uses` erforderlich; ein vollständiger Zyklus kostet genau eine Nutzung |
| `uses.on_empty` | `destroy`, `keep`, `consume` / `destroy` | Verhalten nach letzter bestätigter Freigabe; bei Stackgröße 1 entfernen destroy/consume den Ball |
| `uses.lore` | MiniMessage / keine | Bestehende Limits-Lore mit `{uses}` und `{max}` |
| `requires.job` | String | Optionaler vorhandener Lyndara-Job |
| `requires.min_level`, `requires.min_prestige` | ganze Zahlen / `1`, `0` | Bestehende Job-/Prestigeprüfung |
| `requires.message` | MiniMessage | Bestehende Meldung mit `<level>`/`<prestige>` |

Welt-/Servernamen werden ohne Beachtung der Großschreibung verglichen. Bei beiden Filterarten gewinnt Deny; leere Allowlisten erlauben alle Namen. Profiländerungen ändern nicht nachträglich SQL-Maximum, Restnutzungen, `on_empty` oder bereits gesetzte Bindung. Zum Migrieren solcher Eigenschaften ist eine eigene kontrollierte Datenmigration erforderlich. Die aktuellen Ziel-, Rechte-, Modell- und Jobregeln gelten weiterhin beim Freilassen.

Drei vollständige Profile: [Vanilla-Tiere, ausgewählte Modellmobs und Meisterball mit acht Nutzungen](../../src/main/resources/examples/MOB_CAPTURE_CONFIG_EXAMPLE.yml). Server-/Weltnamen, Blueprint-IDs und Jobnamen dort an das reale Netzwerk anpassen. Keine separaten Fanglistener pro Balltyp erforderlich.

## Entity-Zustand und Versionsgrenzen

Envelope **v1** beginnt mit `0x4c4d4301` und enthält: Minecraft-Version (UTF), Paper-Datenversion (int), längenbegrenzte Entity-NBT-Bytes, ME-Version, Modell-ID-Menge, natives `SavedData`-JSON sowie ursprüngliche AI-/Invulnerable-/Silent-/Gravity-Flags. Gesamtlimit 8 MiB; ungültige Längen, unbekannte Version, abgeschnittene oder angehängte Daten werden abgelehnt. Keine Java-Objektdeserialisierung.

Die eingebundene Paper-API besitzt `UnsafeValues.serializeEntity` und die vierparametrige `deserializeEntity(data, world, preserveUUID, preservePassengers)`-Variante. Letztere erzeugt eine **noch nicht gespawnte** Entity. `false,false` verhindert UUID- und Passagierübernahme. Freigabe verwendet diese Entity mit `spawnAt(..., SPAWNER_EGG)` und prüft Rückgabewert, Gültigkeit und Lebendzustand. Dokumentation der verwendeten [Paper-API](https://jd.papermc.io/paper/26.1.2/org/bukkit/UnsafeValues.html). Diese API ist als unsicher/veraltet markiert; Format v1 erlaubt deshalb ausschließlich **identische Minecraft-Version und Datenversion**. Kein Downgrade, kein ungetestetes automatisches Upgrade. Vor Versionswechsel alle Fänge migrieren oder auf kompatiblen Servern freilassen.

Native NBT erhalten Namen, aktuelle/maximale Gesundheit und Attribute, Alter/Alterslock, Varianten/Farbe, Zähmung/Besitzer-UUID, Ausrüstung samt Item-PDC/Dropchancen, Inventare des unterstützten Mobs, Effekte und passende persistente Daten. Fangzeit ist keine fortlaufende Simulation; Fortpflanzungs-/AI-Zeit läuft im Ball nicht weiter. Jungtiere und benannte Tiere sind im Gegensatz zum strengeren `mob_pull` absichtlich möglich. Fahrzeuge, Passagiere und Leinen werden abgelehnt, statt nur einen Teil eines Verbunds zu speichern.

Als passive Entity-PDC werden in v1 nur die Namespaces `minecraft`, `bukkit`, `paper`, `spigot`, `modelengine`, `nexoaddon`, `plotgui` akzeptiert. Fremde Namespaces sperren den Fang und benötigen einen geprüften Adapter. Das verhindert, dass erkennbar fremd verwaltete Entities stillschweigend zu Vanilla-Mobs werden. In Java registrierte Controller, Callback-Funktionen, externe UUID-Datenbanken und beliebige Drittplugin-Lebenszyklen sind nicht Bestandteil nativer NBT und werden nicht als unterstützt versprochen.

**ModelEngine:** Hitboxen werden über `InteractionTracker.getHitbox(UUID)`/Model-Relays und deren Bone/ActiveModel auf die Bukkit-Basis aufgelöst. `BaseEntityInteractEvent` deckt auch die packetbasierten Modellinteraktionen ab; Links-/Nebenhandaktionen lösen keinen Fang aus. Gespeichert wird der vollständige native [`ModeledEntity.save()`-/`load(SavedData)`-Vertrag](https://ticxo.github.io/Model-Engine-4.0-JavaDocs/com/ticxo/modelengine/api/utils/data/io/DataIO.html), zusätzlich jede Modell-ID. Leere/unspeicherbare Bindungen und nicht aufgelöste persistierte Modellbindungen sind gesperrt. Vor Freigabe: ME vorhanden/aktiv, **exakt gleiche Pluginversion**, alle Blueprints vorhanden und JSON lesbar. Vor dem Spawn wird ME-Autoload-PDC entfernt; der Vorgang bindet die Modelle genau einmal selbst an. Danach werden vollständige Bindungsmenge, initialisierte ModeledEntity/Renderer und nicht zerstörte Modelle geprüft. `setSaved(true)` erhält die native spätere Chunk-Persistenz.

Individuelle Einstellungen sind soweit unterstützt, wie sie ME selbst in `SavedData` serialisiert; R4.2.0 wurde konkret auf Bindung, Skalierung, Tint, Schatten und Basis-Sichtbarkeit geprüft. Gleiche IDs allein beweisen keine identischen Assets: identische Blueprint-/Textur-/Modellressourcen auf allen Teilnehmern sind Voraussetzung. Eigene Java-Animatoren, Controller und Callback-Registrierungen werden nicht transportiert. Fehlende Modelle/Plugins oder Versionsfehler lassen den gespeicherten Fang bestehen.

**MythicMobs:** `ActiveMob.save()`/`loadSaved()` in 5.6.1 beziehen sich auf lokale Verwaltung; es gibt hier keinen belastbaren Export-/Importvertrag für vollständige Skilltimer, Threat-/Immunity-Tabellen, Bossbars, Mounts, Spawn-/Death-/Despawn-Trigger und die Registrierung einer neuen UUID auf einem anderen Server. `Infested` würde nur einen neuen Mobtyp mit neuem Lebenszyklus spawnen. Daher werden aktive MythicMobs und nicht aufgelöste Mythic-PDC/Metadata vor Entfernung abgelehnt, auch wenn `mythic.allow` den Typ nennt. Es werden keine Mythic-Skills oder Despawn-/Death-Trigger für einen Fang künstlich ausgeführt. Eine spätere echte Mythic-Unterstützung benötigt einen separaten versionierten Lifecycle-Adapter und eigene Tests.

## Schutz, Limits und Itemnutzung

Am tatsächlichen Quellmob werden `MobPullAccess.mayCapture`, native PlotSquared-Entity-Damage-Autorisierung und die vollständige Mob-Grundfläche geprüft. Zielprüfung verwendet die geplante Position und Grundfläche, nicht den Standort des Fängers. Straßen, unbeanspruchte/fremde Plots, fehlende/defekte erwartete Adapter, ungeladene angrenzende Chunks und fremde ProtectionLib-Provider ohne Entityvertrag sind gesperrt. WorldGuard verwendet die vorhandenen nativen Bau-/`DAMAGE_ANIMALS`-/`INTERACT`-Prüfungen und dessen Session-Bypass. NPC-/protected-Metadata, protected-/stacked-Tags, Wither/Drache/Warden, Leinen und Reitverbünde sind ausgeschlossen. Rifts prüft Teilnahme/Bossregistrierung am Fangort; aktive Riftwelten sind keine Freilassziele. ME-Mobs werden zusätzlich anhand ihres konfigurierten Modellprofils behandelt.

Vor dem Spawn prüft PlotSquared `BukkitEntityUtil.checkEntity` am Base-Plot: Entity-, Mob-, Animal-/Hostile-Caps gelten. `LyndaraCaptureLimits` verwendet **PlotGUI.getLimitRegistry()/getLimitStore()**, `ready()`, `ownerOf(plot)` und `check(type, owner, 1)` für `bees` und `copper_golems`. Dazu gehören ungeladene Entities und Bienen in Stöcken. Der Zähler muss bereit sein, auch beim Entfernen am Fangort. Das transportierte `plotgui:limit_home` wird erst nach positiver Zielprüfung verworfen; die echten Spawn-/Remove-Listener buchen die neue UUID und den neuen Heimatplot bzw. bereinigen Teilfehler. Ohne erforderliches PlotGUI bei vorhandener Heimatmarkierung gibt es keine Freigabe. Die zusätzliche Copper-Golem-Regel aus `plotworld-system` prüft den **tatsächlichen Spieler** als Plotbesitzer und dessen konfiguriertes Golemlimit. Es wird kein beliebiger naher Spieler als Autorisierung angenommen.

`SPAWNER_EGG` statt `CUSTOM` verhindert PlotSquareds mögliche Custom-Spawn-Ausnahme. Echte Spawnabbrüche werden respektiert. Andere Plugins dürfen an MONITOR keine abgebrochenen Spawns wieder freischalten. Die Limitprüfung zählt innerhalb des jeweiligen Plotservers; dies entspricht dem geprüften PlotGUI-Vertrag, dessen Besitzerlimits nicht global über mehrere unabhängige Plotbestände aggregieren.

Nur freie, geladene Bodenpositionen innerhalb der Weltgrenze, mit ausreichend Platz entsprechend Entity-Breite/-Höhe, festem Boden und ohne Flüssigkeiten/erfasste Schadensblöcke werden akzeptiert. Wasserfreilassung und passgenaue Spezialhabitate sind in v1 nicht unterstützt. Es gibt keinen Boss-/Plot-/Cap-Bypass im Ballprofil.

Der Fang verbraucht keine Nutzung; vor ihm werden Restnutzungen geprüft. Vor dem Spawn wird die vorhandene `MechanicLimits.tryUse`-Abrechnung auf einer Kopie vorbereitet und mit `isPreparedUse` validiert. Erst nach bestätigtem Spawn, Modellen und Welt-Speicherung bucht **dieselbe SQL-Transaktion** Freigabe, Ballgeneration und eine Nutzung. SQL bleibt maßgeblich, auch wenn anschließend das Schreiben/Synchronisieren des Items scheitert. Ein gefüllter Ball wird bei fehlgeschlagener Freigabe niemals wegen `on_empty` entfernt. Aufgebrauchte leere Bälle werden gemäß dem beim Erstellen gespeicherten Verhalten abgeglichen.

Luft-/Block-/Entity-/Nebenhand-Rechtsklick mit Fangbällen unterdrückt die Vanilla-Verwendung. Verbrauch, Itemschaden, Dispenser, Crafting, Amboss, Schleifstein, Schmieden und Ofenverbrauch sind abgesichert. Handel, Ablegen und normales Inventarbewegen sind erlaubt. Plugins, die Stacks absichtlich löschen oder ausschließlich aus einer Nexo-ID neu erstellen, benötigen ihre eigene Integration und sind kein unterstützter Itemtransport.

## Dauerhaftes Journal und Crash-Protokoll

| Tabelle | Inhalt / Eindeutigkeit |
|---|---|
| `nexoaddon.mob_capture_balls` | Ball-UUID (PK), Profil-ID, Generation, Rest/Maximum, on_empty, optionale Besitzerbindung, aktueller Fang, Netzwerk-Cooldown |
| `nexoaddon.mob_captures` | Fang-UUID (PK), Original-UUID (**UNIQUE**), Ball/Generation (**UNIQUE**), Fänger, Quellserver/-welt/-chunk, Zustand, aktuelle Vorgangs-ID, Envelope |
| `nexoaddon.mob_capture_attempts` | Vorgangs-UUID (PK), Fang, Ziel-UUID (**UNIQUE**), Zielserver/-welt/-chunk, `RELEASING`/`RELEASED`/`FAILED` |

Die festen Item-PDC-Schlüssel sind `nexoaddon:capture_ball`, `capture_id`, `capture_generation`, `capture_profile` sowie die bestehenden `limits_uses`, `limits_max`, `limits_lore`. Entities tragen `capture_operation` und während Quarantäne `capture_frozen` (ursprüngliche AI-/Invulnerable-/Silent-/Gravity-/Persistent-/RemoveWhenFarAway-Flags). Die Original- und Ziel-UUIDs sind zusätzlich im SQL-Journal gespeichert: Auch ein alter Chunkstand **ohne** nachträglich gespeicherten PDC-Marker wird erkannt.

```mermaid
stateDiagram-v2
    [*] --> PREPARED: Snapshot + Ballzuordnung atomar
    PREPARED --> CAPTURED: Ball geschrieben, Original entfernt, Welt gespeichert
    CAPTURED --> RELEASING: SQL-CAS + eindeutiger Versuch/Ziel-UUID
    RELEASING --> RELEASED: Spawn + Modelle + Save; atomarer Debit
    RELEASING --> CAPTURED: bestätigte Bereinigung + Save; Versuch FAILED
    RELEASED --> [*]
```

`PREPARED` ist eine dauerhafte Fangabsicht: Der alte Mob darf nicht parallel zum Ball weiterleben. Ballzeile und Snapshot sind bereits zusammen reserviert. Danach wird der Ball referenziert, der Mob markiert/quarantänisiert, Modelle und Original ohne Tod entfernt, die Welt gespeichert und `CAPTURED` geschrieben. Scheitert die Zuordnung nach der Reservierung, bleibt der Vorgang wiederaufnehmbar; ein veraltetes leeres Item bekommt seine Fangreferenz aus SQL zurück.

`RELEASING` ist **keine ablaufende Lease**. Vor jedem Spawn steht dessen neue UUID fest und ist gemeinsam mit dem Vorgang reserviert. Nur ein erfolgreicher bedingter SQL-Übergang erlaubt den Spawn. Bekannte Vorgangs-IDs, andere Requests, zwei Server und kopierte Items dürfen das nicht wiederholen. Nach Spawnfehlern werden Modelle und Entity ohne Schaden/Tod entfernt und gespeichert. Nur nach bestätigter Bereinigung wird der Fang wieder verfügbar. Eine alte Worker-/Vorgangs-ID kann keinen späteren Versuch abschließen.

Bei Verbindungsfehlern am terminalen Commit wird **nicht** blind zurückgerollt oder erneut gespawnt: Der Commit könnte bereits dauerhaft sein. `RELEASED` erlaubt ausschließlich nachträglichen Itemabgleich; `RELEASING` bleibt quarantänisiert und gesperrt. Ein vor Bestätigung verlorener Inventarstand setzt die SQL-Generation oder Nutzungen nicht zurück. Kopien teilen eine Ballidentität: Der erste gültige Zugriff gewinnt; eine Kopie erzeugt weder einen zusätzlichen Fangslot noch neue Nutzungen.

### Tatsächliche Crash-Garantien

* SQL-InnoDB-Transaktionen liefern eine einzige erfolgreiche Freigabe-/Debitentscheidung je Fang. Der Snapshot und die ursprüngliche Ballzuordnung gehen einem Entfernen voraus. Quarantänisierte Zwischen-Entities erhalten kein AI-/Schadens-/Bewegungs-/Drop-/Zuchtverhalten; Entfernen statt Töten löst keine künstlichen Drops, Erfahrung oder Job-Kill-Rewards aus.
* Bei Entity-Laden und beim Start werden Original-UUIDs gegen das Journal geprüft und alte Originale entfernt. Abgebrochene Ziel-UUIDs bleiben Tombstones und werden bei späterem Auftauchen entfernt. Ungeklärte Ziel-Entities bleiben gesperrt; bestätigte Ziele werden lediglich aus Quarantäne entlassen, ohne Gesundheit oder andere inzwischen veränderte Mobdaten auf den alten Snapshot zurückzusetzen.
* Bei DB-Ausfall werden neu geladene bzw. bereits in Wiederaufnahme befindliche Mobs konservativ eingefroren, bis ihr Journalstatus gelesen werden kann. Das kann auch unbeteiligte neu geladene Mobs vorübergehend betreffen. Bei Rückkehr der DB werden deren ursprüngliche Flags wiederhergestellt. Die globale Funktion ausgeschaltet zu lassen schützt natürlich keine Welten eines zuvor aktivierten, anschließend entfernten Addons.
* Bukkit-Weltdateien, SQL und HuskSync bilden **keine gemeinsame Transaktion**. `World.save()` und `Player.saveData()` sind Speicheraufrufe, keine belegte verteilte fsync-Garantie. Verlorene bzw. zurückgerollte Weltstände werden über UUID-Tombstones abgewehrt; ungeklärte Spawns werden nicht automatisch wiederholt. Ein nach `RELEASED` durch Festplattenverlust verschwundener Mob wird insbesondere **nicht** automatisch neu erzeugt. Sicherheit vor Duplikation hat Vorrang vor automatischer Verfügbarkeit.
* Die Garantien setzen ein weiter verfügbares, nicht zurückgerolltes SQL-Journal, aktive Guards auf allen Weltservern, eindeutige Server-/Entity-Identitäten und Plugins voraus, die normale Paper-Abbrüche respektieren. Unabhängige Datenbank-Rollbacks, absichtliche UUID-Manipulation, kopierte aktive Weltdateien auf Servern ohne Guards oder fremde Plugins mit eigenen ungeprüften Reward-/Spawn-Seiteneffekten sind nicht lösbar durch ein Item-PDC oder einen Redis-Lock. Diese Erweiterung verändert solche Plugins nicht.

### Wiederaufnahme und Verwaltung

Nur Konsole, auf dem im Journal genannten Server:

```text
nexoaddon capture status <fang-uuid>
nexoaddon capture recover <fang-uuid>
nexoaddon capture return <fang-uuid> <ursprünglicher-fänger>
```

`status` nennt Zustand, Ball, Besitzer, Quelle, Ziel-UUID und Vorgang. Bei `PREPARED` lädt `recover` den Quellchunk, entfernt ein vorhandenes Original, speichert und bestätigt den Fang. Der Ladeguard kann dies bereits anstoßen. Bei `RELEASING` lädt `recover` den Zielchunk und bereinigt ein vorhandenes Ziel mitsamt Modellen, speichert und markiert genau diesen Versuch `FAILED`. **Es wird kein ungeklärter Spawn nachträglich als erfolgreich angenommen.** Danach kann derselbe Fang normal freigelassen werden. Scheitert irgendeine Bereinigung/Speicherung/DB-Bestätigung, bleibt er gesperrt.

`return` stellt bei verlorenem Inventarstand die Referenz für den ursprünglichen Fänger wieder her, sofern das Inventar bereit ist und Platz hat. Es erzeugt keine neue Ballidentität. Der Betreiber muss Handel/Eigentum berücksichtigen; dies ist keine automatische Rückerstattung an frühere Verkäufer. Ungeklärte Fang-/Ball-/Original-IDs werden zusätzlich geloggt. Für Bestandsdiagnose kann die Konsole die drei Tabellen nach Fänger/Ball durchsuchen. **Journalzeilen und Tombstones nicht löschen**, solange alte Inventar-/Weltbackups wieder auftauchen können. Kein automatisches TTL-Cleanup.

## Verifikation

Automatisierte Tests benutzen reale H2-JDBC-Transaktionen im MySQL-Modus und unabhängige `CaptureStore`-/`CaptureService`-Instanzen; Weltaufrufe und Itemmetadaten sind dort **simuliert**. Geprüft werden konkurrierende Freigaben, kopierte Referenzen, konkurrierende Fangreservierungen, Wiederholungen, fehlgeschlagene und veraltete Vorgangs-IDs, Snapshot-/DB-Ausfälle, Teilanbindung/Spawnabbruch, misslungene Bereinigung, letzte Nutzung, atomare Debit-Rollbacks, verlorene Commitbestätigungen, Wiederaufnahme an Protokollgrenzen, Besitzerbindung, Netzwerk-Cooldown, Envelopevalidierung, Konfigurationsfehler, Tierregeln, Itemabgleich und alle on_empty-Modi. Der vorhandene vollständige Schutztestbestand läuft mit.

Zusätzlich wurden zwei **echte** Paper-26.1.2-74-JVMs mit echtem ModelEngine R4.2.0 auf lokalen Ports 29181/29182 gestartet. Der gemeinsame Prüfbestand ist ein isolierter H2-TCP-Server auf Port 19192. Die Probe verwendet die produktiven Journal-/Payload-/Service-/ME-Adapterklassen und echte Sheep-/ItemStack-/Spawn-/Save-APIs. Nachgewiesen: genau ein Gewinner und ein Debit, wiederholter Request ohne zweiten Spawn, Name/Gesundheit/Baby/Alterslock/Farbe/Ausrüstung/Entity-PDC nach NBT-Roundtrip, Item-PDC samt Stackgröße über Prozessgrenze, native Modellbindung/Skalierung/Tint/Schatten/Basis-Sichtbarkeit, tatsächlicher abgebrochener Spawn und Bereinigung eines nach Spawn/Anbindung/Speicherung unterbrochenen Vorgangs. Die Unterbrechung wurde an der Protokollgrenze herbeigeführt; dies ersetzt keinen Stromausfall-/Dateisystemtest.

Reproduzierbare Probe: [Prepare-PaperCaptureProbe.ps1](../../scripts/Prepare-PaperCaptureProbe.ps1), [PaperCaptureProbe.java](../../src/integration/java/zone/vao/nexoAddon/capture/PaperCaptureProbe.java). Parameter: lokale Paper-JAR, bestehende akzeptierte EULA-Datei, Maven, optional ME-JAR plus Blueprint. `-RunDirectory` muss bei diesem Repository außerhalb des `!Lyndara`-Pfads liegen, da Paperclip `!` im Pfad ablehnt. Beide Server aus ihrem `a`-/`b`-Verzeichnis starten:

```powershell
java -Xms256M -Xmx1024M '-Dprobe.role=a' '-Dprobe.shared=C:\temp\capture-probe' '-Dprobe.model=<blueprint-id>' -jar paper.jar --nogui
# Zweite Konsole: probe.role=b; gleiches probe.shared und probe.model.
# Nach PASS bzw. *.failed: Datei STOP im shared-Verzeichnis anlegen; beide Server fahren herunter.
```

Die Probe ist **kein** Live-Nachweis von Nexo-Itemupdate, tatsächlichem Spielerserverwechsel durch HuskSync/Proxy, DBM/MySQL-Treiberbetrieb oder PlotGUI-/WorldGuard-/Rift-Eventreihenfolge. Diese Kombinationen brauchen Staging mit dem realen Pluginset: zwei Spieler/Server, Handel, Sync-Sperre/Disconnect, fehlendes ME-Modell, Plot-/WorldGuard-Grenzen, ausgeschöpfte Tier-/Bienen-/Golemlimits, DB-Verbindungsabbruch beim Commit, Neustart mit altem Chunk-/Inventarbackup und Konsolen-Recovery. Keine Produktionszugänge wurden für die isolierte Probe verwendet.

Vollständiger Modul-Build: `mvn -o -B clean verify`, **328 Tests, keine Fehler oder übersprungenen Tests, BUILD SUCCESS**. Zeitpunkte, Artefakthash und echte Probenlogs: [Verifikationsbericht](../verification/mob_capture-2026-11-19.md). Language-DE/EN: [mob_capture_languages.sql](../../src/main/resources/mob_capture_languages.sql).
