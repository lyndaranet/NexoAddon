# Biome Locator

> Findet ein gewähltes Biom (`search`) oder listet alle Biome im Umkreis mit Entfernung (`scan`), ohne Chunks zu laden und ohne den Tick zu blockieren.

| | |
|---|---|
| **Config-Key** | `Mechanics.biome_locator` |
| **Gilt für** | Item |
| **Listener-Klasse** | `BiomeLocatorListener` (`items/biomes/`) |
| **Toggle/Sneak-Verhalten** | Rechtsklick startet; Shift + Rechtsklick wechselt den Modus (Item-PDC `nexoaddon:biome_locator_mode`) |

## Was macht sie?

Im Modus `search` öffnet Rechtsklick eine seitenweise Biom-Auswahl (nur Biome, die die Welt erzeugen kann und die `biomes.allow/deny` erlauben); Linksklick auf ein Biom startet die Suche. Im Modus `scan` startet Rechtsklick sofort einen Scan und zeigt danach pro gefundenem Biom den nächsten Treffer in einer schreibgeschützten Liste (Linksklick auf einen Eintrag zeigt Richtung, Entfernung, XZ). Außerhalb der erlaubten Welten kommt die Meldung `biome_locator.denied`. Das Ergebnis der Suche erscheint **einmalig** im Chat mit Himmelsrichtung, Entfernung und XZ; mit `compass: true` zeigt der Kompass des Spielers auf den Treffer.

Technik: Das Biom wird auf einem Raster (`step`) in Ringen von innen nach außen abgetastet, in Scheiben auf dem Scheduler des Spielers (höchstens `positions_per_tick` Punkte und `max_ms_per_tick` Millisekunden je Tick). Die Suche endet, sobald kein näherer Punkt mehr möglich ist. Es wird nie ein Chunk geladen oder erzeugt. Abgetastet wird auf der Höhe des Spielers (3D-Biome); Höhenunterschied zum Ziel wird deshalb nicht angezeigt.

## Wann einsetzen?

- Entdecker-Items im Shop („Finde die Kirschhain“)
- Event-Items mit `allow`-Liste (nur bestimmte Biome)
- Scan-Items für Überblick mit begrenzter Nutzung

## Konfiguration

| Key | Typ | Default | Beschreibung |
|---|---|---|---|
| `Mechanics.biome_locator.modes` | Liste | `[search, scan]` | Erlaubte Modi; die Reihenfolge ist die Umschaltreihenfolge |
| `...radius` | `int` | `2000` | Blöcke, hart 1–10000 |
| `...step` | `int` | `64` | Rasterabstand, 8–1024. `radius`/`step` darf höchstens 160 000 Punkte ergeben, sonst lädt die Mechanic nicht |
| `...cooldown` | `int` | `30` | Sekunden, 0–86400; startet mit der Suche |
| `...positions_per_tick` | `int` | `256` | 1–4096 |
| `...max_ms_per_tick` | `int` | `2` | 1–10 |
| `...compass` | `bool` | `false` | Kompass des Spielers auf das Ergebnis richten |
| `...biomes.allow` | Liste | leer = alle | Registry-Keys (`plains` = `minecraft:plains`, Datapack: `mypack:glacier`); unbekannte Keys laden die Mechanic nicht |
| `...biomes.deny` | Liste | leer | Hat Vorrang vor `allow` |
| `...uses`, `worlds`, `requires` | – | unbeschränkt | [MechanicLimits](../_limits.md). Eine Nutzung wird **nur abgezogen, wenn ein Ergebnis wirklich angezeigt wird** (Fund bzw. geöffnete Liste); Kein-Fund und Abbruch kosten nichts, der Cooldown läuft trotzdem |

Fehlerhafte Werte laden die Mechanic nicht (Warnung mit Item-ID, Pfad und Grund). Texte und Biomnamen (`nexoaddon.biome_locator.*`, `nexoaddon.biome.<name>`) stehen DE/EN in `languages.sql`; Datapack-Biome ohne Eintrag zeigen den Registry-Key.

## Beispiel

Vollständig: [`BIOME_LOCATOR_CONFIG_EXAMPLE.yml`](../../src/main/resources/examples/BIOME_LOCATOR_CONFIG_EXAMPLE.yml).

```yaml
test_biomfinder:
  material: COMPASS
  Mechanics:
    biome_locator:
      radius: 2000
      step: 64
      cooldown: 30
      compass: true
      biomes:
        deny: [the_void]
```

## Messung (Paper 26.1.2-74, Welt mit Seed, Koordinaten um 20 000, 0 geladene Chunks)

Zusätzlich zur Zahl der geladenen Chunks wurde mit einem `ChunkLoadEvent`-Zähler geprüft: bei allen Raster-Läufen 0 Events.

| Methode | Kosten | Chunks geladen |
|---|---|---|
| `World#getBiome(x,y,z)` | 9–12 µs je Punkt | 0 |
| `World#getComputedBiome(x,y,z)` | 10–12 µs je Punkt | 0 |
| `vanillaBiomeProvider().getBiome(...)` | 14–17 µs je Punkt | 0 |
| `World#locateNearestBiome` (Radius 6400) | 34 ms (Pilzinsel), 150 ms (Kirschhain), 266 ms (Ödland), **994 ms** (Eisstacheln), synchron | 0 |

Raster R=5000, step 32: 97 969 Punkte in 0,9–1,0 s. `locateNearestBiome` lädt zwar keine Chunks, blockiert aber den Hauptthread bis zu einer Sekunde und ist nicht abbrechbar; deshalb wird es **nicht** verwendet. Der Default (2000/64 = 3 969 Punkte) braucht ≈ 45 ms Rechenzeit, verteilt auf rund 23 Ticks. Die harte Obergrenze von 160 000 Punkten entspricht ≈ 1,8 s Rechenzeit, bei den Defaults ≈ 45 s Laufzeit. Nahe dem Spawn wich `getBiome` (gespeicherte Chunkdaten) in 27 von 289 Punkten von `getComputedBiome` (Generator) ab; die Suche nutzt `getBiome`, unter Folia aus Sicherheitsgründen `getComputedBiome`.

## Hinweise & Besonderheiten

- **Rechtsklick-Konflikte:** Der Rechtsklick wird abgebrochen (Platzieren/Interaktion unterbunden). Nicht gemeinsam mit [Timber](timber.md), [VeinMiner](veinminer.md), [BigMining](bigmining.md), dem [Magnet](magnet.md) (schaltet bei jedem Rechtsklick um) oder `item_storage` mit `open_trigger: right_click` auf demselben Item verwenden.
- Pro Spieler läuft höchstens eine Suche. Sie wird abgebrochen bei Quit, Weltwechsel, Tod, Slot-Wechsel, Wegwerfen, Hand-Tausch, Änderung des Items und Inventarklicks.
- Das Biom wird auf der Höhe des Spielers abgetastet: Höhlenbiome (Üppige Höhlen, Tropfsteinhöhlen) findet man nur, wenn man selbst in entsprechender Tiefe sucht.
- Ein Treffer liegt auf dem Raster (`step`), die Genauigkeit entspricht dem Rasterabstand.
- Folia: Das Abtasten läuft auf dem Scheduler des Spielers; ob `getComputedBiome` dort in jeder Region-Konstellation zulässig ist, wurde nicht getestet.
