# Mob Pull

`Mechanics.mob_pull` zieht genau einen anvisierten, geeigneten Mob mit einem einzelnen Bewegungsimpuls zum Spieler. Die Mechanic sitzt am Nexo-Item in der Haupthand. Spieler werden nie gezogen.

## Bestand und Wiederverwendung

- `GrapplingHook` bewegt den Spieler zu einem per Block-Raytrace gefundenen Anker. Dessen Blick-/Raytrace-Muster passt zur Zielauswahl; der mehrtaktige Spielerzug und Flugmodus passen nicht zum Mob-Impuls.
- `ShapeWave` wählt mehrere Ziele in einem Volumen. Der Rückstoß normalisiert den Abstand erst oberhalb einer kleinen Mindestlänge. Die bestehende ProtectionLib-Abfrage schützt dort nur Schaden, nicht den Rückstoß oder dessen Weg.
- `area_ability.launch_velocity` addiert einen vom Spieler weg gerichteten Vektor zur aktuellen Zielgeschwindigkeit. Weder Vorzeichenwechsel noch eine negative Konfiguration ergeben daraus eine sichere, anvisierte Einzelziel-Mechanic.
- `mob_pull` folgt der vorhandenen Record-/Mechanics-/ItemConfigUtil-/Listener-Struktur und nutzt Nexos `idFromItem`, Bukkit-Raytrace/Vektoren, `MechanicLimits.isAllowedFor` und `tryUse`, den vorhandenen Cooldown-Dauerparser sowie die LanguagePlayer-Konvention aus `container_sort` und `repair`.
- Die strikte ProtectionLib-Adaptererkennung aus `ContainerAccess` ist als `ProtectionQueries` gemeinsam nutzbar. Die öffentlichen ProtectionLib-Abfragen geben bei Providerfehlern teilweise `true` zurück und sind hier deshalb keine Autorisierung.
- Die konservativen Tierregeln orientieren sich an Lyndaras `minion-system/AnimalRules` (gezähmt, benannt, gestapelt, Passagiere, Jungtiere). Es entsteht keine Laufzeitabhängigkeit zum Minion-Plugin.

## Tatsächliches YAML-Schema

Alle folgenden Keys liegen unter `Mechanics.mob_pull`:

| Key | Typ | Default | Bedeutung |
|---|---|---|---|
| `range` | Zahl | `16` | Reichweite in Blöcken, endlich und `> 0`, höchstens `64`. Zusätzlich zum Blickstrahl muss der Abstand zwischen Spieler- und Mob-Fußposition innerhalb dieser Reichweite liegen |
| `strength` | Zahl | `1` | Gewünschte Impulsgeschwindigkeit in Blöcken/Tick, endlich und `> 0` |
| `min_distance` | Zahl | `2` | Mindestabstand zur Spielerposition bei Aktivierung, endlich und `>= 0`, kleiner als `range` |
| `max_velocity` | Zahl | `2` | Gesamtlänge des Geschwindigkeitsvektors, endlich und `> 0`, höchstens `3` |
| `entities` | Liste von EntityType-Namen | `[]` | Allowlist, z. B. `[ZOMBIE, SKELETON, COW]`. Leer/fehlend = alle geeigneten `Mob`-Typen. Groß-/Kleinschreibung egal, keine Nexo-/MythicMob-IDs. Ungültige Namen, Nicht-Mobs oder ungültige Listeneinträge verhindern das Laden |
| `cooldown` | Zahl oder Dauerstring | `5` | Sekunden; vorhandener Parser unterstützt z. B. `5s`, `2min`, `500ms` und rundet auf ganze Sekunden. Pro Spieler und Nexo-ID; nur nach erfolgreichem Impuls |
| `uses.max` | int | – | Optionales Nutzungslimit, `> 0`; sonst unbegrenzt |
| `uses.on_empty` | String | `destroy` | `destroy`, `keep` oder `consume`, gemäß [MechanicLimits](../_limits.md) |
| `uses.lore` | MiniMessage | – | Optionale Lore mit `{uses}` und `{max}` |
| `worlds.allow` / `worlds.deny` | Stringlisten | `[]` | Weltbeschränkung, `deny` hat Vorrang |
| `requires.job` | String | – | Optionale JobSystem-Voraussetzung |
| `requires.min_level` | int | `1` | Mindestlevel gemäß MechanicLimits |
| `requires.min_prestige` | int | `0` | Mindestprestige gemäß MechanicLimits |
| `requires.message` | MiniMessage | – | Optionale Meldung für fehlende Voraussetzung; `<level>` und `<prestige>` |

Ungültige Bewegungsparameter deaktivieren die Mechanic mit Warnung. Eine leere Allowlist erlaubt weiterhin keine geschützten oder besonderen Mobs. Es gibt keinen Boss-, Plot- oder Tier-Schutz-Bypass in der Konfiguration.

Die vom echten Loader geladene [Testkonfiguration](../../src/test/resources/mob-pull.yml):

```yaml
mob_pull_wand:
  material: STICK
  Mechanics:
    mob_pull:
      range: 16
      strength: 1.2
      min_distance: 2
      max_velocity: 2
      entities: [ZOMBIE, SKELETON, COW]
      cooldown: 5s
      uses:
        max: 3
        on_empty: keep
      worlds:
        deny: []
```

Items mit `uses` sollten nicht stapelbar sein. Ohne `uses` wird das Item nicht verbraucht und nicht beschädigt.

## Ziel, Bewegung und Abrechnung

Rechtsklick in Luft, auf einen Block oder auf eine Entity wird nur für die Haupthand behandelt. Vanilla-Interaktionen mit dem erkannten Mob-Pull-Item werden unterdrückt. Verweigerte Item-/Block-Interaktionen und abgebrochene Entity-Interaktionen werden respektiert. Entity-Interaktionen verwenden denselben Blickstrahl statt blind die Entity aus dem Event zu übernehmen. Pro Spieler und Server-Tick wird höchstens ein Versuch verarbeitet; dies verhindert doppelte Abrechnung durch zusätzliche Entity-/Hand-Events, auch bei Cooldown `0`.

Ein kombinierter Block-/Entity-Raytrace ab Augenposition trifft das erste Hindernis oder die erste lebende Entity. Solide Kollisionsformen verdecken Mobs; Flüssigkeiten und passierbare Blöcke werden wie beim GrapplingHook ignoriert. Auch Spieler und nicht erlaubte lebende Ziele verdecken dahinterstehende Mobs. Ein verdecktes oder ungeeignetes Ziel wird nicht durch ein anderes Ziel hinter ihm ersetzt.

Der neue Vektor zeigt von der Mob- zur Spielerposition. Seine Länge ist das Minimum aus `strength`, `max_velocity` und dem noch verfügbaren Abstand bis `min_distance`. Er ersetzt die alte Geschwindigkeit, damit vorhandener Schwung die Obergrenze nicht überschreitet. Nullabstand, nahe Ziele, NaN und unendliche Werte ergeben keinen Impuls.

Vor `setVelocity` werden Welt/Job, Nutzungen, Ziel, Zugweg und unveränderte Haupthand geprüft. Die Nutzung wird auf einer Kopie vorbereitet. Erst nach erfolgreichem `setVelocity` und passender Rücklese-Geschwindigkeit wird diese Kopie ins Inventar geschrieben und der Cooldown gestartet. Ablehnung, Providerfehler, fehlendes Ziel, zu geringer Abstand oder fehlgeschlagener Impuls verbrauchen nichts. Ein nachträglicher Schutz-Stopp erstattet einen bereits erfolgreich erteilten Impuls nicht.

Während höchstens 60 Ticks überwacht `EntityMoveEvent` weitere Bewegungen. Bei Mindestabstand, neuem Schutzverbot, Abfragefehler, Spieler-Logout oder zu hoher Geschwindigkeit wird die Bewegung abgebrochen und der Restimpuls auf `0` gesetzt. Auch das Überspringen des Mindestabstands in einem großen Schritt wird erkannt. Ein Entity-Task stoppt nach 60 Ticks verbliebenen Schwung; entfernte Entities werden aus der Überwachung gelöscht. Das ist ein Impuls, kein Teleport und kein fortlaufendes Nachführen zu einem weglaufenden Spieler.

## Schutz

- Nur gültige lebende `Mob`-Entities mit AI. Keine Spieler, ArmorStands, unverwundbaren oder benannten Mobs, NPCs (`NPC`-Metadata), geschützten Entities (`protected`-Metadata/-Tag), gestapelten Entities (`stacked`-Tag), gezähmten oder angeleinten Tiere, Jungtiere, Fahrzeuge/Passagiere und Vanilla-Bosse Wither/Enderdrache/Warden. Benannte MythicMobs sind damit ebenfalls ausgeschlossen.
- **PlotSquared:** Zielrechte werden zusätzlich über die native `BukkitEntityUtil.entityDamage`-Abfrage geprüft, ohne Schaden oder ein künstliches Damage-Event auszulösen. Der gesamte Mob-Korridor muss auf Plots liegen, auf denen `Plot.isAdded` zutrifft: Owner/Trusted oder Member mit Online-Owner. Denied-Listen gelten; fremde Plots sind gesperrt. Öffentliche Interaktionsflags genügen nicht. Straßen und unbeanspruchte Plots in Plotwelten sind konservativ gesperrt. Zusammengeführte Plots werden über `area.getPlot` aufgelöst.
- **WorldGuard:** Bau-, `DAMAGE_ANIMALS`- und `INTERACT`-Rechte werden am Ziel und entlang des Korridors geprüft; der native Session-Bypass wird berücksichtigt.
- **MysticRifts:** Optionaler Hook auf die vorhandenen `getRunCache().getRift(world)`, `hasPlayer(UUID)` und `isBoss(UUID)`-Methoden. Registrierte Bosse und Nichtteilnehmer sind gesperrt. Die bestehende Rift-Regel für Mace-Bossschaden ist kein Recht zum Bewegen eines Bosses. Hook-/Cachefehler sperren den Zug.
- **Andere ProtectionLib-Provider:** Ihre Block-/Item-APIs belegen keine Entity-Bewegungsrechte. Bei vorhandenem Provider wird der Zug abgelehnt, bis ein passender Entity-Adapter ergänzt ist. Fehlende erwartete Adapter sowie deaktivierte oder fehlerhafte Schutzplugins sperren ebenfalls. Weitere Mob-Schutzplugins benötigen eine explizite Integration; generische Block-Interaktion wird nicht als universelle Mob-Freigabe behandelt.
- Der Korridor berücksichtigt Mob-Breite und -Höhe, Viertelblock-Schritte und eine Sicherheitsmarge, damit schmale Plotgrenzen nicht übersprungen werden. Unbeladene Weg-Chunks, Weltwechsel und zu große/ungültige Korridore werden abgelehnt. Die laufende Bewegung wird nochmals auf ihrem tatsächlichen Weg geprüft.
- **Folia:** Nur Entities auf dem aktuellen Region-Thread erhalten einen Impuls; Entity-Timeouts nutzen FoliaLib. Verlässt der Spieler die gemeinsame Region, wird der Zug gestoppt.

## Language

Wie die vorhandenen Mechanics: `language-spigot` / `LanguagePlayer`, sonst deutsche MiniMessage-Actionbar-Fallbacks. Schlüssel: `nexoaddon.mob_pull.denied`, `nexoaddon.mob_pull.empty`, `nexoaddon.mob_pull.cooldown` (`{0}` = verbleibende Sekunden). DE/EN-Einträge zum manuellen Import: [mob_pull_languages.sql](../../src/main/resources/mob_pull_languages.sql).

## Verifikation und offene Staging-Fälle

Automatisiert: Reichweitenkante, Mindest-/Nullabstand, nahe und diagonale Ziele, Geschwindigkeitsobergrenze, ungültige Vektoren, Entity-Allowlist, Raytrace-Hindernis/Spieler, konservativer Korridor einschließlich Zwischenbereich, Tier-/Sonderregeln, echte MechanicLimits-Nutzungen, Cooldown/Doppelverarbeitung, abgelehnte/fehlerhafte Schutzabfragen, fehlgeschlagener/ignorierter Impuls, laufender Grenzschutz/Mindestabstand, Rift-Boss-/Teilnehmervertrag und echter YAML-Loader. Bukkit-World/Entity- und Plugin-Verträge werden simuliert; kein laufender Nexo-/PlotSquared-/Rift-Server wird dadurch ersetzt.

Auf Paper/Nexo-Staging noch ausführen:

1. Sichtbarer Mob, verdeckter Mob hinter einer Wand, zwei Mobs hintereinander und ein Spieler davor; nur das erste sichtbare geeignete Ziel darf einen Impuls erhalten.
2. Geschütztes Tier auf fremdem Plot sowie gezähmtes, benanntes, gestapeltes, angeleintes und gerittenes Tier: kein Zug, kein Use/Cooldown.
3. Zug über eine Plotgrenze: fremder Quellplot, fremder Zielplot und schmaler fremder Zwischenplot; außerdem Straßen, Merge-Plots und Member bei Online-/Offline-Owner. Ablehnung vor dem Impuls oder Stopp am später tatsächlich gesperrten Weg prüfen.
4. Reale WorldGuard-Flags/Bypass, Rift-Bossregistrierung/Teilnahme und absichtlich gestörte Schutz-/Rift-Abfrage; kein Durchlassen bei Fehlern.
5. Luft-/Block-/Entity-/AtEntity-/Nebenhand-Pakete bei Cooldown `0`, schnelles Klicken, fehlende Nutzungen, Welt-/Job-Sperren sowie Language DE/EN/Fallback.
6. Impuls nahe `min_distance`, Höhenunterschiede, Wasser, Kollisionskanten, nachträglich geänderte Rechte und externer Rückstoß; Restschwung darf keine fremde Plotgrenze überwinden. Folia mit Regionwechsel separat prüfen.

## Dateien dieser Erweiterung

- Neu: `items/mechanics/MobPullMechanic.java`, `MobPullPlanner.java`, `utils/MobPullAccess.java`, `ProtectionQueries.java` unter `src/main/java/zone/vao/nexoAddon/`.
- Einbindung: `items/Mechanics.java`, `utils/ItemConfigUtil.java`, `utils/ContainerAccess.java` sowie `src/main/resources/paper-plugin.yml`.
- Tests: `MobPullMechanicTest.java`, `MobPullPlannerTest.java` unter `src/test/java/zone/vao/nexoAddon/items/mechanics/` und `utils/MobPullAccessTest.java` unter `src/test/java/zone/vao/nexoAddon/`.
- Konfiguration/Language: `src/test/resources/mob-pull.yml`, `src/main/resources/mob_pull_languages.sql`.
- Dokumentation: diese Datei, `docs/mechanics/README.md` und `docs/_limits.md`. Die bestehenden Repair-/XP-Änderungen bleiben erhalten.
