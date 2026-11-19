# Temporary Blocks

`Mechanics.temporary_blocks` setzt Vanilla-Blöcke für eine begrenzte Zeit und stellt danach
ihre vollständige ursprüngliche BlockData wieder her. Das Item löst per Rechtsklick mit der
Haupthand aus. Ein Vorgang kann viele Positionen enthalten, kostet aber höchstens eine Nutzung.
Die Ablaufverwaltung bleibt nach Itemtausch, Drop, Logout und Konfigurations-Reload aktiv.

## Tatsächliches YAML-Schema

Alle folgenden Felder liegen direkt unter `Mechanics.temporary_blocks`:

| Feld | Typ | Default / Grenzen |
|---|---|---|
| `mode` | String, Pflicht | `replace` oder `place` |
| `material` | Vanilla-Materialname, Pflicht | Temporäres Zielmaterial, z. B. `ICE` oder `SLIME_BLOCK` |
| `replace_materials` | Liste von Materialnamen | Pflicht und nicht leer für `replace`; für `place` weglassen |
| `shape` | String | `platform`; alternativ `line` |
| `size` | Integer | `3`; Plattform: ungerade Seitenlänge `1..15`, Linie: Länge `1..64` einschließlich Startposition |
| `block_limit` | Integer | `64`; maximal `1..256` erfolgreich gesetzte Positionen pro Aktivierung |
| `duration` | Integer | `10`; ganze Sekunden `1..86400`, auch während Offline-Zeit |
| `cooldown` | Integer | `0`; ganze Sekunden `0..86400`, pro Spieler und Nexo-Item-ID |
| `uses` | Abschnitt | Gemeinsame MechanicLimits mit `max`, `on_empty`, optional `lore` |
| `worlds` | Abschnitt | Gemeinsame MechanicLimits mit `allow` und `deny` |
| `requires` | Abschnitt | Gemeinsame MechanicLimits mit `job`, `min_level`, `min_prestige`, optional `message` |

Materialnamen sowie Mode/Form werden ohne Beachtung der Groß-/Kleinschreibung gelesen.
Materialnamen sind Bukkit-Enum-Namen, keine Nexo-IDs oder `minecraft:`-Referenzen.
Zeiten akzeptieren hier ganze Sekunden, keine Strings wie `10s`. Unbekannte Operationen,
ungeeignete Materialien und ungültige Größen/Limits lehnen diese Mechanic für das Item ab;
die Lade-Warnung enthält Item-ID, `Mechanics.temporary_blocks` und den Fehlergrund.
Weitere Limit-Details: [`_limits.md`](../_limits.md).

`platform` ist eine horizontale quadratische Fläche auf Höhe der Startposition. `line` verläuft
horizontal in der beim Klick festgehaltenen Blickrichtung. Beide Formen verwenden die
vorhandenen `AreaMiningPlanner.areaOffsets` mit der Startposition zuerst; übersprungene
Positionen verbrauchen das Blocklimit nicht. Maximal werden 225 Plattform- bzw. 64 Linien-
Kandidaten geprüft. Es werden keine Chunks geladen oder fremden Folia-Regionen entnommen.

Bei `replace` startet die Form am angeklickten Block. Wenn `WATER` im Filter steht, wird
zusätzlich der vorhandene Ansatz aus `block_transform` verwendet: ein Quellwasser-Raytrace
innerhalb der Block-Interaktionsreichweite, auch beim Rechtsklick in die Luft. Nur vollständige
Wasserquellen (`level=0`) passen; fließendes Wasser und wassergetränkte Fremdblöcke passen nicht.
Bei `place` liegt der Startblock unmittelbar neben der angeklickten Blockseite; ausschließlich
`AIR`, `CAVE_AIR` und `VOID_AIR` sind freie Positionen. Andere ersetzbare Pflanzen oder Flüssigkeiten
werden nicht als Luft behandelt. Rechtsklick auf die Oberseite ergibt eine Plattform eine
Blockhöhe über dem angeklickten Träger.
Positionen, deren Blockvolumen mit einer lebenden Entity kollidiert, werden übersprungen;
nahe Entities außerhalb des eigenen Folia-Regionsbesitzes führen ebenfalls zur Verweigerung.

## Zwei Testkonfigurationen

```yaml
temporary_ice_wand:
  material: STICK
  Mechanics:
    temporary_blocks:
      mode: replace
      material: ICE
      replace_materials: [WATER]
      shape: platform
      size: 5
      block_limit: 25
      duration: 15
      cooldown: 5
      uses:
        max: 50
        on_empty: keep
        lore: '<gray>Nutzungen: <white>{uses}/{max}'
      worlds:
        allow: [farmwelt]

temporary_slime_wand:
  material: STICK
  Mechanics:
    temporary_blocks:
      mode: place
      material: SLIME_BLOCK
      shape: platform
      size: 3
      block_limit: 9
      duration: 10
      cooldown: 3
      uses:
        max: 50
        on_empty: keep
      worlds:
        allow: [farmwelt]
      # Optional: muss ein Job des installierten JobSystems sein.
      # requires:
      #   job: baumeister
      #   min_level: 20
      #   min_prestige: 0
      #   message: '<red>Baumeister Level <level> benötigt.'
```

Direkt ladbare Datei:
[`TEMPORARY_BLOCKS_CONFIG_EXAMPLE.yml`](../../src/main/resources/examples/TEMPORARY_BLOCKS_CONFIG_EXAMPLE.yml).
Für einen Linien-Test `shape: line` und beispielsweise `size: 7`, `block_limit: 7` verwenden.

## Zulässige Blöcke und Schutz

Version 1 beschränkt sich auf feste, nicht interaktive Vanilla-Baublöcke ohne Gravitation und
ohne zustandsabhängige Mechanik sowie einfache Achsenblöcke wie Baumstämme. Ausgeschlossen sind
negative Härte, TileStates/Container, mehrteilige/angehängte Blöcke, Türen/Betten, Redstone-
Bauteile, Wachstum/Alter/Waterlogging sowie insbesondere TNT, Redstoneblöcke, Schwämme,
befallene Blöcke, Sculk/Katalysatoren und knospende Amethyste. Quellwasser ist als zusätzlicher
Originalzustand für Ersetzungen zugelassen. Die statische Materialprüfung beim Laden wird durch
die Positionsprüfung vor dem Eingriff ergänzt.

Nexo-Blöcke und Furniture werden anhand der Nexo-APIs erkannt; auch ein ausdrücklich
freigegebenes Vanilla-Trägermaterial ermöglicht keinen Zugriff. Bereits vorhandene eigene
CustomBlockData werden nicht übernommen. Eine Position gehört genau einem aktiven Vorgang;
Überlappungen verlängern dessen Dauer nicht und ändern seinen gesicherten Originalzustand nicht.

`PlacementSupport` bündelt Vanilla-/Materialprüfung, geladenen Regionsbesitz, Schutz und
`BlockCanBuildEvent`. `BlockStateAccess` prüft jede Position gegen die gemeinsame fail-closed
ProtectionQueries-Integration: tatsächliche Änderungsrechte, konservative PlotSquared-
Mitgliedschaft statt öffentlicher Use-Flags und WorldGuard Build/BLOCK_BREAK/BLOCK_PLACE.
Die Plot-Policy und ihre bewusst fehlenden eigenen Admin-Bypass-Nachbildungen entsprechen
`block_state`/`mob_pull`. Geschützte und ungeeignete Positionen werden einzeln übersprungen.

Vor dem Write erfolgen Schutz- und CanBuild-Prüfung. Anschließend wird die Position reserviert,
der temporäre Zustand ohne Physik geschrieben und ein echter synchroner `BlockPlaceEvent`
mit Original-BlockState, Player, Item und Haupthand ausgelöst. Der Event sieht den platzierten
Zustand. Abbruch, `canBuild=false`, späte Änderungen am Zustand oder eine zweite verweigerte
Schutzprüfung führen zur Wiederherstellung. Es gibt keinen künstlichen BlockBreakEvent für
das ersetzte Original und keine Drops für dessen Entfernung.

Die Interaktionsübergabe folgt `block_state`: Entscheidung an der abschließenden MONITOR-
Grenze, Unterdrückung von Vanilla-Block-/Itemnutzung und Doppelereignissen im selben Tick,
anschließend Commit einen Tick später. Vorher verweigerte Interaktionen werden nicht
übernommen. Nachträgliches Wiederfreigeben verwirft die Vormerkung. Eine erneute fremde
`setCancelled(true)`-Zuweisung nach den eigenen DENY-Werten ist durch die Bukkit-API nicht
unterscheidbar; MONITOR-Listener der eingesetzten Plugins müssen die Beobachter-Konvention
einhalten. Mehrere konkurrierende Rechtsklick-Mechaniken sollten nicht auf demselben Item liegen.

## Persistenz, Ablauf und Abbruch während einer Änderung

Die vollständigen Datensätze liegen über die bereits eingebundene Bibliothek `CustomBlockData`
in der **Chunk-PDC**, unter `nexoaddon:temporary_blocks` im jeweiligen Blockdatensatz. Es gibt
keine zusätzliche Flatfile-Datenbank und keinen ausschließlich flüchtigen Ablauftimer. Gespeichert
werden Versionsnummer, Vorgangs-UUID, Welt-UUID, X/Y/Z, vollständige originale und erwartete
BlockData-Strings, absoluter Ablaufzeitpunkt in UTC-Epoch-Millisekunden und ursprüngliche
JobSystem-Player-Placed-Klassifikation. Der Datensatz wird vor der Weltänderung geschrieben und
zurückgelesen. Die Bibliotheks-Schutzmarkierung verhindert automatisches Weglöschen.

Blockzustand und Datensatz gehören zum selben Chunk-Speicherzyklus. Ein Abbruch vor dessen
Speicherung verliert beide Änderungen. Wurde ein Zwischenzustand gespeichert, gilt beim Laden:

- Originalzustand plus Datensatz: Der Write wurde nicht ausgeführt oder schon zurückgerollt;
  Original bleibt erhalten, eigener Datensatz wird entfernt.
- Erwarteter temporärer Zustand plus passende Vorgangskennung: Frist weiter verwalten bzw.
  bei bereits abgelaufener Frist wiederherstellen.
- Anderer Zustand oder Nexo-/Furniture-Ersatz: Fremde Änderung unverändert lassen und nur
  die eigene Zuordnung entfernen.
- Fehlgeschlagener Restore: Datensatz und Ressourcensperre behalten und erneut versuchen.
  Unlesbare/falsche Positions-/Versions-/BlockData-Einträge bleiben gesperrt und werden geloggt;
  sie werden nicht durch Standardwerte ersetzt.

Auf geladenen Positionen laufen FoliaLib-Tasks am jeweiligen Ort. Lange Fristen werden spätestens
alle 60 Sekunden neu geprüft; fehlgeschlagene fällige Wiederherstellungen werden nach 20 Ticks
erneut versucht. Beim Chunk-Unload verschwindet nur der Speicherindex, nicht die PDC. Beim
Chunk-Load und beim Start für bereits geladene Chunks wird wieder aufgenommen. Fehlende Welten
oder entladene Chunks werden nicht erzwungen geladen. Ein Plugin-Reload lässt bereits aktive
Vorgänge weiterlaufen; Disable/Neustart entfernt nur Index und Tasks. Die Uhrzeit läuft offline weiter.

Wiederherstellung schreibt die gesicherte BlockData ohne Physik und entfernt die eigene
Persistenz erst nach exakter Bestätigung. Fremde Zustände werden nicht überschrieben. Wie bei
anderen Bukkit-Vergleichsverfahren kann ein fremdes Plugin, das direkt ohne Event denselben
Blockzustand wieder einsetzt und die eigene PDC unangetastet lässt, nicht erkannt werden.

Ein Vorgang kann beim Abbruch teilweise gesetzt sein; jede Position besitzt bereits ihren
eigenen vollständigen Datensatz. Es ist keine atomare Transaktion über mehrere Chunks oder
über Player-Daten und Chunk-Dateien. Bei einem harten Crash zwischen World-Commit und
Item-Abrechnung ist daher keine exakt einmalige Abrechnung garantiert. Die gespeicherten
Positionen bleiben unabhängig davon verwaltet und können keine abbaubaren Ressourcen liefern.
Welt-Backups müssen Regiondaten einschließlich Chunk-PDC konsistent sichern.

## Temporäre Positionen sind keine Ressourcen

Der gemeinsame Zugriff ist `TemporaryBlocks.isTemporary(Block)`. Der Speicherindex ist eine
Beschleunigung; auf dem besitzenden Regionsthread wird zusätzlich die PDC geprüft, auch vor
der verzögerten Start-Übernahme. Normales Abbauen wird auf LOWEST und erneut HIGHEST abgebrochen,
`dropItems=false` und Erfahrung `0` gesetzt. Temporäre Blöcke bleiben bis zum Ablauf stehen.
Die inspizierten Lyndara-JobSystem-Abbau-/Perk-Listener verwenden `ignoreCancelled=true` und
erzeugen daher weder Job-XP/-Coins noch Order-/Perk-Abbaufortschritt für diese Versuche.

BigMining, VeinMiner, Timber und AreaMining überspringen temporäre Ursprünge und Zusatzpositionen
vor ihrem direkten Abbaupfad. `Telekinesis.completeExtraBreak` sperrt sie zusätzlich vor Drops,
Inventargutschrift und dem Vanilla-Fallback. GlassBreaker, BetterMine-Bonusdrops und der direkte
Härte-Abbau haben dieselbe Sperre. Ein defensiver BlockDropItemEvent-Handler entfernt etwaige
Drop-Entities. BlockTransform/BlockState und WideHoe übernehmen ebenfalls keine temporären Ziele;
die direkten Eimerpfade dürfen sie nicht überschreiben.

Kolben werden abgewiesen, wenn eine temporäre Position verschoben oder durch einen verschobenen
Block belegt würde, einschließlich Slime-/Honey-Verbundlisten. Explosionen behalten temporäre
Positionen in der Welt; nur diese Positionen werden aus den Zerstörungslisten entfernt. Schmelzen,
Brennen, Fließen, Wachstum, Entity-Blockänderungen und Blockphysik an temporären Positionen werden
abgebrochen. Baum-/Düngelisten werden an diesen Positionen gefiltert. Eimer und normale Interaktionen
können sie nicht verändern. Andere Plugins mit ereignislosem `setBlockData`/`breakNaturally` müssen
den gemeinsamen Zugriff selbst beachten; deren direkte APIs lassen sich durch Bukkit-Events
nicht global abfangen.

Synthetische Place-Events können die vorhandene JobSystem-Player-Placed-Markierung berühren.
Die vorab gelesene Klassifikation wird deshalb erhalten; ursprünglich unmarkierte Positionen
werden wieder unmarkiert, vorhandene Markierungen bleiben erhalten. Neue Aktivierungen werden
bei vorhandenem, inkompatiblem JobSystem-Tracker verweigert. Bereits gespeicherte Blöcke werden
auch nach einem inkompatiblen optionalen API-Upgrade wiederhergestellt; verbleibende konservative
Job-Markierungen werden geloggt und müssen gegebenenfalls auf Staging bereinigt werden.

## Abrechnung und Verifikation

Ein Aktivierungslimit zählt nur nach Event und Weltvergleich erfolgreiche Positionen. Vor der
Abrechnung werden Vorgangskennung, persistierter Datensatz und erwarteter Zustand der erfolgreich
gemeldeten Positionen nochmals geprüft. Mindestens ein Erfolg: eine Nutzung und ein Cooldown.
Kein Erfolg: kein Verbrauch, kein Cooldown, kein Erfolgsfeedback. Die Nutzung wird zunächst auf
einem Item-Klon vorbereitet und nur am gebundenen Exemplar bestätigt. Ein synchroner Itemtausch
während der Place-Callbacks bricht ab und versucht, die eigenen Positionen wiederherzustellen.
Die verbleibende Ablaufverwaltung benötigt danach weder Spieler noch Item.

Language-Keys: `nexoaddon.temporary_blocks.success` (`{0}` = Blockanzahl), `.empty`, `.cooldown`
(`{0}` = Sekunden), mit optionalem LanguagePlayer und deutschem MiniMessage-Fallback.
DE/EN-SQL: [`temporary_blocks_languages.sql`](../../src/main/resources/temporary_blocks_languages.sql).

Geprüfter Bestand: `block_transform`, `BlockUtil`/ShiftBlock, `AreaMiningPlanner`, gemeinsame
Schutzabfragen, CustomBlockData, FoliaLib und sämtliche vorhandenen direkten Abbaupfade.
`multi_place` und `PlacementSupport` waren in diesem Checkout nicht vorhanden. Der neue
`PlacementSupport` wird auch von `block_state` für die gemeinsame Nexo-Erkennung verwendet.

Automatisierte Tests decken Ablauf, vollständige Wiederherstellung, Datensatz-Roundtrip,
Wiederaufnahme nach unterbrochenen Writes, Überlappungen, fremde Zwischenzustände, Retry bei
Restorefehlern, Material-/Geometriegrenzen, Ressourcensperren und erfolglose Abrechnung ab.
Sie verwenden zustandsbehaftete Bukkit-/PDC-Verträge, keinen gestarteten Minecraft-Server.

Ausgeführt am 19.11.2026 mit JDK 25 (Compiler-Release 21): vollständiger Modul-Build
`mvn -o -B clean verify`, **BUILD SUCCESS**, **295 Tests**, keine Fehler und keine
übersprungenen Tests. Davon sind **46 Tests** für diese Erweiterung neu. Die Chunk-/Scheduler-
Verdrahtung wurde zusätzlich über Service-Neustart, Unload, Fremdzustand und fehlgeschlagenen
Restore geprüft. `git diff --check` meldet keine Whitespace-Fehler. Im fertigen
`target/NexoAddon-1.17.0.jar` sind die neuen Klassen, die Beispieldatei und die Language-SQL
enthalten. Bestehende API-/JDK-Deprecation-Warnungen bleiben bestehen.

Vor Produktivbetrieb bleiben auf Staging zu prüfen:

- Beide Beispieldateien mit echtem Quellwasser-Raytrace, fließendem Wasser, Luft und belegten
  Positionen; Grenzen der Formen, Interaktionsreichweite und Kollision mit Spielern/Entities.
- Fremde/öffentliche/gemergte Plots, Straßen und WorldGuard-Deny/BYPASS; insbesondere fremde
  LOWEST/HIGHEST/MONITOR-Listener und abgebrochene BlockPlaceEvents ohne Verbrauch.
- Abbau mit Vanilla/Silk Touch/Fortune, BigMining/VeinMiner/Timber/AreaMining/Telekinesis sowie
  Job-XP, Coins, Orders, Perks und PlacedBlockTracker vor/nach der Wiederherstellung.
- Slime-/Honey-Kolbenketten, TNT/Creeper/Blockexplosionen, Eimer/Dispenser, Schmelzen und Physik.
- Chunk-Unload über die Frist hinweg, kompletter Serverneustart, Plugin-/Nexo-Reload, Welt-Unload,
  harter Abbruch beim Schreiben und erneute Wiederaufnahme aus tatsächlich gespeicherter Chunk-PDC.
- Folia-Regionsgrenzen und kompatible Schutz-/JobPlugins; Drop/Logout/Itemtausch, letzte Nutzung,
  gesperrte Welten/Jobs und Language-Ausgabe. Fehlgeschlagene Restores und quarantänisierte
  Datensätze anhand der Warnlogs prüfen; kein automatisches Überschreiben fremder Blöcke.
