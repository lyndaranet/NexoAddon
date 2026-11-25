# Area Plant

> Aussaat-Handschuh / Setzlingsbeutel: Rechtsklick auf Boden pflanzt Saatgut oder Setzlinge aus dem Inventar im Quadrat um den Klickpunkt.

| | |
|---|---|
| **Config-Key** | `Mechanics.area_plant` |
| **Gilt für** | Item (Haupthand) |
| **Listener-Klasse** | `AreaPlantListener` (Planung in `AreaPlantPlanner`, Setzen im [PlacementService](../placement_service.md)) |
| **Bedienung** | Rechtsklick auf passenden Boden oder auf eine junge Pflanze (steht für ihren Boden) |

## Was macht sie?

Vom Klickpunkt aus wird ein Quadrat mit `radius` (0–4, bis 9x9) abgesucht, Mitte zuerst, dann nach Abstand. Jede Säule wird einzeln geprüft: freier Block (Luft) über einem Boden, der für das Saatgut erlaubt ist (innerhalb von `height_tolerance` nach oben oder unten, gleiche Höhe zuerst). Gepflanzt wird nur, wo Vanilla es erlauben würde: Boden plus freier Block darüber, das Licht wird nicht geprüft. Die Pflanzungen laufen durch den PlacementService (Entity-Prüfung, Schutz, `AddonMultiPlaceEvent`, CoreProtect-Logging, Abbuchung nach dem Setzen). Reicht das Saatgut nicht, wird so weit gepflanzt wie es reicht (Mitte zuerst) und die Meldung nennt die Anzahl.

Saatgut-Auflösung (`seed_source`): `offhand` (nur Nebenhand), `first_hotbar` (erstes passendes Saatgut von links in der Hotbar, eine Sorte pro Klick), `mixed` (alle passenden Sorten aus dem ganzen Inventar und der Nebenhand, reihum je Feld). Saatgut, das schon die Sorte bestimmt, wird nur aus dem jeweiligen Bereich abgebucht.

Standardtabelle: `WHEAT_SEEDS`→`WHEAT`, `CARROT`→`CARROTS`, `POTATO`→`POTATOES`, `BEETROOT_SEEDS`→`BEETROOTS`, `PUMPKIN_SEEDS`→`PUMPKIN_STEM`, `MELON_SEEDS`→`MELON_STEM` (alle auf `FARMLAND`), `NETHER_WART` auf `SOUL_SAND`, alle `*_SAPLING` auf `DIRT`, `GRASS_BLOCK`, `PODZOL`, `COARSE_DIRT`, `ROOTED_DIRT`, `MOSS_BLOCK`, `MUD`.

## Wann einsetzen?

- Aussaat-Handschuh: Felder in einem Klick bestellen
- Setzlingsbeutel: Aufforstung im Raster (`spacing: 2`)
- Eine Sichel mit Ernte, Nachpflanzen und Aussaat in einem Item

## Konfiguration

| Key | Typ | Default | Beschreibung |
|---|---|---|---|
| `radius` | int | `1` | 0–4 (bis 9x9) |
| `max_blocks` | int | ganze Fläche | Obergrenze pro Klick, 1 bis Fläche |
| `height_tolerance` | int | `0` | 0–2 |
| `spacing` | int | `1` | 1 = jedes Feld, 2/3 = nur jedes 2./3. Feld im Raster |
| `plants.<seed>.plant` / `.soil` | Abschnitt | – | Ergänzt oder überschreibt Einträge der Standardtabelle. Schlüssel = Saatgut (Vanilla-Item oder `nexo:<exakte id>`), `plant` = Vanilla-Block, `soil` = Liste erlaubter Böden (Default je nach Pflanze) |
| `plants_only` | Liste | alle | Einschränkung: Saatgut-Items sowie die Gruppen `saplings` und `crops` |
| `seed_source` | String | `first_hotbar` | `offhand`, `first_hotbar`, `mixed` |
| `till` | bool | `false` | Erde, Gras und Pfad vorher zu Ackerland machen, wenn das Saatgut Ackerland braucht (nur mit Baurecht; wird zurückgesetzt, wenn nicht gepflanzt wurde) |
| `till_durability` | int | `1` | Haltbarkeit pro gehackter Fläche, falls das Item Haltbarkeit hat |
| `uses_per` | String | `activation` | `activation` oder `plant` (verlangt `uses`) |
| `cooldown` | Zeit | `0` | persistent im Spieler-PDC |
| `sound`, `particle` (+ `_color`) | – | keine | bei Erfolg |
| `messages.<name>` | MiniMessage | Language-DB | `planted`, `partial`, `no_soil`, `no_seed`, `cooldown`, `empty`; leer = aus |
| `uses`, `worlds`, `requires`, `conditions.sets` | – | – | Gemeinsame [MechanicLimits](../_limits.md) |

## Beispiel

```yaml
aussaat_handschuh:
  material: LEATHER
  Mechanics:
    area_plant:
      radius: 1
      seed_source: first_hotbar
      plants_only: [crops]
      uses:
        max: 16
setzlingsbeutel:
  material: BUNDLE
  Mechanics:
    area_plant:
      radius: 2
      spacing: 2
      seed_source: mixed
      plants_only: [saplings]
      uses:
        max: 8
```

Vollständig mit Testitems: [AREA_PLANT_CONFIG_EXAMPLE.yml](../../src/main/resources/examples/AREA_PLANT_CONFIG_EXAMPLE.yml).

## Hinweise & Besonderheiten

- **Kombination mit Ernte:** `area_plant` ist die einzige Rechtsklick-Mechanic, die zusammen mit [Area Harvest](area_harvest.md) und [Auto Replant](auto_replant.md) am selben Item stehen darf. Priorität im Code: Ein Klick auf einen Block, der in `area_harvest.crops` steht (reif oder nicht), gehört der Ernte; jeder andere Klick auf Boden gehört dem Pflanzen. Nie beides bei einem Klick. Auto Replant pflanzt wie bisher während der Ernte nach.
- **Rechtsklick-Konflikte:** Andere Rechtsklick-Mechanics (`growth`, `block_transform`, `block_state`, `temporary_blocks`, `special_sponge`, `builder_wand`, `random_place` usw.) am selben Item lehnt der Loader mit Warnung ab; `area_plant` wird dann nicht geladen.
- **Kosten:** Nutzung, Cooldown und Hacken-Verschleiß erst nach erfolgreichem Pflanzen. Kein Boden oder kein Saatgut: Meldung, keine Kosten. Bei `uses_per: plant` wird die Zahl der Pflanzungen auf die verbleibenden Nutzungen begrenzt.
- **Mixed:** Die Sorten werden reihum verteilt; passt eine Sorte nicht auf den Boden einer Säule, kommt die nächste passende dran.
- **Das Item wird nie als Block gesetzt**, auch wenn sein Trägermaterial platzierbar wäre.
