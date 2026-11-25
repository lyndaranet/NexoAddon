# PlacementService (Entwickler-Doku)

`zone.vao.nexoAddon.utils.placement.PlacementService` setzt Blöcke aus dem Inventar eines Spielers an geplanten Positionen. Gemeinsamer Baustein von `builder_wand`, `random_place` und `area_plant`; neue Werkzeuge nutzen ihn, statt Schutz, Abbuchung und Logging neu zu bauen.

## API

```java
PlacementResult result = PlacementService.place(player, "my_tool", placements, options);
List<ItemStack> refund = PlacementService.undo(player, result.placed());
boolean free = PlacementService.isFree(block, options);   // billig, für Planer und Vorschau
```

| Typ | Aufgabe |
|---|---|
| `Placement(Block block, BlockRef cost, BlockData data)` | Eine Position. `cost` ist das Inventar-Item (Vanilla ohne Metadaten oder exakte Nexo-ID), `data` der gesetzte Block. `data == null` setzt den Nexo-Block mit der ID aus `cost`. Kosten und Ergebnis sind unabhängig (Saatgut -> Pflanze). |
| `BlockRef` | `STONE`, `minecraft:stone` oder `nexo:<id>`; Nexo-Items zählen nie als Trägermaterial. |
| `PlacementOptions(replace, fluids, slots, supportCheck, filter)` | `replace` = `AIR` oder `REPLACEABLE`; `fluids` erlaubt Wasser/Lava als Ziel; `slots` (`SlotScope`: `STORAGE` 0–35, `STORAGE_AND_OFFHAND`, `HOTBAR` 0–8, `OFFHAND`) bestimmt, woraus bezahlt wird; `supportCheck` verlangt, dass der Block allein bestehen kann (Fackel braucht Halt); `filter` = `BlockFilter`. |
| `BlockFilter` | allow/deny + Default-Denylist (Tile-State/Container, Betten, Türen, hohe Pflanzen, Spawner, Kommandoblöcke, Bedrock, Barrieren, Portale); `BlockFilter.parse(section, allowNexo, nexoExists)` liest `blocks.allow/deny`. |
| `AddonMultiPlaceEvent` | abbrechbar, `getPlacements()` ist veränderbar (Einträge entfernen = Position vetoen), hinzugefügte Einträge werden ignoriert. Analog zu `SpongeAbsorbEvent`. |
| `PlacementResult` | `placed` (mit dem ersetzten `BlockState`) und `skipped` je mit `Reason`: `OUT_OF_WORLD`, `NOT_LOADED`, `OCCUPIED`, `ENTITY_IN_WAY`, `PROTECTED`, `BLOCK_DENIED`, `NO_MATERIAL`, `UNSUPPORTED`, `CANCELLED`, `FAILED`. |

## Ablauf

1. Pro Position: Welt/Höhe/Weltrand, Chunk geladen und von dieser Region verwaltet (es werden nie Chunks geladen), Filter, frei oder ersetzbar (Flüssigkeit nur mit `fluids`, Nexo-/Temporärblöcke nie), Entity im Weg (Spieler, Mobs, Rüstungsständer, Item-Rahmen, Fahrzeuge; nur wenn der Block eine Kollisionsform hat), Schutz über `BlockStateAccess.mayModify` (ProtectionLib, PlotSquared, WorldGuard) und `BlockCanBuildEvent`.
2. Begrenzung auf das vorhandene Material, Reihenfolge der Eingabe bleibt (nächste zuerst).
3. `AddonMultiPlaceEvent`, danach erneute Validierung jeder Position.
4. Setzen je Block: prüfen → setzen → verifizieren → **erst dann** ein Item abbuchen. Scheitert das Abbuchen, wird der Block zurückgesetzt. Creative zahlt nichts, Spectator setzt nichts.
5. Logging: CoreProtect (`logPlacement`/`logRemoval` per Reflection, keine Compile-Abhängigkeit, still ohne Plugin; bei einem API-Fehler einmalig Warnung und dann aus). Zusätzlich markiert der Service Blöcke im JobSystem-Tracker für vom Spieler platzierte Blöcke, falls dessen API eine `mark(Block)`-Methode hat (sonst ignoriert).

## Zustände und Physik

Formabhängige Blöcke (Zäune, Scheiben, Gitter, Mauern, Treppen) und Blöcke neben ihnen werden mit Physik gesetzt, damit sich Verbindungen korrekt bilden. Alle anderen werden ohne Physik gesetzt, damit keine Ketten entstehen. Wasserlogging wird nur übernommen, wenn das Ziel wirklich Wasser ist.

## Nutzer

`builder_wand` (Phase 2), `random_place` (Phase 3), `area_plant` (Phase 4; ohne `supportCheck`, eigene Bodenprüfung). Der Undo des Baumeisterstabs nutzt `PlacementService.undo`.
