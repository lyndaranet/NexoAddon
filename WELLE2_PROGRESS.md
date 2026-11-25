# Welle 2 – Fortschritt

Auftrag: `docs/WELLE2_AUFTRAG.md`. Branch: `feature/new-mechanics` (kein neuer Branch, nicht gepusht).

## Checkliste

- [x] Phase 0 – Bestandsaufnahme, Fortschrittsdatei, Ausgangsbuild
- [x] Phase 1 – `item_seal`
  - [x] Mechanic + Loader + Listener (Anwenden per Cursor-Klick)
  - [x] SealType-Interface + Registry (`break_guard`, `soulbound`)
  - [x] Doku, Example-YAML, Testitems, Language-Keys, Build, Commit
- [x] Phase 2 – `PlacementService` + `builder_wand`
  - [x] PlacementService + Event + Entwickler-Doku (`docs/placement_service.md`)
  - [x] builder_wand (surface/line/row, Preview, Undo)
  - [x] Doku, Example-YAML, Testitems, Language-Keys, Konfliktliste, Build, Commit
- [x] Phase 3 – `random_place` (Mechanic, Palette-Quellen als Interface+Registry, Doku, Example/Testitems, Language-Keys, Konfliktliste, Build)
- [x] Phase 4 – `area_plant` (Mechanic, Planner, Listener, Doku inkl. Querverweise, Example/Testitems, Language-Keys, Konfliktliste, Build)
- [x] Phase 5 – `measure` (Mechanic, Geometrie, Listener mit einem Task, Doku, Example/Testitem, Language-Keys, Build)
- [x] Phase 6 – Abschluss
  - [x] Gesamtprüfung gegen den Auftrag (siehe „Gesamtprüfung“)
  - [x] Querprüfung: Konfliktlisten, Language-Keys (kein Duplikat, DE+EN, alle im Code genutzten Keys vorhanden, keine ungenutzten), Example-YAMLs (nur Keys, die die Loader lesen; gültiges YAML; Sound-Namen gegen die API geprüft), README/Limits/Querverweise
  - [x] Build final grün (auch ein sauberer Checkout von HEAD ohne die fremden uncommitteten Änderungen: kompiliert, 1062 Tests grün)
  - [x] `WELLE2_CHANGELOG.md`
  - [x] Bericht + Ingame-Testliste (unten)

## Bestandsaufnahme (Phase 0)

- **Build:** Maven (`pom.xml`), kein Wrapper im Repo. Maven aus IntelliJ:
  `C:\Users\kilia\AppData\Local\Programs\IntelliJ IDEA\plugins\maven-plugin\lib\maven3\bin\mvn.cmd -o -B -q compile`
  (offline). Ausgangsstand kompiliert fehlerfrei. Schnelle Tests: JUnit 5 + Mockito unter `src/test/java` (`mvn -o -B -q test`).
- **Java-Code:** `src/main/java/zone/vao/nexoAddon/`; Mechanics in `items/mechanics/`, Loader in
  `utils/config/{Block,Combat,Inventory,Job,Limit}Loaders.java` und `utils/ItemConfigUtil.java` (Aufruf-Liste ab ca. Zeile 190–240,
  Reload-Hooks am Ende von `loadItems`). Mechanics-Container-Klasse: `items/Mechanics.java` (Felder + Setter + Listener-Registrierung ab ca. Zeile 600).
- **Doku:** `docs/mechanics/<name>.md` (Vorlage `_TEMPLATE.md`, Referenz `timber.md`), Übersicht `docs/mechanics/README.md`
  (Tabellen je Gruppe), Limits-Seite `docs/_limits.md` (Zeile „`requires` (JobSystem)“ listet Mechanics mit `isAllowedFor`).
- **Beispiele/Testitems:** `src/main/resources/examples/<NAME>_CONFIG_EXAMPLE.yml`; `test_`-Items stehen in denselben Dateien
  (z. B. `CONTAINER_SORT_CONFIG_EXAMPLE.yml`).
- **Language:** `src/main/resources/languages.sql`, Zeilen `('de', 'nexoaddon.<mechanic>.<name>', 'MiniMessage {0}')` + `('en', ...)`,
  Platzhalter `{0}`, `{1}`; Zugriff über `utils/Messages` (`Messages.send` = Actionbar, `Messages.chat`, `Messages.sendText` für Overrides,
  Key ohne `nexoaddon.`-Präfix).
- **Rechtsklick-Konflikte:** kein zentrales Register; jeder Loader hat eine eigene `validate…Ownership(section)` in `BlockLoaders`
  (z. B. `validateSpongeOwnership`, `validateAreaHarvestOwnership`), die bei Konflikt `IllegalArgumentException` wirft → Loader warnt, Mechanic nicht geladen.
- **repair-Klickerkennung:** `Repair.RepairListener.onInventoryClick(InventoryClickEvent)`: linker Klick, Cursor = Mechanic-Item,
  `currentItem` = Ziel, `event.setCancelled(true)`, Kosten nur auf Kopien vorbereitet und dann geschrieben (`updatePlayerInventory`).
- **Schutz pro Position:** `BlockStateAccess.mayModify(player, List<Block>)` (ProtectionLib-Provider + PlotSquared + WorldGuard + Locks),
  `PlacementSupport.mayPlace`, `PlacementSupport.ownedAndLoaded` (Chunk geladen + Region), `PlacementSupport.vanilla(block)`.
  `SpongeAbsorbEvent` ist ein Bukkit-Event mit `BlockState`-Liste; `SpecialSpongeListener.absorption` baut es und mappt zurück.
- **auto_replant Saatgut:** `AutoReplantMechanic.seeds` (Crop→`InventoryTransformMechanic.ItemRef`), `AutoReplantMechanic.matches(ref, stack, ids)`;
  Abbuchung aus Drops (`HarvestContext.reserveOne`) oder Slots 0–35 (`inventory_fallback`).
- **Cooldowns im Spieler-PDC:** `PersistentCooldowns.key(mechanic, id)` / `active` / `start` (absolute Deadline, LONG). Zeit-Parser:
  `IncomingDamageConfig.cooldown(Object)` / `duration(Object, field)` (Zahl = Sekunden, `5s`, `2min`).
- **Limits:** `MechanicLimits.fromSection`, `isAllowedFor(player)`, `tryUse(item)` (+`isPreparedUse`), `init`, `refreshLore`, `applyDefaults(builder)`;
  Konfig-Validierung `IncomingDamageConfig.validateLimits(section)`; Equipment-Sets: `EquipmentSetConfig.conditions`, `EquipmentConditions.matches`.
- **Lore-Zeilen:** `LoreBlock.set(meta, KEY, component, template)` ersetzt Statuszeilen per Klartext-Vergleich.
- **Soft-Dependencies:** CoreProtect ist **nicht** eingebunden (weder pom noch paper-plugin.yml) → Logging per Reflection, ohne Compile-Abhängigkeit.
- **Nexo-Durability:** Nexo 1.22.0-dev.7 hat keine eigene Durability-Mechanic mit separater Abbuchung (nur Vanilla-`MAX_DAMAGE`-Komponente);
  `PlayerItemDamageEvent` deckt Nexo-Items damit ab.
- **Git-Ausgangslage:** Vor Beginn lagen fremde, uncommittete Änderungen im Arbeitsverzeichnis (ItemCooldowns/LimitLoaders-Refactor an
  ~20 Mechanic-Dateien, `logs/`, `docs/WELLE2_AUFTRAG.md`). Diese werden **nicht angefasst und nicht committed**. In geteilten Dateien
  (`ItemConfigUtil.java`) werden nur die eigenen Hunks committed (Hunk-Filter über `git apply --cached`).

## Entscheidungen / Abweichungen

(Wird laufend ergänzt.)

**Phase 1 – item_seal**
- Gemeinsame Bausteine neu: `StrictConfig` (strikte Parser mit Pfad in der Fehlermeldung), `MessageOverrides` (`messages.<name>`, leer = aus), `ParticleSpec`, `StatusLore` (Lore-Zeile per PDC-Text statt Index), `ToolLoaders` (fail-closed Lade-Helper). Warum: alle fünf Mechanics brauchen dasselbe; Alternative wäre Duplikat pro Mechanic.
- Passt ein Ziel-Item nicht (Typ/`targets`/Siegel auf Siegel), bleibt es ein normaler Inventarklick (wie `repair`). Abgelehnte Anwendungen mit Meldung (voll, XP, uses leer, Welt/Job, Stapel) brechen den Klick ab und kosten nichts.
- `max_charges` kappt: Anwendung füllt nur bis zum Maximum auf (z. B. 5 von 6 + 3 = 6); bei erreichtem Maximum nichts. Alternative (alles-oder-nichts) verworfen, weil Spieler sonst Siegel verschwenden oder blockiert sind.
- Gleicher Typ mit anderem Siegel: das zuletzt angewendete Siegel bestimmt die Regeln (Source-ID wird überschrieben).
- Stapel (Menge > 1) werden abgelehnt (`single_item_only`), damit nie ein ganzer Stack gesiegelt wird.
- `conditions.sets` entfällt bei item_seal (Inventarklick, keine Ausrüstungsfähigkeit); steht in der Doku.
- Soulbound: `PlayerDeathEvent` HIGHEST (Drops entfernen, Pending im Spieler-PDC als `serializeItemsAsBytes` + Slots), `MONITOR` löscht Pending bei nachträglichem keepInventory, Auslieferung per `PlayerPostRespawnEvent` und `PlayerJoinEvent` (nicht wenn tot).
- Lore-Refresh nach Nexo-Rebuild: beim Join (`SealData.refreshLore`), nicht per Dauer-Scan.
- Neuer Unit-Test `ItemSealTest` (Damage-Cap, Loader-Pfade); Rest braucht einen Server.

**Phase 2 – PlacementService / builder_wand**
- Der Service feuert **kein** `BlockPlaceEvent` (Spec: eigenes Event; sonst doppeltes CoreProtect-Logging). Stattdessen: CoreProtect-API per Reflection (`logPlacement`/`logRemoval`) und ein optionales `mark(Block)` am JobSystem-Placed-Tracker (nur wenn die Methode existiert, sonst still ignoriert). **Offen:** Ingame prüfen, ob das JobSystem platzierte Blöcke so wirklich markiert (sonst Place-and-break-XP möglich).
- `blocks.deny` ersetzt die Default-Denylist, wenn der Key vorhanden ist (auch leer); ohne Key gilt die Default-Denylist. Alternative (deny immer additiv) verworfen, weil die Spec die Denylist „überschreibbar“ nennt.
- Quellen-Check beim Anklicken: nur Blöcke mit Item-Form (`Material.isItem`), z. B. keine Wandfackel/Redstone-Draht; Nexo-Blöcke nur mit `allow_nexo_blocks`.
- `switch_trigger` erlaubt `none | left_click | shift_left_click` (kein `shift_right_click`, weil das mit Undo/Sneak-Platzieren kollidiert).
- Interaktive Blöcke: Wird gesetzt, bleibt `useInteractedBlock = DENY`; wird nichts gesetzt, bleibt das normale Verhalten. Das Item selbst wird immer von der Nutzung ausgeschlossen (`useItemInHand = DENY`, plus `BlockPlaceEvent` LOWEST).
- Preview rechnet ohne Schutz-/Materialprüfung (billig, gedrosselt, Plan-Cache 20 Ticks); Task läuft über den Bukkit-Scheduler wie bei MaterialCounter/ExtraJump.
- Physik: nur formabhängige Blöcke (und deren Nachbarn) mit Physik, alles andere ohne.
- Rechtsklick-Konflikte: neue Mechanics prüfen in `ToolLoaders` gegen eine gemeinsame Liste; die bestehenden Prüfungen von `special_sponge` und `area_harvest` wurden um `builder_wand`/`random_place`/`area_plant` (sponge) bzw. `builder_wand`/`random_place` (harvest; `area_plant` bleibt erlaubt) erweitert.

**Phase 3 – random_place**
- Zielposition wie Vanilla: ersetzbarer angeklickter Block (Gras, Schnee; keine Flüssigkeit) wird direkt ersetzt, sonst die angrenzende Position. Interaktive Blöcke öffnen sich wie bei normalem Platzieren (nicht beim Schleichen); der Würfel wird nie gesetzt.
- `BlockOrientation` (neu, generisch in `utils/placement`): Achse nach angeklickter Fläche, Treppen = Blickrichtung, Halbblöcke/Treppen nach Klickhöhe, sonstige gerichtete Blöcke zum Spieler hin, Pistons/Observer nach Fläche; `random_rotation` wählt nur gültige Zustände (`getFaces/getAxes`, 16 Rotationen).
- Platziersound: Vanilla-Placesound des Blocks; für Nexo-Blöcke ohne `sound` keiner (Trägerblock-Sound wäre falsch).
- Gewählter Block in der Actionbar als `<lang:block...>` (clientseitig übersetzt), Nexo als ID; per `messages.chosen: ""` abschaltbar.
- `avoid_repeat` merkt den letzten Block pro Spieler nur im Arbeitsspeicher.

**Phase 4 – area_plant**
- `PlacementOptions.offhand` wurde zu `SlotScope` (`STORAGE`, `STORAGE_AND_OFFHAND`, `HOTBAR`, `OFFHAND`), damit `seed_source` die Abbuchung wirklich auf Offhand/Hotbar beschränkt. Call-Sites von builder_wand/random_place angepasst (Verhalten unverändert: STORAGE).
- Saatgut-Auflösung von auto_replant wird nicht ausgelagert: area_plant nutzt dieselben Bausteine (`BlockRef.matches` entspricht `AutoReplantMechanic.matches`: Vanilla ohne Metadaten bzw. exakte Nexo-ID) und eine eigene Tabelle. auto_replant bleibt unverändert (Alternative: Helper extrahieren) – kein Mehrwert, aber Risiko für bestehendes Verhalten.
- `plants` **ergänzt/überschreibt** die Standardtabelle (statt sie zu ersetzen), `plants_only` schränkt sie ein (Items, `saplings`, `crops`). Sonst müsste man für ein Nexo-Saatgut die ganze Tabelle abschreiben.
- `mixed`: reihum je Feld über alle passenden Sorten des gesamten Inventars + Nebenhand (nicht erschöpfend nacheinander); `first_hotbar`: eine Sorte pro Klick aus der Hotbar; `offhand`: nur Nebenhand. Abbuchung ist auf den jeweiligen Bereich beschränkt.
- Priorität bei Kombination: Klick auf einen Block aus `area_harvest.crops` gehört immer der Ernte (auch unreif, wie in AreaHarvestListener), alles andere dem Pflanzen; dadurch nie beide pro Klick, unabhängig von der Reihenfolge der MONITOR-Listener.
- `till`: Boden wird vor dem Setzen zu Ackerland (nur DIRT/GRASS_BLOCK/DIRT_PATH, nur mit `mayModify`) und bei nicht gesetzter Pflanze wieder zurückgesetzt; Verschleiß `till_durability` pro behaltener gehackter Fläche über `ItemStack.damage`.
- area_plant benutzt `BlockFilter.PERMISSIVE` (keine Default-Denylist), weil die Pflanzentabelle selbst die erlaubten Blöcke festlegt; Stützprüfung (`supportCheck`) aus, weil Licht nicht geprüft werden soll.

**Phase 5 – measure**
- Ein gemeinsamer Task (alle 5 Ticks); pro Spieler eigenes Update-Intervall (`outline_interval`), Live-Maße bei nur einem Punkt jeden Lauf. Zählung: 4096 Zellen pro Lauf und Spieler, nur geladene, von dieser Region verwaltete Chunks; übersprungene Chunks markieren das Ergebnis mit `+`.
- Linksklick/Rechtsklick-Events werden auf `HIGHEST` abgebrochen (nicht `MONITOR`), damit Abbau bzw. Kisten-Öffnen sicher ausbleiben; geschützte (von anderen Plugins abgebrochene) Klicks werden trotzdem gemessen, da nichts verändert wird.
- Der Reset-Klick wirkt nur in die Luft (laut Spec), die Positionsklicks nur auf Blöcke; alle drei Trigger müssen verschieden sein.
- `measure` steht in der Konfliktliste mit allen Rechtsklick-Mechanics und den anderen Welle-2-Werkzeugen; die Anzeige-Textvorlage liegt in der Language-DB (`measure.display`), `actionbar` überschreibt sie.
- `ItemConfigUtil`-Reload löscht alle Messpunkte (`MeasureListener.clear()`).

## Offene Punkte für den Menschen

- Ingame-Tests siehe Bericht am Ende (Phase 6).
- Fremde uncommittete Änderungen (siehe oben) bleiben uncommittet.

## Gesamtprüfung

- **Phase 1 item_seal:** Cursor-Klick (Links/Shift-Links) wie `repair`, Event abgebrochen; `SealType` + `SealTypes`; `break_guard` (PlayerItemDamageEvent, `leave_durability`, Sound/Meldung; Nexo hat keine eigene Abbuchung); `soulbound` (Drops raus, Rückgabe nach Respawn, PDC-serialisiert, keepInventory/Welt gesperrt = nichts verbraucht); PDC pro Typ mit Ladungen + Siegel-ID, Regeln zur Laufzeit aus der Config des Siegels, Lore-Zeile per Klartext, Refresh beim Join; `repair` + `item_seal` am selben Item wird abgelehnt; Siegel-auf-Siegel nicht möglich; Doku inkl. Totem/Death-Chest/Amboss, Example, Testitems, Language-Keys.
- **Phase 2 PlacementService/builder_wand:** alle geforderten Prüfungen pro Position, Event `AddonMultiPlaceEvent`, Re-Validierung, Abbuchung nach Verifikation, Creative frei, CoreProtect per Reflection, Ergebnisobjekt mit Gründen, Default-Denylist (überschreibbar), Nexo-Blöcke über die Nexo-API, Formblöcke mit Physik; Modi per Interface + Registry, Umschalten, Mode-Lore, Preview mit einem Task, Undo, `uses_per`, Cooldown; Entwickler-Doku `docs/placement_service.md`.
- **Phase 3 random_place:** Palette-Quellen hotbar/row/fixed als Interface + Registry, Gewichte, avoid_repeat, Orientierung/Rotation, nur PlacementService für Schutz und Abbuchung.
- **Phase 4 area_plant:** Raster/Abstand/Höhentoleranz, Saatgut-Quellen, Standardtabelle + `plants`/`plants_only`, `till` mit Haltbarkeit, `uses_per`, Kombination mit area_harvest/auto_replant (Priorität im Code), Querverweise in den Doku-Seiten von Area Harvest und Auto Replant.
- **Phase 5 measure:** Trigger, `target`, Platzhalter, Live-Maße, Rahmen (Punktbudget), Zählung (budgetiert, geladene Chunks), Chat-Zusammenfassung, Zustand nur im Speicher, ein gemeinsamer Task, `uses` abgelehnt.
- **Bewusst abweichend/nicht gebaut:** keine. Technische Einschränkung: Verhalten, das einen laufenden Server braucht (Events, Nexo, Schutz-Plugins), ist nur kompiliert und über reine Logik-Tests abgedeckt – siehe Ingame-Tests.

## Bericht

**Gebaut:** `item_seal` (+ `SealType`-Registry mit `break_guard`, `soulbound`), `PlacementService` (Paket `utils/placement`: `Placement`, `BlockRef`, `BlockFilter`, `BlockOrientation`, `AddonMultiPlaceEvent`, `PlacementResult`), `builder_wand` (+ `WandMode`-Registry), `random_place` (+ `PaletteSource`-Registry), `area_plant`, `measure`. Gemeinsame Helfer: `StrictConfig`, `MessageOverrides`, `ParticleSpec`, `StatusLore`, `ToolLoaders`. Fünf Doku-Seiten, eine Entwickler-Doku, sechs Example-YAMLs mit allen geforderten Testitems, 41 Language-Keys je DE/EN, 6 Test-Klassen (Config-/Logik-Tests, schnell).

**Commits (alle auf `feature/new-mechanics`, nicht gepusht):** progress file, item_seal, builder_wand (+ ein Folgecommit für die Loader-Registrierung in `ItemConfigUtil`), random_place, area_plant, measure, abschluss.

**Entscheidungen/Abweichungen:** siehe Abschnitt „Entscheidungen / Abweichungen“ oben (je Phase).

**Wichtige Ingame-Prüfpunkte (Annahmen, die ohne Server nicht verifizierbar waren):**
1. `PlayerItemDamageEvent#getItem()` liefert die lebende Item-Instanz (Mirror), sodass der Ladungsabzug von `break_guard` am echten Item ankommt.
2. JobSystem-Tracker hat eine `mark(Block)`-Methode; sonst zählen mit dem PlacementService gesetzte Blöcke dort nicht als „platziert“ (Place-and-break-XP möglich).
3. `PlayerPostRespawnEvent` löst die Rückgabe von `soulbound` im richtigen Moment aus; Verhalten zusammen mit der verwendeten Death-Chest-Lösung.
4. Amboss/Schleifstein behalten das Item-PDC der Siegel (Doku nennt das als „im Spiel prüfen“).
5. CoreProtect-Eintrag je gesetztem Block (`logPlacement`) und Rückgängig (`logRemoval`).

## Ingame-Testliste (Staging)

**item_seal** (Items: `werkzeugschutz_siegel`, `bergungsmarke`, `test_item_seal_target`, `test_item_seal_break`, `test_item_seal_soul`)
- `test_item_seal_target` + `test_item_seal_break`: Siegel auf den Cursor, Linksklick auf die Spitzhacke. Erwartet: Siegel wird verbraucht, Hacke bekommt die Zeile „Bruchschutz: 2“. Shift-Linksklick geht ebenso. Ein drittes Siegel: Meldung „maximale Ladungen“, nichts verbraucht.
- Hacke abnutzen bis 1 Haltbarkeit übrig: sie zerbricht nicht, Ladungen sinken, Sound/Meldung kommen.
- `test_item_seal_soul` auf ein Item; ohne keepInventory sterben: Item droppt nicht, nach dem Respawn im alten Slot, Ladung -1. Mit keepInventory an: nichts passiert, Ladung bleibt. In einer `worlds.deny`-Welt (`bergungsmarke`, Welt `event`): Item droppt normal.
- Stack mit mehr als einem Item als Ziel: Meldung, keine Kosten. Siegel auf Siegel: normaler Klick.

**builder_wand** (`baumeisterstab`, `test_builder_wand_surface`, `test_builder_wand_line`)
- Steine ins Inventar, Steinwand rechtsklicken (Surface): eine Lage wächst nach außen, nächste Blöcke zuerst, Material wird abgebucht. Ohne Material: so viele wie vorhanden, Meldung mit Anzahl.
- Zielen: Partikelvorschau nur für dich. `test_builder_wand_line`: Linie bis zum ersten Hindernis, Shift + Linksklick wechselt zu Reihe (quer zur Blickrichtung). Shift + Rechtsklick in die Luft innerhalb von 15 s: Blöcke weg, Material zurück.
- Truhe anklicken: öffnet sich nicht, wenn gesetzt würde; Schutzregion/fremdes Plot: nichts gesetzt. `baumeisterstab`: Ladungen sinken pro gesetztem Block (Lore).

**random_place** (`bauwuerfel`, `test_random_place_fixed`)
- Hotbar mit mehreren Blöcken füllen, Fläche rechtsklicken: zufälliger Block, Actionbar zeigt ihn, nie zweimal derselbe (`avoid_repeat`), Gewichte nach Menge. `test_random_place_fixed`: nur Blöcke, die du hast, werden gewürfelt; Treppen werden zufällig gedreht. Leere Palette: Meldung, keine Kosten. Würfel wird nie gesetzt.

**area_plant** (`aussaat_handschuh`, `setzlingsbeutel`, `test_area_plant_combo`)
- Weizensamen in die Hotbar, Ackerland rechtsklicken: 3x3 wird bepflanzt, ein Use pro Klick. Zu wenig Samen: Mitte zuerst, Meldung mit Anzahl. `setzlingsbeutel`: verschiedene Setzlinge im Inventar, Rasen rechtsklicken: 5x5 im Abstand 2, gemischt.
- `test_area_plant_combo`: Klick auf reifen Weizen erntet (und pflanzt nach), Klick auf freies Ackerland pflanzt; nie beides bei einem Klick. Mit `till`: Erde wird erst zu Ackerland, Haltbarkeit sinkt.

**measure** (`messstab`, `test_measure`)
- Linksklick Punkt 1 (Block wird nicht abgebaut), Zielen: Live-Maße. Rechtsklick Punkt 2: Rahmen nur für dich, Actionbar mit Maßen, Chat-Zusammenfassung (mit Blockzahl bei `messstab`). Stab wegstecken: Anzeige weg. Shift + Rechtsklick in die Luft: zurückgesetzt. Weltwechsel/Tod/Logout setzen zurück. Bereich > 128: Meldung.
