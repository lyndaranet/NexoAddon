# Damage Guard

`Mechanics.damage_guard` reduziert eingehenden Spielerschaden mit einem ausgerüsteten Nexo-Item.
`multiplier: 0` fängt den Treffer vollständig ab, `0.75` lässt 75 % des berechneten Restschadens durch.
Die Mechanic arbeitet automatisch; es gibt keinen Klick, Toggle oder zusätzlichen Language-Key.

## Tatsächliches YAML-Schema

Alle Felder liegen direkt unter `Mechanics.damage_guard`:

| Feld | Typ / Default | Bedeutung |
|---|---|---|
| `slot` | String, **Pflicht** | `mainhand`, `offhand`, `armor_head`, `armor_chest`, `armor_legs`, `armor_feet`; `any` bedeutet eine der beiden Hände |
| `causes` | String-Liste, `[]` | Paper `EntityDamageEvent.DamageCause`; leer = alle Ursachen, einschließlich `VOID`/`KILL` |
| `chance` | Zahl, `1.0` | Endlich und zwischen 0 und 1; Wahrscheinlichkeit der gesamten Aktivierung |
| `multiplier` | Zahl, **Pflicht** | Endlich und zwischen 0 und 1; `0` = vollständig, `1` = wirkungslos und daher kein Kandidat |
| `cooldown` | Zahl/String, `0` | Sekunden oder Dauer wie `10s`, `5min`, `2h`, `500ms`; auf ganze Sekunden gerundet, höchstens 2147483647 Sekunden |
| `uses.max` | positive Ganzzahl, optional | Nutzungen pro Exemplar; verwendet den bestehenden gemeinsamen MechanicLimits-PDC-Zustand |
| `uses.on_empty` | String, `destroy` | `destroy`, `keep` oder `consume` |
| `uses.lore` | String, optional | MiniMessage mit `{uses}` und `{max}` |
| `worlds.allow` | String-Liste, `[]` | Leere Liste = alle Welten |
| `worlds.deny` | String-Liste, `[]` | Hat Vorrang vor `allow` |
| `requires.job` | String, Pflicht bei `requires` | Lyndara-Jobname |
| `requires.min_level` | Ganzzahl ≥ 1, `1` | Mindestlevel bei gleichem Prestige |
| `requires.min_prestige` | Ganzzahl ≥ 0, `0` | Höheres Prestige erfüllt die Levelanforderung |
| `requires.message` | String, optional | Bestehende gedrosselte MiniMessage für fehlende Voraussetzungen |

`uses`, `worlds` und `requires` sind optionale Abschnitte gemäß [MechanicLimits](../_limits.md).
Fehlt das JobSystem oder sind Jobdaten nicht geladen, ist ein konfiguriertes `requires` nicht erfüllt.
Ungültige Werte und unbekannte Felder deaktivieren nur `damage_guard` dieses Items. Die Warnung nennt
Item-ID und genauen Pfad, beispielsweise `Mechanics.damage_guard.causes[1]` oder `Mechanics.damage_guard.uses.max`.
Slot- und Schadensursachennamen sind unabhängig von Groß-/Kleinschreibung. Zahlen als Text sind bei
`chance` und `multiplier` ungültig; Zeitangaben als Text sind bei `cooldown` ausdrücklich erlaubt.

## Eingriff in die Schadensberechnung

Geprüfte Abhängigkeiten: `paper-api:26.1.2.build.59-stable` und
`paper-nms:26.1.2.build.59-stable-SNAPSHOT`. Die lokal eingebundenen API-Sources und der mit `javap -p -c`
geprüfte Servercode (`LivingEntity.handleEntityDamage`, `hurtServer`, `actuallyHurt` sowie
`CraftEventFactory.handleLivingEntityDamageEvent`) zeigen: Paper berechnet zuerst die einzelnen
Modifikatoren, ruft die vollständige Bukkit-Handlerliste auf und verarbeitet erst danach Abbruch,
Rüstungsverschleiß, Absorption und Gesundheit. Es gibt in diesem Build kein passendes Damage-Post-Event.
Auch `MONITOR` ist noch vor dem Abschluss. Die
[Paper-API-Dokumentation](https://jd.papermc.io/paper/26.1.2/org/bukkit/event/entity/EntityDamageEvent.html)
beschreibt `getFinalDamage()` und den Unterschied zwischen Basis-Setter und einzelnen Modifikatoren.

`DamageGuardListener` läuft auf **HIGH**, nach dem vorher registrierten ausgehenden
`event_trigger.damage_modifier` und vor dem Totem-Listener auf **HIGHEST**. Zu diesem Zeitpunkt muss
`getFinalDamage()` endlich und positiv sein. Bereits abgebrochene, vollständig durch Rüstung/Resistenz,
Schild oder Absorption neutralisierte Treffer verbrauchen nichts und würfeln keine Chance.

Der Multiplikator wird auf die **bereits berechneten Beiträge** aller anwendbaren Schadensmodifikatoren
angewandt, einschließlich `BASE`, `ARMOR`, `BLOCKING`, `RESISTANCE`, `MAGIC`,
`INVULNERABILITY_REDUCTION` und `ABSORPTION`. Die einzelnen Beiträge werden mit
`setDamage(DamageModifier, value)` geschrieben. Es wird keine neue Rüstungsberechnung aus einem
geänderten Basiswert gestartet. Dadurch gilt unmittelbar nach dem Eingriff, bis auf Gleitkommarundung:

```text
neuer Endschaden = vorheriger Endschaden × multiplier
```

Beispiel: `BASE = 8`, `ARMOR = -2`, `ABSORPTION = -2` ergibt 4 Gesundheitsschaden. Mit `0.75` werden
daraus `6`, `-1.5`, `-1.5`, also **3 Gesundheitsschaden**. Zugleich werden nur 1.5 statt 2 Absorptionspunkte
abgezogen. Auch die für Rüstungs-/Schildverschleiß verwendeten Schadensbeiträge werden entsprechend
skaliert; die ganzzahlige Vanilla-Haltbarkeitsberechnung bleibt Paper überlassen.

Bei `0` werden alle Beiträge exakt null: kein Gesundheits- oder Absorptionsverlust durch diesen Treffer
und keine schadensabhängige Rüstungsabnutzung. Das Damage-Event wird **nicht abgebrochen**. Andere
Listener sehen deshalb weiterhin ein nicht abgebrochenes Event mit null Schaden. Weitere Vanilla-
Begleitwirkungen und fremde Listener richten sich nach ihren eigenen Regeln.

Später registrierte HIGH-Listener sowie HIGHEST-/MONITOR-Listener können Schaden oder Abbruchstatus
weiter ändern. Die Abrechnung verwendet den danach verbleibenden Eventzustand. Unabhängige Abbrüche,
ungültiger/negativer Endschaden, ein Endschaden mindestens so hoch wie vor dem Schutz oder nachträglich
extern auf null gesetzter Restschaden einer Teilreduktion kosten nichts. Ein durch den Schutz selbst
erzeugter Nullschaden zählt dagegen als Erfolg. Für fremde Plugins, die den ganzen Schadensvektor
später ersetzen, ist die Reihenfolge auf Staging zu prüfen.

## Auswahl, Reservierung und Exemplarbindung

Vor dem Eingriff werden Slot, Ursache, Welt, Jobanforderung, verfügbare Nutzungen und Cooldown geprüft.
Das Item mit dem **kleinsten verfügbaren Multiplikator** gewinnt. Bei Gleichstand gilt:
**Haupthand → Nebenhand → Kopf → Brust → Beine → Füße**. Diese Reihenfolge gilt auch für mehrere
Exemplare derselben Nexo-ID. Schutz wird nicht gestapelt. `chance: 0` ist nicht verfügbar; bei `1`
ist kein Zufallsaufruf nötig. Ansonsten wird ausschließlich die Chance des Gewinners einmal gewürfelt.
Ein fehlgeschlagener Wurf probiert kein schwächeres Item und verbraucht nichts.

Nach erfolgreichem Eingriff werden Nutzung und bei positivem Cooldown auch der Spieler-/Nexo-ID-Schlüssel
reserviert. Die Reservierung sperrt bereits weitere Treffer im selben Tick. Ohne Cooldown können so
viele Treffer geschützt werden, wie das Exemplar noch unreservierte Nutzungen besitzt. Die letzte
Nutzung kann genau einen Treffer schützen. Beim `consume`-Modus steht das nächste Stack-Item erst nach
Abrechnung der letzten Nutzung zur Verfügung.

Die Bestätigung erfolgt einen Tick später auf dem Spieler-/Entity-Scheduler am ursprünglichen Event,
nach allen Damage-Listenern. Dann wird die aktuelle Nutzung über `MechanicLimits.tryUse` abgezogen und
`destroy`/`keep`/`consume` angewendet. Der Cooldown beginnt bei dieser Bestätigung, gilt für Spieler und
Nexo-ID, bleibt über Itemwechsel/Relog erhalten und endet beim Plugin-/Serverneustart. Reservierungen
werden bei Erfolg und Verwerfen freigegeben. Tod und Logout rechnen bereits wirksamen Schutz ebenfalls
ab; ein Reload verwirft keine bereits gelieferte Schutzwirkung.

Begrenzte Items erhalten bei der ersten Aktivierung eine persistente, private PDC-Exemplarkennung
`nexoaddon:damage_guard_instance`. Die Abrechnung sucht diese Kennung samt Nexo-ID im Spielerinventar,
auf dem Cursor, in offenen bzw. während der Vormerkung geschlossenen Containern und in erfassten Drops.
Dadurch folgt sie auch einem beim normalen
Inventartransfer kopierten NMS-Stack. Ein anderes Exemplar derselben Nexo-ID trägt die Kosten niemals.
Ohne auffindbaren Transfer bleibt der ursprüngliche CraftItemStack-Spiegel die Abrechnungsquelle.
Items mit Nutzungen sollten wie bei den anderen Mechanics nicht stapelbar sein. Fremde Plugins dürfen
diese Exemplarkennung nicht auf zusätzlich erzeugte, unabhängige Items duplizieren oder entfernen.

## `on_damage` und Totems

`event_trigger.on_damage` erfasst die Ausrüstung weiter auf LOWEST und wertet später den tatsächlich
verbleibenden `getFinalDamage()` aus. Beispiel: 4 Schaden werden auf 3 reduziert; `min_damage: 3` löst
aus, `min_damage: 4` nicht. Bei vollständigem Abfangen oder unabhängigem Abbruch gibt es keine Reaktion,
keine Reaktionsnutzung und keinen Reaktions-Cooldown. Bei gemeinsamer Nutzung desselben Limits werden
zuerst alle reservierten Schutzaktivierungen des Spielers abgerechnet; die Reaktion kann nur noch
übrige Nutzungen verwenden. Die letzte Schutzladung ermöglicht deshalb keine zusätzliche Reaktion.

Der vorhandene Nexo-Totem-Listener sieht auf HIGHEST den reduzierten Endschaden. Ist der Treffer dadurch
nicht mehr tödlich, wird kein Totem aktiviert. Ist er weiterhin tödlich und das Nexo-Totem bricht ihn ab,
wird nur das Totem abgerechnet; `damage_guard` und `on_damage` verbrauchen nichts. Ein bereits aktives
Totem-Unverwundbarkeitsfenster bricht den Treffer ebenfalls ab und gibt die Guard-Reservierung frei.
Vanilla-Totems werden später im Serverablauf geprüft: Wird weiterhin ein Vanilla-Totem benötigt, bleibt
das Damage-Event gewöhnlich nicht abgebrochen; die wirksame Reduktion zählt daher als Schutzaktivierung.
`on_damage` kann nach Vanilla-Wiederbelebung bei positivem Restschaden und lebendigem Spieler reagieren.
Wurde das schützende Exemplar selbst bereits als Vanilla-Totem verbraucht oder als Rüstungsteil zerstört,
startet der erfolgreiche Schutz trotzdem seinen Cooldown; ein Ersatzexemplar wird nicht belastet.

## Zwei Testkonfigurationen

Die vollständigen, über den Produktionsloader getesteten Nexo-Items stehen in
[`damage_guard_example.yml`](../../src/main/resources/examples/mmo/damage_guard_example.yml):

```yaml
feuerschutztalisman:
  material: AMETHYST_SHARD
  Mechanics:
    damage_guard:
      slot: offhand
      causes: [FIRE, FIRE_TICK, LAVA, HOT_FLOOR, CAMPFIRE]
      chance: 1.0
      multiplier: 0.0
      cooldown: 2s
      uses:
        max: 50
        on_empty: keep
        lore: '<gray>Feuerschutz: <white>{uses}/{max}'
      worlds:
        allow: []
        deny: []

schutzbrust:
  material: IRON_CHESTPLATE
  Mechanics:
    damage_guard:
      slot: armor_chest
      causes: [ENTITY_ATTACK, ENTITY_SWEEP_ATTACK]
      chance: 1.0
      multiplier: 0.75
      cooldown: 0
      uses:
        max: 50
        on_empty: keep
        lore: '<gray>Schutzladungen: <white>{uses}/{max}'
```

## Verifikation und offene Staging-Fälle

Ausgeführt am 19.11.2026 mit JDK 25: vollständiger Modul-Build `mvn -o clean verify`
(Maven aus der IntelliJ-Installation). **BUILD SUCCESS: 214 Tests, 0 Fehler, 0 übersprungen**,
darunter 38 neue Tests in `DamageGuardListenerTest` und `DamageGuardConfigTest`.
Artefakt: `target/NexoAddon-1.17.0.jar`; Buildlog: `target/damage_guard-build.log`.

Die Tests verwenden echte Paper-`EntityDamageEvent`-Objekte mit Modifikatoren und simulierte
Inventarspiegel/Scheduler. Sie prüfen Reduktion, vollständiges Abfangen, Absorption, Schildblock,
frühe/späte Abbrüche, nachträglichen Nullschaden, Chance, Cooldown samt Reservierung/Grenze,
letzte Nutzung und alle `on_empty`-Modi, Mehrfachausrüstung, Exemplarwechsel und kopierte Transfers,
Drop/Tod/Logout/Reload, `on_damage` mit gemeinsamen Limits und die vorhandene Totem-Mechanic.
Konfigurationstests prüfen Grenzen, Feldpfade, unbekannte Felder und beide ausgelieferten Beispiele.

Noch auf einem echten Paper/Nexo-Staging-Server prüfen: tatsächlicher Rüstungs-/Schildverschleiß und
Absorptionsabzug, Vanilla-Totem-Wiederbelebung, externe Schutzplugins und Listenerreihenfolgen,
Nexo-Itemupdates/Inventartransfers, Death-Drops/KeepInventory, Drop-Aufnahme durch andere Spieler vor
der Abrechnung, Plugintransfers in fremde Inventare sowie Folia-Regionswechsel.
Die Unit-Tests starten keinen Gameserver. Transfers, bei denen ein fremdes Plugin das ursprüngliche
NMS-Objekt durch eine Kopie an einem nicht beobachtbaren Ort ersetzt, müssen dessen Integration erhalten,
damit die Abrechnung das weitergegebene Exemplar erreicht.
