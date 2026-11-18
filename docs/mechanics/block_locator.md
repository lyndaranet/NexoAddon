# Block Locator

`Mechanics.block_locator` startet mit einem Rechtsklick der Haupthand eine Suche nach dem nächsten
erlaubten Block. Die Actionbar zeigt Himmelsrichtung, Entfernung in Metern und den vorzeichenbehafteten
Höhenunterschied. Ein vollständiger Scan ohne Treffer wird ebenfalls gemeldet.

## Konfiguration

| Feld unter `Mechanics.block_locator` | Typ / Default | Gültiger Bereich / Bedeutung |
|---|---|---|
| `targets` | nicht leere String-Liste, Pflicht | Vanilla-Materialien (`BUDDING_AMETHYST`, `minecraft:amethyst_cluster`) oder exakte `nexo:<id>`-Referenzen |
| `radius` | Integer, `32` | `1..64`, horizontaler Radius in Blöcken |
| `vertical_range` | Integer, `16` | `0..128` Blockschichten ober- und unterhalb der Startschicht; `0` sucht nur auf der Startschicht |
| `positions_per_tick` | Integer, `512` | `1..4096`, Obergrenze untersuchter Positionen je Spieler und Tick, einschließlich verworfener Positionen am Zylinderrand |
| `cooldown` | Integer, `10` | `0..86400`, ganze Sekunden; hier keine Einheiten wie `10s` |
| `worlds.allow`, `worlds.deny` | String-Listen, leer | [MechanicLimits](../_limits.md); deny hat Vorrang, leere Listen erlauben alle Welten |
| `requires` | optionaler Abschnitt | Unverändert aus MechanicLimits: `job`, `min_level`, `min_prestige`, `message` |
| `uses` | optionaler Abschnitt | Unverändert aus MechanicLimits: `max`, `on_empty` (`destroy`, `keep`, `consume`), `lore` mit `{uses}`/`{max}` |

Vanilla-Materialnamen sind unabhängig von Groß-/Kleinschreibung; die optionalen Präfixe `minecraft:`
und `nexo:` sind kleingeschrieben. Nexo-IDs werden **exakt und unter Beachtung der Großschreibung**
gegen `NexoBlocks.blockIDs()` validiert und gegen die platzierte Block-Mechanic verglichen.
Ein Nexo-Block zählt niemals als sein Vanilla-Trägermaterial: `NOTE_BLOCK` findet ausschließlich
Vanilla-Notenblöcke. Bare Nexo-IDs, Furniture-IDs, reine Item-IDs, Luft und Nicht-Block-Materialien
sind keine gültigen Ziele. Leerzeichen um Zielnamen werden als Konfigurationsfehler gemeldet.

Ungültige Ziele, falsche Feldtypen oder überschrittene Suchgrenzen deaktivieren die gesamte Locator-Mechanic
des betroffenen Items. Die Warnung nennt Item-ID, `Mechanics.block_locator` und das Feld, bei Zielen den
Listenindex (z. B. `targets[0]`). Andere Mechanics desselben Items werden weiter geladen.

## Such- und Laufzeitverhalten

- Der Startpunkt bleibt die Spielerposition beim Klick. Blockmittelpunkte müssen horizontal innerhalb
  des Radius liegen (inklusive Rand). Y liegt innerhalb `floor(Start-Y) ± vertical_range`, begrenzt auf
  die gültigen Höhen der Welt. Gesucht wird also in einem Zylinder, nicht in einer Kugel oder einem Würfel.
- Die Auswahl verwendet die quadrierte euklidische 3D-Entfernung vom Startpunkt zum Blockmittelpunkt.
  Gleichstände entscheiden X, dann Y, dann Z aufsteigend, unabhängig von Chunk- oder Ausführungsreihenfolge.
  Richtung, Entfernung und Höhe der Anzeige beziehen sich auf die Spielerposition bei der Ausgabe.
- Nur zur Bearbeitung geladene Chunks werden gelesen. Der Scanner lädt/generiert keine Chunks und hält
  keine Tickets. Er prüft vor dem Einplanen und nochmals auf dem zuständigen Region-Thread, ob ein Chunk
  geladen ist. Ein ausgelassener Chunk wird nicht später erneut besucht. Die Suche bildet keinen atomaren
  Welt-Snapshot ab; Änderungen während des Scans können die erfassten Treffer beeinflussen.
- Es gibt höchstens eine Suche je Spieler. Chunk-Batches laufen mit FoliaLib auf dem Location-Scheduler,
  Spieler-/Inventarprüfung und Ausgabe auf dem Entity-Scheduler. Die Übergaben erfolgen mit mindestens
  einem Tick Verzögerung; das Budget ist eine Obergrenze, keine zugesicherte Auslastung pro Tick.
  Die Positionsiteration benötigt konstanten Speicher und erzeugt keine Liste des gesamten Suchvolumens.
- Logout, Weltwechsel, Tod, Slotwechsel, Handtausch, Drop und Änderungen am auslösenden Slot brechen ab.
  Inventarklicks und Drag-Aktionen brechen vorsorglich ebenfalls ab. Zusätzlich wird vor jedem Batch und
  jeder Ausgabe Online-Status, Welt, Slot und der vollständige Itemzustand geprüft.
  Eine UUID im Item-PDC (`nexoaddon:block_locator_item`) unterscheidet gleichartige Exemplare;
  sie wird beim nächsten Start erneuert. Nutzungs-Items als einzelne Exemplare ausgeben, da MechanicLimits
  den Nutzungsstand pro Stack speichert.
- `worlds`, `requires` und verfügbare `uses` werden vor dem Start und erneut während der Suche geprüft.
  Ein gültiger Start aktiviert sofort den Cooldown je Spieler und auslösender Item-ID. Kein Treffer,
  Abbruch oder ein verschwundenes Ziel erstattet diesen Cooldown nicht. Er bleibt beim Relog erhalten,
  solange das Plugin läuft; ein Neustart setzt ihn zurück. Ein zweites Item derselben ID umgeht ihn nicht.
- Nach Scanende wird der ausgewählte Block auf seinem Region-Thread erneut auf geladenen Chunk und
  passenden Zieltyp geprüft. Bei Verlust/Änderung erscheint `changed`, ohne Nutzungskosten.
  Anschließend erfolgen die letzte Spieler-/Itemprüfung und die Fundanzeige auf dem Entity-Thread.
  Wie bei anderen regionenübergreifenden Abläufen ist diese Übergabe keine atomare Sperre des Weltblocks.
- Eine Nutzung wird auf einer Itemkopie vorbereitet und ausschließlich nach erfolgreich versandter,
  nicht leerer Fund-Actionbar auf das weiterhin gehaltene Exemplar geschrieben. Kein Treffer, Abbruch,
  leere Übersetzung oder fehlgeschlagene Anzeige kostet keine Nutzung. Die Lore wird dabei durch
  MechanicLimits aktualisiert.

## Beispiele für die freigegebene Farmwelt

Die folgenden Weltnamen sind explizite Freigaben: `farmwelt`. Bei abweichenden Namen die Allowlist
anpassen; weitere Farmwelten nur nach Freigabe ergänzen. Beide vollständigen Beispiele stehen auch in
[`BLOCK_LOCATOR_CONFIG_EXAMPLE.yml`](../../src/main/resources/examples/BLOCK_LOCATOR_CONFIG_EXAMPLE.yml).

### Amethystsuche

```yaml
amethyst_locator:
  material: COMPASS
  itemname: "<light_purple>Amethystsucher"
  Mechanics:
    block_locator:
      radius: 24
      vertical_range: 12
      positions_per_tick: 512
      cooldown: 15
      targets: [BUDDING_AMETHYST, AMETHYST_CLUSTER]
      worlds:
        allow: [farmwelt]
      uses:
        max: 25
        on_empty: keep
        lore: "<gray>Funde: <white>{uses}/{max}"
```

### Konfigurierter Nexo-Block

`lyndara_crystal_ore` ist eine Beispiel-ID. Diese muss vor Verwendung als echter Nexo-Block eingerichtet
oder durch eine bereits vorhandene Block-ID ersetzt werden. Ein Item ohne Block-Mechanic reicht nicht.

```yaml
nexo_crystal_locator:
  material: COMPASS
  itemname: "<aqua>Kristallsucher"
  Mechanics:
    block_locator:
      radius: 32
      vertical_range: 16
      positions_per_tick: 1024
      cooldown: 20
      targets: ["nexo:lyndara_crystal_ore"]
      worlds:
        allow: [farmwelt]
      uses:
        max: 40
        on_empty: destroy
        lore: "<gray>Funde: <white>{uses}/{max}"
```

Optional im selben `block_locator`-Abschnitt: `requires: {job: graeber, min_level: 20}`.
Die Jobprüfung setzt das Lyndara-JobSystem mit geladenen Spielerdaten voraus.

## Wiederverwendung und Verifikation

Vor der Implementierung geprüft: `Signal.scanForReceivers`, Timber/VeinMiner, `BlockUtil.isConnectedToBase`,
`AreaMiningPlanner.areaOffsets`, BlockTransform/Growth sowie die eingebundene Nexo-Version **1.22.0-dev.7**.
Die vorhandenen Addon-Suchen bearbeiten verbundene Blöcke, Abbauflächen oder Furniture und besitzen keinen
passenden vollständigen, budgetierten Locator-Scan. `areaOffsets` materialisiert eine Abbaufläche; der
BlockTransform-Abgleich verwendet `equalsIgnoreCase` und Quellblock-Sonderregeln und passt daher nicht.
Die Nexo-JAR wurde über Klassenübersicht und `javap` geprüft: `NexoBlocks` liefert Erkennung und IDs;
`LocationUtils.blocksWithCustomData` erfasst nur Blöcke mit Custom-Daten und ist keine Vanilla-/Nächste-Suche.
`BlockHelpers` enthält keinen passenden Suchdienst. Wiederverwendet werden die Nexo-Block-API,
MechanicLimits und das bestehende optionale LanguagePlayer-/MiniMessage-Actionbar-Verfahren.

Automatisierte Tests: nächstes Ziel/3D-Abstand, fraktionaler Start, stabile Gleichstände, Radius-/Höhen-/Weltgrenzen,
Budget inklusive Fehlschlägen, negative Chunkkoordinaten, exakte Nexo-IDs und Vanilla-Trägertrennung,
Konfigurationsfehler, Kein-Treffer-Abschluss, Cooldown/Abrechnung, Chunk-Unload, Zielverlust, Scheduler-Zuständigkeit
und Abbruchbedingungen. Die mitgelieferten YAML-Beispiele werden ebenfalls eingelesen und geprüft.

Ausgeführt: vollständiger Modul-Build `mvn -B clean verify` mit Java 25 (Compiler-Release 21):
**176 Tests, 0 Fehler, 0 Fehlschläge, 0 übersprungen**, davon 26 Locator-Tests.
Das fertige Plugin liegt in `target/NexoAddon-1.17.0.jar`; der Build-Log liegt lokal in
`logs/block-locator-build.log`. Die bestehenden Deprecation-/JVM-Warnungen bleiben bestehen.

Offene Staging-Fälle (benötigen echte Server/Plugins):

- Paper und Folia: Regionengrenzen, Chunk-Unload während einer geplanten Regionaufgabe, gleichzeitige Spieler
  und maximale Suchgrenzen unter Last; Tickzeiten messen. Große vollständig geladene Bereiche können lange dauern.
- Echte Nexo-Note-/String-/Chorus-Blöcke gegen Vanilla-Trägermaterialien prüfen; die konkrete Produktions-ID
  und die tatsächlich freigegebenen Farmwelt-Namen einsetzen.
- Language-Datenbank mit [`block_locator_languages.sql`](../../src/main/resources/block_locator_languages.sql)
  bestücken und DE/EN, Richtungsschlüssel und Platzhalter prüfen; Fallback ohne Language-Plugin testen.
- JobSystem mit erfüllten/nicht erfüllten Voraussetzungen sowie `uses.on_empty` mit echten Item-NBTs,
  Inventarsynchronisierung, Relog und Neustart prüfen. Bukkit-Eventfreigaben für Luft- und Block-Rechtsklick testen.
