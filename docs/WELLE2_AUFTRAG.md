# NexoAddon – Auftrag „Mechanics Welle 2“ (autonom abarbeiten)

Dieser Auftrag wird **vollständig und ohne Rückfragen** abgearbeitet. Es gibt niemanden, der zwischendurch antwortet.
Lies zuerst die Abschnitte A–C komplett, dann arbeite die Phasen 0–6 der Reihe nach ab.

---

## A. Arbeitsregeln für den autonomen Lauf

1. **Keine Rückfragen.** Wenn etwas unklar ist, triff die Entscheidung, die am besten zum bestehenden Code und zu den
   bestehenden Mechanics passt, und trage sie in `WELLE2_PROGRESS.md` unter „Entscheidungen“ ein (Was, Warum, Alternative).
   Wenn etwas technisch nicht wie beschrieben geht, baue die nächstbeste saubere Lösung und dokumentiere die Abweichung.
   Brich nie ab, nur weil ein Detail offen ist.
2. **Fortschrittsdatei.** Lege zu Beginn `WELLE2_PROGRESS.md` im Repo-Root an (oder lies sie, falls sie schon existiert,
   und setze genau dort fort, wo zuletzt aufgehört wurde). Sie enthält:
   - Checkliste aller Phasen und ihrer Unterpunkte (abhaken, sobald erledigt)
   - Ergebnisse der Bestandsaufnahme aus Phase 0 (Pfade, Build-Befehl, Muster)
   - Entscheidungen und Abweichungen
   - Offene Punkte für den Menschen (nur Dinge, die wirklich manuell nötig sind, z. B. Ingame-Test)
   Aktualisiere sie nach jedem abgeschlossenen Unterpunkt, damit ein abgebrochener Lauf sauber fortgesetzt werden kann.
3. **Git.** Gearbeitet wird ausschließlich auf dem bestehenden Branch `feature/new-mechanics`. Keinen neuen Branch
   anlegen. Ist ein anderer Branch ausgecheckt, auf `feature/new-mechanics` wechseln (vorher prüfen, dass keine
   uncommitteten fremden Änderungen verloren gehen; falls doch welche da sind, nicht anfassen, sondern trotzdem auf
   diesem Stand weiterarbeiten und es in der Fortschrittsdatei notieren). Committe nach jeder abgeschlossenen Phase mit
   einer klaren Nachricht (z. B. `feat(item_seal): ...`). Nicht pushen, nichts force-pushen, keine History umschreiben,
   keine anderen Branches anfassen.
4. **Build bleibt grün.** Nach jeder Phase muss das Projekt kompilieren. Schlägt der Build fehl, zuerst beheben, dann
   weiter. Fehlschläge in Code, der nicht zu diesem Auftrag gehört, nicht „reparieren“, sondern in der Fortschrittsdatei
   notieren.
5. **Schlanke Verifikation.** Pro Phase reicht: kompiliert, und vorhandene schnelle Unit-Tests laufen weiterhin durch
   (falls es sie gibt). Keine langen Testläufe, keine umfangreichen neuen Test-Suiten, kein Server-Start-Marathon.
   Falls es im Repo bereits einen schnellen, automatisierten Ladetest gibt, darf er laufen.
6. **Bestehendes Verhalten nicht ändern.** Bestehende Mechanics dürfen nur dort angefasst werden, wo dieser Auftrag es
   ausdrücklich verlangt (Konfliktlisten, gemeinsame Helper auslagern). Ausgelagerter Code muss sich identisch verhalten.
7. **Keine Platzhalter.** Kein „TODO: später implementieren“ für Funktionen aus diesem Auftrag. Alles, was beschrieben ist,
   wird fertig gebaut. Wenn eine Teilfunktion bewusst entfällt, steht das mit Grund in den Entscheidungen.
8. **Keine Fremdnamen** von anderen Servern, Mods oder Plugins in Code, Doku, Lore oder Item-IDs (Ausnahme: technische
   Soft-Dependencies wie CoreProtect, ProtectionLib, PlotSquared, WorldGuard in Code und Entwickler-Doku).

---

## B. Gemeinsame Regeln für alle neuen Mechanics

- **Struktur:** Mechanics liegen in `src/main/java/zone/vao/nexoAddon/items/mechanics/`, geladen werden sie in
  `src/main/java/zone/vao/nexoAddon/utils/ItemConfigUtil.java` über eine eigene `load<Name>Mechanic`-Methode.
  Stil, Benennung und Aufbau der neueren Mechanics übernehmen (repair, container_sort, special_sponge, block_locator,
  damage_guard, area_harvest, auto_replant, material_counter, temporary_blocks).
- **Limits:** `uses`, `worlds`, `requires` immer über den vorhandenen Helper `MechanicLimits`
  (`fromSection`, `isAllowedFor(player)`, `tryUse(item)`, `init`, `refreshLore`). Keine eigenen Zähler oder Welt-Checks.
  Nutzungen und Cooldown erst abbuchen, wenn die Aktion wirklich erfolgreich war. Abbruch oder Ablehnung kostet nichts.
  `conditions.sets` und die gemeinsame Slotprüfung nutzen, wo die neueren Mechanics das auch tun.
- **Cooldowns:** wie bei den neueren Mechanics im Spieler-PDC (persistent). Zeitangaben: Zahl = Sekunden oder `5s`/`2min`,
  vorhandenen Zeit-Parser nutzen.
- **Config fail-closed:** Ungültige Werte oder unbekannte Felder deaktivieren nur diese Mechanic an diesem Item,
  Warnung im Log mit Item-ID und genauem Pfad (z. B. `Mechanics.item_seal.targets.allow[2]`).
- **Listen:** Vanilla-Material ohne Präfix oder mit `minecraft:`, Nexo immer als `nexo:<exakte id>` (case-sensitive,
  beim Laden gegen Nexo prüfen). Ein Nexo-Item/-Block zählt nie als sein Trägermaterial.
- **Texte:** alle Spielermeldungen aus der Language-DB, Keys `nexoaddon.<mechanic>.<name>`, DE und EN in `languages.sql`
  (Platzhalter-Format wie bei den bestehenden Einträgen). Wo sinnvoll je Item per `messages.<name>` überschreibbar,
  leerer String = Meldung aus.
- **Schutz:** alles, was Welt oder Blöcke verändert, prüft jede Position einzeln über den vorhandenen Weg
  (ProtectionLib + PlotSquared/WorldGuard, `BlockStateAccess`). Ein Item ersetzt nie ein Recht. Nie Chunks laden.
- **Rechtsklick-Konflikte:** neue Rechtsklick-Mechanics in die bestehende Konfliktliste eintragen (siehe
  special_sponge/area_harvest), damit der Loader unverträgliche Kombinationen am selben Item mit Warnung ablehnt.
- **Flexibilität:** jede Mechanic rein über Config auf beliebige Nexo-Items anwendbar. Keine hartkodierten Item-IDs,
  Weltnamen oder Materialien außer sinnvollen Defaults. Erweiterbare Teile über Interface + Registry statt `switch`.
- **Doku pro Mechanic:** eine Doku-Seite (Markdown) dort, wo die bestehenden Mechanic-Dokus im Repo liegen, im gleichen
  Aufbau wie die Timber- bzw. special_sponge-Doku: Kurzbeschreibung, Steckbrief-Tabelle (Config-Key, Gilt für,
  Klassen, Verhalten), Was macht sie?, Wann einsetzen?, Konfiguration als Tabelle, YAML-Beispiele,
  Hinweise & Besonderheiten. Eintrag in der Übersicht (README der Mechanics-Doku) und in der `requires`-Liste der
  Limits-Seite.
- **Beispiele/Testitems:** pro Mechanic eine `<MECHANIC>_CONFIG_EXAMPLE.yml` und Testitems mit Präfix `test_` dort,
  wo die bestehenden Beispiele bzw. test_-Items liegen. Testitems bekommen eine Lore, die erklärt, wie man sie testet.

---

## C. Reihenfolge

| Phase | Inhalt |
|-------|--------|
| 0 | Bestandsaufnahme + Fortschrittsdatei (Branch `feature/new-mechanics`) |
| 1 | `item_seal` (Werkzeugschutz-Siegel, Bergungsmarke) |
| 2 | `PlacementService` + `builder_wand` (Baumeisterstab) |
| 3 | `random_place` (Bauwürfel) – nutzt PlacementService |
| 4 | `area_plant` (Aussaat-Handschuh, Setzlingsbeutel) – nutzt PlacementService + auto_replant-Logik |
| 5 | `measure` (Messstab) |
| 6 | Abschluss: Gesamtprüfung, Doku, Changelog, Bericht |

---

## Phase 0 – Bestandsaufnahme

1. Sicherstellen, dass `feature/new-mechanics` ausgecheckt ist (kein neuer Branch), `WELLE2_PROGRESS.md` anlegen
   (bzw. fortsetzen).
2. Herausfinden und in der Fortschrittsdatei notieren:
   - Build-Befehl (Gradle/Maven) und ob es schnelle Tests gibt.
   - Wo die Mechanic-Doku-Markdowns liegen, wo die README/Übersicht und die Limits-Seite liegen.
   - Wo `*_CONFIG_EXAMPLE.yml` und `test_`-Items liegen.
   - Wo `languages.sql` liegt und welches Platzhalter-Format die Einträge nutzen.
   - Wie die Rechtsklick-Konfliktliste umgesetzt ist (Klasse/Methode).
   - Wie repair den Cursor-auf-Item-Klick erkennt.
   - Wie special_sponge/temporary_blocks Schutz pro Position prüfen und wie SpongeAbsorbEvent aufgebaut ist.
   - Wie auto_replant Saatgut auflöst und abbucht.
   - Wie Cooldowns im Spieler-PDC gespeichert werden und welcher Zeit-Parser genutzt wird.
   - Ob CoreProtect o. ä. bereits als (Soft-)Dependency eingebunden ist.
3. Einmal bauen, um sicherzugehen, dass der Ausgangsstand kompiliert. Ergebnis notieren.
4. Commit: `chore: welle 2 progress file`.

---

## Phase 1 – `item_seal` (Siegel auf Items anwenden)

**Zweck:** Ein Siegel-Item (z. B. Werkzeugschutz-Siegel, Bergungsmarke) wird wie das Reparaturkit angewendet:
Siegel auf dem Cursor, Linksklick (auch Shift-Linksklick) auf ein Ziel-Item in einem Inventar, Event wird abgebrochen.
Dabei wird eine Siegel-Ladung eines bestimmten Typs ins Ziel-Item geschrieben (PDC). Ein separater Listener setzt die
Wirkung später um. Siegel-Typen sind erweiterbar (Interface `SealType` + Registry).

**Klick-Erkennung:** Muster der `repair`-Mechanic übernehmen. Ein Item darf nicht `repair` und `item_seal` gleichzeitig
tragen (Loader warnt und lädt `item_seal` nicht). Ein Siegel darf nicht auf ein anderes Siegel angewendet werden.

**Typen:**
1. `break_guard`: Würde das Ziel-Item durch Haltbarkeitsverlust zerbrechen (PlayerItemDamageEvent), wird der Schaden so
   begrenzt, dass `leave_durability` (Default 1) übrig bleibt. Eine Ladung wird verbraucht, Sound + Meldung.
   Gilt für alle beschädigbaren Items mit positiver Maximal-Haltbarkeit. Prüfe, ob Nexo eigene Haltbarkeit separat
   abbucht, und decke das mit ab.
2. `soulbound`: Beim Tod wird das Item aus den Drops entfernt und beim Respawn zurückgegeben (ursprünglicher Slot, sonst
   freier Slot, sonst vor die Füße). Eine Ladung wird verbraucht. Bei keepInventory passiert nichts und nichts wird
   verbraucht. Absturzsicher: zurückzugebende Items zwischen Tod und Respawn serialisiert im Spieler-PDC
   zwischenspeichern und beim nächsten Respawn/Join ausliefern. In Welten, die laut `worlds` des Siegels gesperrt sind,
   greift die Wirkung nicht, nichts wird verbraucht, das Item droppt normal.

**Datenmodell am Ziel-Item:**
- PDC pro Typ: Ladungen (int) und die Nexo-ID des Siegels, das sie gesetzt hat.
- Regeln (worlds, leave_durability, Meldungen …) werden zur Laufzeit aus der Config des Siegels anhand dieser ID gelesen,
  damit Config-Änderungen auch für bereits gesiegelte Items gelten. Existiert die Siegel-ID nicht mehr, gelten die
  Defaults des Typs.
- Lore-Zeile am Ziel-Item (`target_lore`, Platzhalter `{charges}`), wie bei MechanicLimits per Klartext-Vergleich finden
  und aktualisieren, nicht per Index. Bei 0 Ladungen Zeile und PDC entfernen. Nach Nexo-Rebuild wiederherstellbar
  (refresh analog zu `MechanicLimits.refreshLore`).

**Config (`Mechanics.item_seal`):**
| Key | Default | Bedeutung |
|-----|---------|-----------|
| type | Pflicht | `break_guard` oder `soulbound` (Registry) |
| charges | 1 | Ladungen pro Anwendung |
| max_charges | 1 | Maximum dieses Typs am Ziel; erreicht = nicht anwenden, nichts verbrauchen |
| targets.allow / targets.deny | leer | Materialien, `nexo:<id>` oder Kategorien `tools`, `weapons`, `armor`, `damageable`, `any`; deny hat Vorrang |
| leave_durability | 1 | nur break_guard |
| xp_cost | 0 | Erfahrungspunkte pro Anwendung (wie repair) |
| target_lore | Typ-Default | MiniMessage-Zeile am Ziel, `{charges}` |
| apply_sound / trigger_sound | keiner | |
| messages.* | Language-DB | Overrides |
| uses / worlds / requires | – | MechanicLimits; ohne uses wird pro Anwendung 1 Siegel vom Stack verbraucht (wie repair) |

**Zusammenspiel prüfen und in der Doku festhalten:** Totem-Mechanic und Vanilla-Totem (kein Tod = kein Verbrauch),
Grab-/Death-Chest-Plugins (Listener-Priorität, keine doppelten Drops), Amboss/Schleifstein (bleiben PDC und Lore?).

**Beispielitems:** `werkzeugschutz_siegel` (break_guard, targets.allow [tools, weapons, armor]),
`bergungsmarke` (soulbound, targets.allow [any], worlds.deny [event]), dazu `test_item_seal_break`, `test_item_seal_soul`.

**Abschluss Phase 1:** Doku, Example-YAML, Testitems, Language-Keys, Build grün, Fortschritt abhaken,
Commit `feat(item_seal): ...`.

---

## Phase 2 – `PlacementService` + `builder_wand` (Baumeisterstab)

### Teil A: PlacementService (gemeinsamer Baustein)
Wiederverwendbarer Service für „Blöcke aus dem Inventar eines Spielers an Positionen setzen“. Wird in Phase 3 und 4
wiederverwendet, also generisch halten und kurz in einer Entwickler-Doku beschreiben (wofür, API, Nutzer).
- Eingabe: Spieler, Liste geplanter Platzierungen (Position + BlockData oder Nexo-Block-ID), Material-Quelle, Optionen.
- Prüfungen pro Position: Ziel ist Luft oder ersetzbar (Option `replace`: air | replaceable; Flüssigkeiten nur wenn
  erlaubt), kein Entity im Weg (Spieler, Mobs, Rüstungsständer, Item-Frames), Schutz/Baurecht, Welthöhen, Chunk geladen.
- Vor dem Setzen ein abbrechbares eigenes Event (z. B. `AddonMultiPlaceEvent`) mit der geplanten Liste, analog zum
  SpongeAbsorbEvent. Danach die Liste erneut validieren.
- Material-Abbuchung aus dem Spielerinventar (Slots 0–35, optional Nebenhand): Vanilla nur ohne Item-Metadaten,
  Nexo exakt per ID. Abbuchung und Platzierung atomar: lieber weniger setzen als Material ohne Block verbrauchen.
  Creative-Modus: nichts abbuchen.
- Nexo-Blöcke über die Nexo-API setzen, Vanilla über BlockData.
- Logging: Falls ein Block-Logging-Plugin mit API vorhanden ist (z. B. CoreProtect), als Soft-Dependency jede
  Platzierung mit Spielernamen loggen. Ohne Plugin entfällt das stillschweigend.
- Gültige Zustände: Zäune, Mauern, Glasscheiben usw. verbinden sich korrekt, keine unkontrollierten Physik-Ketten.
- Ergebnisobjekt: gesetzte Positionen und übersprungene Positionen mit Grund.
- Default-Denylist (überschreibbar): Container/BlockState-Blöcke (Truhen, Öfen, Shulker), mehrteilige Blöcke
  (Betten, Türen, hohe Pflanzen), Spawner, Kommandoblöcke, Bedrock, Barrieren.

### Teil B: builder_wand
Rechtsklick mit dem Stab auf eine Blockfläche setzt mehrere Blöcke des angeklickten Typs aus dem Inventar.

**Modi** (`modes`, Liste, erster = Startmodus; Umschalten per `switch_trigger`, Default `shift_left_click`; aktueller
Modus im Item-PDC, Actionbar-Meldung beim Umschalten, optionale Lore-Zeile `mode_lore` mit `{mode}`):
- `surface`: Erweitert die zusammenhängende Fläche gleichartiger Blöcke an der angeklickten Seite um eine Lage nach außen
  (Nachbarn über die 4 Kanten in der Flächenebene, Breitensuche, nächste zuerst, bis `max_blocks`).
  `surface_match`: `block` (gleiches Material) oder `state` (gleicher BlockState).
- `line`: setzt `length` Blöcke in Richtung der angeklickten Seite fort.
- `row`: setzt eine Reihe quer zur Blickrichtung, horizontal auf Höhe der angeklickten Fläche, `length` Blöcke,
  `row_anchor`: center | right | left.

**Config (`Mechanics.builder_wand`):**
| Key | Default | Bedeutung |
|-----|---------|-----------|
| modes | [surface] | |
| switch_trigger | shift_left_click | `none` = kein Umschalten |
| surface_match | block | |
| max_blocks | 16 | 1–256 |
| length | 8 | 1–64 (line/row) |
| row_anchor | center | |
| copy_state | true | BlockData des angeklickten Blocks übernehmen (Ausrichtung, Treppen, Halbstufen) |
| blocks.allow / blocks.deny | leer / Default-Denylist | erlaubte Quellblöcke |
| allow_nexo_blocks | false | |
| replace | air | air oder replaceable |
| fluids | false | in Wasser/Lava setzen erlauben |
| preview | true | Solange der Stab gehalten wird und auf einen Block gezielt wird, geplante Positionen per Partikel nur für diesen Spieler zeigen; gedrosselt (z. B. alle 4 Ticks), mit Punkt-Budget, ein gemeinsamer Task für alle Spieler |
| preview_particle | sinnvoller Default | Partikel ohne Zusatzdaten oder DUST mit Farbe |
| undo_seconds | 0 | > 0: Shift-Rechtsklick in die Luft macht die letzte Aktivierung innerhalb dieser Zeit rückgängig, nur noch unveränderte Blöcke; Material zurück ins Inventar; Nutzungen werden nicht erstattet |
| uses_per | activation | `activation` oder `block` |
| cooldown | 0 | |
| sound / particle | – | bei Erfolg |
| uses / worlds / requires / conditions.sets | – | |

**Verhalten:** Fehlt Material, so viel setzen wie vorhanden (nächste Positionen zuerst), Meldung mit Anzahl. Ist gar
nichts setzbar: passende Meldung, keine Kosten. Interaktive Blöcke (Truhe, Tür …) öffnen sich nicht, wenn der Stab etwas
setzen würde, sonst normales Verhalten. Das Stab-Item wird nie selbst als Block platziert.

**Beispielitems:** `baumeisterstab` (modes [surface, line, row], max_blocks 32, length 8, preview true,
undo_seconds 10, uses.max 500 mit uses_per block, Lore-Zeilen für Modus und Ladungen),
`test_builder_wand_surface`, `test_builder_wand_line` (unbegrenzt).

**Abschluss Phase 2:** Doku (Mechanic + Entwickler-Doku PlacementService), Example-YAML, Testitems, Language-Keys,
Konfliktliste, Build grün, Fortschritt abhaken, Commit `feat(builder_wand): ...`.

---

## Phase 3 – `random_place` (Bauwürfel)

Nutzt ausschließlich den PlacementService für Schutz und Abbuchung (keine zweite Implementierung).

**Zweck:** Rechtsklick mit dem Bauwürfel auf eine Blockfläche setzt an der angrenzenden Position (wie normales Platzieren)
einen zufälligen Block aus einer Palette und bucht ihn aus dem Inventar ab. Der Würfel selbst wird nie platziert.
Für abwechslungsreiche Wege, Wände und Dächer. Palette-Quellen erweiterbar über Interface.

**Palette (`palette.source`):**
- `hotbar` (Default): alle platzierbaren Blöcke in Slots 0–8 außer dem Würfel.
- `row`: eine Inventarzeile (`palette.row`: 1–3).
- `fixed`: Liste mit Gewichten, z. B.
  ```yaml
  palette:
    source: fixed
    entries:
      - { block: STONE_BRICKS, weight: 5 }
      - { block: CRACKED_STONE_BRICKS, weight: 2 }
      - { block: "nexo:mossy_path", weight: 1 }
  ```
  Auch hier wird aus dem Inventar abgebucht; fehlt ein Eintrag im Inventar, wird nur unter den vorhandenen gewürfelt.
- `palette.weight` (hotbar/row): `equal` oder `amount` (nach Stackmenge). Gleiche Blöcke in mehreren Slots = ein Eintrag.

**Config (`Mechanics.random_place`):**
| Key | Default | Bedeutung |
|-----|---------|-----------|
| palette.* | siehe oben | |
| orientation | player | gerichtete Blöcke wie beim normalen Platzieren ausrichten |
| random_rotation | false | gerichtete Blöcke zufällig drehen (nur gültige Zustände) |
| blocks.allow / blocks.deny | leer / Default-Denylist | |
| allow_nexo_blocks | true | |
| avoid_repeat | false | nicht zweimal hintereinander denselben Block, wenn die Palette mehr als einen Eintrag hat |
| cooldown | 0 | |
| sound | Platziersound des Blocks | optional eigener Sound |
| uses / worlds / requires / conditions.sets | – | |

**Verhalten:** Leere Palette = Meldung, keine Kosten. Fühlt sich wie normales Platzieren an (Handanimation, Platziersound,
Vanilla-Reichweite). Gewählter Block kurz in der Actionbar (per leerer Meldung abschaltbar).

**Beispielitems:** `bauwuerfel` (hotbar, weight amount, avoid_repeat true, unbegrenzt), `test_random_place_fixed`
(feste Palette mit Gewichten, random_rotation true).

**Abschluss Phase 3:** Doku, Example-YAML, Testitems, Language-Keys, Konfliktliste, Build grün, Fortschritt abhaken,
Commit `feat(random_place): ...`.

---

## Phase 4 – `area_plant` (Aussaat-Handschuh / Setzlingsbeutel)

Nutzt den PlacementService und die Saatgut-Auflösung von `auto_replant` (bei Bedarf in einen gemeinsamen Helper
auslagern, ohne das Verhalten von auto_replant zu ändern).

**Zweck:** Rechtsklick auf passenden Boden (oder die Luft/Pflanze direkt darüber) pflanzt im Quadrat um den Klickpunkt
Saatgut bzw. Setzlinge aus dem Inventar auf alle freien, passenden Bodenblöcke.

**Config (`Mechanics.area_plant`):**
| Key | Default | Bedeutung |
|-----|---------|-----------|
| radius | 1 | 0–4 (bis 9x9) |
| max_blocks | ganze Fläche | Obergrenze pro Klick |
| height_tolerance | 0 | 0–2 |
| spacing | 1 | 1 = jedes Feld, 2/3 = nur jedes 2./3. Feld im Raster |
| plants | Default-Tabelle | Saatgut → Pflanze + erlaubte Böden: WHEAT_SEEDS→WHEAT, CARROT→CARROTS, POTATO→POTATOES, BEETROOT_SEEDS→BEETROOTS, PUMPKIN_SEEDS→PUMPKIN_STEM, MELON_SEEDS→MELON_STEM (alle auf FARMLAND); NETHER_WART auf SOUL_SAND; alle *_SAPLING auf DIRT, GRASS_BLOCK, PODZOL, COARSE_DIRT, ROOTED_DIRT, MOSS_BLOCK, MUD; Nexo-Saatgut per `nexo:` mit eigener Zielpflanze |
| plants_only | leer | Einschränkung, z. B. nur Setzlinge |
| seed_source | first_hotbar | `offhand`, `first_hotbar` (erstes passendes Saatgut von links), `mixed` (alle passenden Arten nacheinander) |
| till | false | Erde/Grasblock vorher zu Ackerland machen, wenn nötig (nur mit Baurecht; Verschleiß `till_durability` am Item, falls es Haltbarkeit hat) |
| till_durability | 1 | |
| uses_per | activation | `activation` oder `plant` |
| cooldown | 0 | |
| sound / particle | – | |
| uses / worlds / requires / conditions.sets | – | |

**Verhalten:** Fehlt Saatgut, so weit pflanzen wie es reicht (Mitte zuerst, dann nach Abstand), Meldung mit Anzahl.
Kein Boden oder kein Saatgut: Meldung, keine Kosten. Nur pflanzen, wo Vanilla es erlauben würde (Boden + freier Block
darüber, Licht wird nicht geprüft). Pflanzungen laufen durch den PlacementService (Event, Schutz, Logging).

**Kombination:** `area_plant` mit `area_harvest` und `auto_replant` am selben Item ausdrücklich erlauben:
Klick auf eine reife Pflanze = Ernte, Klick auf freien Boden = Pflanzen. Eindeutige Priorität im Code, nie beide auf
denselben Klick. Andere Rechtsklick-Mechanics (growth, block_transform, temporary_blocks …) am selben Item ablehnen.
Auf den Doku-Seiten Area Harvest und Auto Replant einen Querverweis ergänzen.

**Beispielitems:** `aussaat_handschuh` (radius 1, first_hotbar, Feldfrüchte, uses.max 16, uses_per activation),
`setzlingsbeutel` (plants_only alle Setzlinge, spacing 2, radius 2, mixed, uses.max 8),
`test_area_plant_combo` (area_harvest + auto_replant + area_plant auf einer Sichel).

**Abschluss Phase 4:** Doku, Example-YAML, Testitems, Language-Keys, Konfliktliste, Build grün, Fortschritt abhaken,
Commit `feat(area_plant): ...`.

---

## Phase 5 – `measure` (Messstab)

**Zweck:** Messstab für Bauspieler. Zwei Klicks setzen Punkt 1 und Punkt 2 auf Blöcken. Die Actionbar zeigt Maße und
Volumen, ein Partikelrahmen um den Bereich ist nur für diesen Spieler sichtbar, solange er den Stab hält.
Verändert nichts an der Welt, lädt keine Chunks. `uses` wird abgelehnt (reines Anzeige-Werkzeug).
Vorbild für reine Anzeige: material_counter, block_locator.

**Bedienung (konfigurierbar):** `pos1_trigger` Default left_click auf Block (Block wird nicht abgebaut, Event abbrechen),
`pos2_trigger` Default right_click auf Block, `reset_trigger` Default shift_right_click in die Luft.
`target`: `block` (Default) oder `face` (Messpunkt ist der Block vor der angeklickten Seite).

**Anzeige-Platzhalter:** `<x>` `<y>` `<z>` (Kantenlängen inkl. Endblöcke), `<volume>`, `<area>` (x*z),
`<distance>` (Abstand der Mittelpunkte, 1 Nachkommastelle), `<blocks>` (Nicht-Luft-Blöcke, nur mit count_blocks),
`<pos1>`, `<pos2>`.
Ist nur Punkt 1 gesetzt: Live-Maße bis zum anvisierten Block (gedrosselt). Nach Punkt 2 optional Chat-Zusammenfassung.

**Config (`Mechanics.measure`):**
| Key | Default | Bedeutung |
|-----|---------|-----------|
| pos1_trigger / pos2_trigger / reset_trigger | siehe oben | |
| target | block | block oder face |
| max_range | 128 | maximale Kantenlänge, darüber Meldung statt Anzeige |
| outline | true | Partikelrahmen (nur Kanten) nur für den Spieler |
| outline_particle | sinnvoller Default | |
| outline_interval | 10 | Ticks |
| outline_max_points | 400 | Budget pro Update; bei großen Bereichen Punktabstand vergrößern |
| count_blocks | false | Nicht-Luft-Blöcke zählen, budgetiert über mehrere Ticks wie block_locator, nur geladene Chunks, max. `count_max_volume` (Default 32768) |
| chat_summary | true | |
| actionbar | `<gray>Maße: <white><x>×<y>×<z> <dark_gray>| <gray>Volumen: <white><volume>` | MiniMessage |
| messages.* | Language-DB | |
| worlds / requires / conditions.sets | – | |

**Zustand:** Punkte pro Spieler im Arbeitsspeicher, gelöscht bei Weltwechsel, Logout, Tod, Reload, Shutdown. Anzeige und
Rahmen nur, solange ein Messstab in der Haupthand ist. Ein gemeinsamer Task für alle Spieler.

**Beispielitems:** `messstab` (Standardbedienung, outline, count_blocks, chat_summary), `test_measure`.

**Abschluss Phase 5:** Doku, Example-YAML, Testitems, Language-Keys, Build grün, Fortschritt abhaken,
Commit `feat(measure): ...`.

---

## Phase 6 – Abschluss

1. **Gesamtprüfung gegen diesen Auftrag:** Jede Phase Punkt für Punkt durchgehen und in der Fortschrittsdatei abhaken.
   Fehlende Punkte jetzt nachziehen.
2. **Querprüfung:**
   - Alle neuen Mechanics in der Rechtsklick-Konfliktliste korrekt (inkl. erlaubter Kombination area_plant +
     area_harvest + auto_replant).
   - Alle neuen Language-Keys DE und EN in `languages.sql` vorhanden, keine doppelten Keys.
   - Alle Example-YAMLs sind gültiges YAML und nutzen nur Keys, die der jeweilige Loader wirklich liest.
   - Übersicht (README), Limits-Seite (`requires`-Liste) und Querverweise aktualisiert.
3. **Build** final grün, vorhandene schnelle Tests grün.
4. **Changelog** im Repo-Root als `WELLE2_CHANGELOG.md`, Format genau so (ohne Emojis, ohne Links, ohne Datum):
   ```
   Added
   * HEADING: Beschreibung
   Changed
   * HEADING: Beschreibung
   Removed
   * HEADING: Beschreibung
   ```
   (leere Kategorien weglassen)
5. **Bericht** am Ende von `WELLE2_PROGRESS.md`: was gebaut wurde, alle Entscheidungen/Abweichungen, und eine kurze
   Ingame-Testliste pro Mechanic (welches test_-Item, was ausprobieren, erwartetes Ergebnis) für den manuellen Test
   auf dem Staging-Server.
6. Commit `docs: welle 2 abschluss`. Nicht pushen.
