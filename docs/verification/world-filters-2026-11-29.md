# Pruefbericht: Welt- und Plotfilter (2026-11-29)

## Ursache

Die lokal versionierten Ring-Configs und die lesend geprueften Kopien auf acht laufenden Servern enthielten weder eine Farmwelt-Allowlist fuer `jubi_jade_magnet_talisman` noch `plot_only` fuer `bp_talisman_magnet`. Die Beschreibung in der Lore wurde vom Code nicht als Bedingung ausgewertet. Commit `8b3b99f` hat Trusted-Plots standardmaessig freigeschaltet und damit die fehlende Jade-Einschraenkung sichtbar gemacht. Der Magnet hatte ausserdem keine Auswertung von `worlds`.

Die Weltnamen wurden nicht geraten: Auf dem Farmserver, der Lobby und Eventservern heisst die Hauptwelt jeweils `world`; die produktive Plotwelt heisst `plotworld`. Die Gruppen `@farmwelt` und `@plotwelt` pruefen deshalb die manuell gesetzte lokale Kennung `server_name` aus `NexoAddon/server.yml` und den Weltordnernamen gemeinsam. Fuer die direkte Citybuild-Freigabe vergleichen die reservierten Selektoren `citybuild` und `citybuild-*` die jeweilige Serverkennung exakt. Andere Weltnamen behalten ihre bisherige Bedeutung. Ein Identitaetseintrag in der allgemeinen config.yml wird ignoriert. Es gibt keine Ableitung aus installierten Plugins, Hostnamen oder Pfaden.

## Korrekturen

- Jade: `worlds.allow: ['@farmwelt']` und `wilderness_only: true`.
- Glutpakt: `worlds.allow: [citybuild, citybuild-dev]`. Die allgemeine Citybuild-Regel verlangt automatisch eigenes/getrustetes Plot, ohne eigene Plot-Schalter.
- Gemeinsam fuer Mechanics: `server_name: citybuild` oder `citybuild-*` aktiviert den Owner-/Trusted-Default. Nur die ausdrueckliche Item-Ausnahme `worlds.allow_everywhere: true` hebt diese Aktivierungsregel auf; Welt-/Serverfilter gelten weiter. Kein weiterer Server-Schalter ist erforderlich.
- Magnet: Welt-/Plotfilter werden kombiniert und bei jedem Lauf erneut geprueft; ein gesperrter Ring blockiert keinen nachfolgenden erlaubten Magneten.
- Drei weitere Item-Filter auf die echte Farmwelt-Gruppe korrigiert: Duengerbeutel, Wachstumskugel, Erzpendel.
- Fehlerhafte Weltfilter werden gesperrt statt als uneingeschraenkt behandelt.
- BedrockBreak/SpawnerBreak: echte PlotSquared-Gebietserkennung statt des hart codierten Weltordners `Plots`; Schutzabfragen des Bedrock-Timers erfolgen im Server-Task.

## Erwartetes Verhalten

| Bereich | Jade | Glutpakt |
|---|---|---|
| Farmserver: world / world_nether / world_the_end / customfarm | erlaubt | gesperrt |
| PlotSquared-Plot: Owner oder Trusted | gesperrt | erlaubt |
| Fremder Plot ohne Zugriff | gesperrt | gesperrt |
| Plotstrasse oder unbeanspruchter Plot | gesperrt | gesperrt |
| Lobby/Event: gleichnamige world | gesperrt | gesperrt |
| Customfarm-Hub | gesperrt | gesperrt |

## Gesamter Konfigurationsbestand

- 161 YAML-Dateien ausserhalb des Asset-/Library-Bestands gelesen, 2594 Item-Definitionen.
- 8 Magnete und 6 Weltfilter-Abschnitte geprueft.
- Keine YAML-Lesefehler, keine doppelten YAML-Keys innerhalb einer Datei, keine fehlerhaften Welt-/Plotfilter nach der Korrektur.
- Keine doppelte Definition der betroffenen Ringe oder der drei weiteren eingeschraenkten Items.
- Die tatsaechlichen Ring-Configs stimmen fuer alle getesteten Schalter mit `magnet-world-regression.yml` ueberein.
- Nordlicht-XP-Amulett und allgemeine Testmagnete erhalten keine unbeworbene zusaetzliche Weltbeschraenkung.

## Weitere Fundstellen: doppelte Item-IDs

Diese bestehenden Doppeldefinitionen betreffen nicht den Ringfehler. Ihre Reihenfolge kann beeinflussen, welche Definition Nexo verwendet. IDs und Referenzen wurden nicht eigenmaechtig umbenannt.

| Item-ID | Dateien unter !nexo_files |
|---|---|
| `flamingo` | `items/armor/hats.yml`; `items/furniture/player/mixed.yml` |
| `field_scarecrow` | `items/furniture/crafting/barn_farm.yml`; `items/furniture/player/autumn_field.yml` |
| `weather_vane` | `items/furniture/crafting/barn_farm.yml`; `items/furniture/player/farmer.yml` |
| `torch` | `items/furniture/player/camping.yml`; `items/furniture/player/mixed.yml` |
| `backpack` | `items/furniture/player/camping.yml`; `items/scenes/scenes_icons.yml` |
| `fisherman_boat` | `items/furniture/player/mixed.yml`; `items/scenes/scenes_icons.yml` |
| `fisherman_stand` | `items/furniture/player/mixed.yml`; `items/scenes/scenes_icons.yml` |
| `alchemist_potions` | `items/furniture/player/mixed.yml`; `items/scenes/scenes_icons.yml` |
| `log` | `items/furniture/player/mixed.yml`; `items/icons/rpg_quest_items_vol.1.yml` |
| `crafting_table` | `items/furniture/player/mixed.yml`; `items/icons/block_icons.yml` |
| `arrow_left_icon` | `items/icons/colorful_icons_pack.yml`; `items/icons/default_icons.yml` |
| `arrow_right_icon` | `items/icons/colorful_icons_pack.yml`; `items/icons/default_icons.yml` |
| `book_icon` | `items/icons/colorful_icons_pack.yml`; `items/icons/default_icons.yml` |
| `chest_icon` | `items/icons/colorful_icons_pack.yml`; `items/icons/default_icons.yml` |
| `info_icon` | `items/icons/colorful_icons_pack.yml`; `items/icons/default_icons.yml` |
| `lock_icon` | `items/icons/colorful_icons_pack.yml`; `items/icons/default_icons.yml` |
| `skull_icon` | `items/icons/colorful_icons_pack.yml`; `items/icons/default_icons.yml` |
| `emerald_axe` | `items/icons/pixelmine_mythic_relics.yml`; `items/sets/emerald_set.yml` |
| `emerald_god_sword` | `items/rifts/rifts_armor_weapons.yml`; `items/weapons.yml` |

## Validierung und Aktivierung

`mvn -o -B package`: 1.138 Tests erfolgreich, keine Fehler. Die tatsaechlichen Jade-/Glutpakt-Configs stimmen fuer Aktivierung, Welt-/Plotfilter, Radius und Zuggeschwindigkeit mit den getesteten Fixtures ueberein.

Die Regressionstests laden die Ring-Mechanics ueber den echten Loader und pruefen Besitzer/Trusted/Besucher, Strassen, gleiche Weltnamen auf verschiedenen Serverrollen, beide Inventarreihenfolgen, Weltwechsel, XP und defekte Filter. `CitybuildActivationTest` prueft die allgemeinen Defaults ohne Item-Schalter, echte Helm-/Boots-Loader, fehlendes PlotSquared und die ausdrueckliche Ausnahme bei weiterhin wirksamen Welt-/Serverfiltern. Magnettests pruefen zusaetzlich fremde Zwischenplots und Strassen bei erlaubten Start-/Zielplots. Bukkit-/PlotSquared-Abfragen sind Testdoubles; ein Live-Clienttest des neuen Builds ist separat.

Fuer die Aktivierung muessen die neue NexoAddon-JAR, die drei geaenderten Item-YAMLs und die lokale server.yml mit passendem server_name auf jeder Serverinstanz gemeinsam ausgerollt werden. Dieser Prueflauf hat die Serverdateien nur gelesen und keinen Restart oder Reload ausgeloest.
