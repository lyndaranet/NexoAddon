# Welle 2 – Fortschritt

Auftrag: `docs/WELLE2_AUFTRAG.md`. Branch: `feature/new-mechanics` (kein neuer Branch, nicht gepusht).

## Checkliste

- [x] Phase 0 – Bestandsaufnahme, Fortschrittsdatei, Ausgangsbuild
- [x] Phase 1 – `item_seal`
  - [x] Mechanic + Loader + Listener (Anwenden per Cursor-Klick)
  - [x] SealType-Interface + Registry (`break_guard`, `soulbound`)
  - [x] Doku, Example-YAML, Testitems, Language-Keys, Build, Commit
- [ ] Phase 2 – `PlacementService` + `builder_wand`
  - [ ] PlacementService + Event + Entwickler-Doku
  - [ ] builder_wand (surface/line/row, Preview, Undo)
  - [ ] Doku, Example-YAML, Testitems, Language-Keys, Konfliktliste, Build, Commit
- [ ] Phase 3 – `random_place`
- [ ] Phase 4 – `area_plant`
- [ ] Phase 5 – `measure`
- [ ] Phase 6 – Abschluss (Gesamtprüfung, Changelog, Bericht)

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

## Offene Punkte für den Menschen

- Ingame-Tests siehe Bericht am Ende (Phase 6).
- Fremde uncommittete Änderungen (siehe oben) bleiben uncommittet.
