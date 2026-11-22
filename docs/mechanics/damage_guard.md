# Damage Guard

`Mechanics.damage_guard` reduziert eingehenden Spielerschaden mit einem ausgerüsteten Nexo-Item.
Optional aktiviert ein gültiger Schadenskontakt ein zeitlich begrenztes Schutzfenster. Ohne `window`
bleibt das bisherige Verhalten pro Treffer einschließlich der bisherigen Defaults und Kosten erhalten.
`multiplier: 0` fängt den Treffer vollständig ab, `0.75` lässt 75 % des berechneten Restschadens durch.
Die Mechanic arbeitet automatisch; es gibt keinen Klick, Toggle oder zusätzlichen Language-Key.

## Tatsächliches YAML-Schema

Alle Felder liegen direkt unter `Mechanics.damage_guard`:

| Feld | Typ / Default | Bedeutung |
|---|---|---|
| `slot` | String, **Pflicht** | `mainhand`, `offhand`, `armor_head`, `armor_chest`, `armor_legs`, `armor_feet`; `any` bedeutet eine der beiden Hände |
| `causes` | String-Liste, `[]` | Bisheriger Modus ohne `window`: Paper `EntityDamageEvent.DamageCause`; leer = alle Ursachen, einschließlich `VOID`/`KILL` |
| `chance` | Zahl, `1.0` | Endlich und zwischen 0 und 1; Wahrscheinlichkeit der gesamten Aktivierung |
| `multiplier` | Zahl, **Pflicht ohne `window`** | Endlich und zwischen 0 und 1; `0` = vollständig, `1` = wirkungslos und daher kein Kandidat |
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
| `conditions.sets` | Liste, `[]` | Gemeinsame Setbedingungen wie bei [passive_effect](passive_effect.md), zusätzlich zu Slot, Welt und Jobvoraussetzungen |
| `window` | Abschnitt, optional | Aktiviert den Fenstermodus; ersetzt `causes` und `multiplier`, siehe unten |

`uses`, `worlds` und `requires` sind optionale Abschnitte gemäß [MechanicLimits](../_limits.md).
Fehlt das JobSystem oder sind Jobdaten nicht geladen, ist ein konfiguriertes `requires` nicht erfüllt.
Ungültige Werte und unbekannte Felder deaktivieren nur `damage_guard` dieses Items. Die Warnung nennt
Item-ID und genauen Pfad, beispielsweise `Mechanics.damage_guard.causes[1]` oder `Mechanics.damage_guard.uses.max`.
Slot- und Schadensursachennamen sind unabhängig von Groß-/Kleinschreibung. Zahlen als Text sind bei
`chance` und `multiplier` ungültig; Zeitangaben als Text sind bei `cooldown` ausdrücklich erlaubt.

## Zeitlich begrenzte Schutzfenster

Im Fenstermodus stehen diese Felder zusätzlich unter `Mechanics.damage_guard.window`:

| Feld | Typ / Default | Bedeutung |
|---|---|---|
| `trigger_causes` | nicht leere String-Liste, **Pflicht** | Schadensarten, die ein neues Fenster aktivieren können |
| `protected_causes` | nicht leere String-Liste, **Pflicht** | Während eines bestätigten Fensters geschützte Schadensarten |
| `duration` | Zahl/Dauer, **Pflicht** | Sekunden oder Einheiten wie bei `cooldown`; auf ganze Sekunden gerundet, mindestens 1, höchstens 2147483647 Sekunden |
| `reduction_percent` | Zahl, **Pflicht** | Endlich, 0 bis 100; `100` = vollständiger Schutz, `25` = Multiplikator 0.75; `0` ist wirkungslos und aktiviert nichts |
| `protect_trigger` | bool, `false` | Reduziert schon den auslösenden Treffer. Gilt auch dann, wenn dessen Ursache nur in `trigger_causes` steht. |

`causes` oder `multiplier` gleichzeitig mit `window` sind ungültig, damit keine widersprüchlichen
Filter/Reduktionen entstehen. Unbekannte Felder, ungültige Dauer-/Prozentwerte und ungültige
Setbedingungen deaktivieren die betroffene Mechanic mit einer Warnung samt Item und Feldpfad.

Ein Kontakt muss beim HIGH-Listener einen endlichen, positiven Endschaden haben. Bereits abgesagte,
vollständig geblockte, absorbierte oder anderweitig neutralisierte Treffer aktivieren nichts.
`chance` wird nur beim Versuch einer neuen Aktivierung gewürfelt. Der Auslöser wird wie bisher nach
allen Schadenslistenern bestätigt. Bei `protect_trigger: false` muss dann noch positiver Schaden
übrig sein; bei `true` gelten die bestehenden Regeln für wirksame Teil-/Vollreduktion. Eine späte
Absage oder unabhängig auf null gesetzte Teilreduktion kostet deshalb keine Aktivierung.

Fenster und Cooldown laufen ab dem **Zeitpunkt des auslösenden Kontakts**, nicht ab Bestätigung oder
Fensterende. Beispiel: Aktivierung bei t=0, fünf Sekunden Schutz und 90 Sekunden Cooldown bedeutet
Schutz für `0 <= t < 5s` und frühestens bei `t=90s` eine neue Aktivierung. Weitere Kontakte verlängern
keine der beiden Fristen. Eine kürzere konfigurierte Cooldown-Dauer erlaubt ebenfalls kein erneutes
Aktivieren derselben Nexo-ID, solange deren Fenster noch aktiv ist.

Der auslösende Treffer kann unmittelbar reduziert werden. Das eigentliche Fenster wird nach Abschluss
der Handlerliste bestätigt, normalerweise in der nächsten Tick. Bis dahin ist diese Aktivierung
reserviert; ein zusätzlicher Treffer vor Bestätigung aktiviert dieselbe ID nicht erneut und verwendet
noch kein unbestätigtes Fenster. Er kann nach den bestehenden Auswahlregeln von einem anderen
verfügbaren Item geschützt werden. Das vermeidet Kosten für später abgesagte Auslöser.

Das Fenster ist an Spieler, Nexo-ID, Exemplar und ursprünglichen physischen Slot gebunden. Ein Task
auf dem Entity-Scheduler prüft laufende Fenster jede Tick; zusätzlich wird vor jedem Schadenskontakt
geprüft. Ablegen, Austausch, Wechsel zwischen zwei erlaubten Slots, Tod, Logout, Config-Reload oder
Verlust von Welt-/Job-/Setvoraussetzungen beendet es. Ein späteres Wiederherstellen der Voraussetzungen
holt das beendete Fenster nicht zurück. Normale Item-Metadatenupdates im selben Slot erhalten die
private Exemplarkennung und damit das Fenster. Änderungen, die vollständig zwischen zwei Prüfungen
rückgängig gemacht werden, sind durch die Slotbeobachtung nicht sichtbar.

Der **Cooldown bleibt erhalten**. Im Fenstermodus wird seine absolute Ablaufzeit zusätzlich unter
`nexoaddon:damage_guard_cooldown/<Hash der Nexo-ID>` im Spieler-PDC gespeichert. Derselbe Spieler mit
derselben Nexo-ID kann ihn weder durch ein anderes Exemplar, An-/Ablegen, Reconnect, Config-Reload noch
Listener-/Pluginersetzung umgehen; er überlebt auch einen regulären Serverneustart mit gespeicherten
Spielerdaten. Die Zeit läuft offline weiter. Neue Nexo-IDs sind unabhängige Schutzquellen. Die
Persistenz ist lokal zum Spieler/Server; eine Synchronisation zwischen Servern muss das Spieler-PDC
übertragen. Bestehende Schutzitems ohne `window` behalten ihre bisherige Cooldown-Verwaltung.

Mehrere Schutzitems werden weiter **ohne Stapelung** ausgewertet: kleinster Multiplikator, bei
Gleichstand Haupt-/Nebenhand/Kopf/Brust/Beine/Füße. Bestätigte Fenster sind während ihres Cooldowns
verfügbar, sofern die aktuelle Ursache geschützt ist. Es wird pro Event höchstens ein Kandidat
verwendet und höchstens eine neue Aktivierung abgerechnet. Ein bereits aktives gewähltes Fenster
würfelt und verbraucht nichts. Bei einem neuen Fenster bestimmt dessen konfigurierte Reduktion den
Rang, auch wenn `protect_trigger: false` den ersten Treffer unverändert lässt. Schwächere Items
werden nach einem fehlgeschlagenen Chance-Wurf weiterhin nicht nachträglich ausprobiert.

Optionale `uses` werden **einmal pro Aktivierung**, nicht pro geschütztem Treffer abgerechnet. Die
letzte Nutzung mit `on_empty: keep` bezahlt das gesamte Fenster; das erschöpfte Item muss weiterhin
getragen werden. `destroy`/`consume` kann den Träger entfernen und beendet dann auch dessen Fenster.
Für ein Fenster bis zum Ablauf deshalb unbegrenzte Nutzungen oder `keep` verwenden.

### Hitzeschild: fünf Sekunden Schutz, 90 Sekunden Cooldown

Das vollständige Beispiel liegt auch als [heat_shield_example.yml](../../src/main/resources/examples/mmo/heat_shield_example.yml)
vor und wird durch den Produktionsloader getestet:

```yaml
hitzeschild:
  material: AMETHYST_SHARD
  Mechanics:
    damage_guard:
      slot: offhand
      chance: 1.0
      cooldown: 90s
      window:
        trigger_causes: [LAVA, FIRE, FIRE_TICK]
        protected_causes: [LAVA, FIRE, FIRE_TICK]
        duration: 5s
        reduction_percent: 100
        protect_trigger: true
```

Der erste gültige Lava-, Feuer- oder Nachbrenntreffer ist vollständig geschützt. Auch bei Dauerkontakt
endet der Schutz nach fünf Sekunden; Kontakte während des verbleibenden Cooldowns erhalten keinen
Schutz dieses Items und schieben dessen Ende nicht nach hinten. Feuer/Nachbrennen wird nicht gelöscht:
das Item reduziert die konfigurierten Schadensereignisse und ändert keine Feuer-Ticks oder Lava-Physik.

Optional zusätzlich unter `damage_guard`:

```yaml
conditions:
  sets:
    - set: heat_armor
      min_parts: 2
      slots: [armor_head, armor_chest, armor_legs, armor_feet]
      required_parts: [heat_helmet]
```

Die passenden Nexo-Rüstungsteile deklarieren `Mechanics.equipment_sets: [heat_armor]`.
Der gemeinsame Evaluator zählt jeden erlaubten Slot höchstens einmal und ignoriert Stackgrößen.
Alle Setanforderungen und die bestehenden Voraussetzungen müssen gleichzeitig erfüllt sein.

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
`destroy`/`keep`/`consume` angewendet. Ohne `window` beginnt der Cooldown bei dieser Bestätigung, gilt für Spieler und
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

Schutzfenster-Erweiterung, ausgeführt am **22.11.2026**, JDK 25 / Maven aus IntelliJ:

- `mvn -o -B package`: **474 Tests, 0 Fehler, 0 übersprungen**, einschließlich aller bisherigen Tests.
  Buildlog: `target/guard-window-build.log`; Artefakt: `target/NexoAddon-1.17.0.jar`.
- 16 neue Fälle in `DamageGuardWindowTest` sowie drei zusätzliche Configtests prüfen Aktivierung mit/ohne
  Ersttrefferschutz, getrennte Ursachen, Kontaktzeit statt Bestätigungszeit, genaue 5-/90-Sekunden-Grenzen,
  Dauerkontakt ohne Verlängerung, späte Absage/Nullschaden, Reservierung auch ohne Cooldown,
  Chance nur bei Aktivierung, Ablegen/Austausch/Slotwechsel, verlorene Sets/Welt-/Jobvoraussetzungen,
  Reconnect mit neuem Player/Listener, Reload/Close, mehrere Items, feste Gleichstandsreihenfolge,
  gemeinsame ID in beiden Händen, letzte `keep`-Nutzung und tatsächliches Hitzeschild-YAML.
- `PaperDamageGuardProbe`: **66 native Prüfungen auf Paper 26.1.2 Build 59 bestanden**. Der Probe verwendet
  einen synthetischen `ServerPlayer` mit Lade-Handshake, echte Items/PDC und `Player.damage` mit den
  nativen Schadensarten LAVA/IN_FIRE/ON_FIRE. Geprüft wurden tatsächlicher Gesundheitsverlust,
  Ersttrefferschutz, Lava-Dauerkontakt, Feuer/Nachbrennen, Ablauf und erneute Aktivierung, späte
  Absage/Nullschaden, vollständig absorbierter Kontakt, Slot-/Setverlust, mehrere Schutzitems,
  Reload/Listenerersetzung mit PDC-Cooldown und bisheriger Einzeltrefferschutz. Der Server wurde beendet.

Der Probe lässt sich mit `scripts/Prepare-PaperDamageGuardProbe.ps1` aus einem vorhandenen Paper-JAR
und einer bereits akzeptierten EULA-Datei in einem frischen isolierten Verzeichnis vorbereiten.
Parameter: `-PaperJar`, `-AcceptedEulaFile`, `-Maven`, `-RunDirectory`. Im erzeugten `server`-Verzeichnis
startet `java '-Djline.terminal=dumb' -Xmx1G -jar paper.jar --nogui` den Test; Ergebnis ist `PASS` oder
`FAILED`. Er verwendet eine injizierte Uhr und bestätigt die Warteschlange nach jedem nativen Aufruf,
wartet also keine echten 90 Sekunden und simuliert keinen Client in einem physischen Lavabecken.
Der Addon-/Nexo-Bootstrap und die Folia-Threadverteilung werden dabei nicht ausgeführt.

Noch auf einem echten Paper/Nexo-Staging-Server prüfen: tatsächlicher Rüstungs-/Schildverschleiß und
Absorptionsabzug, Vanilla-Totem-Wiederbelebung, externe Schutzplugins und Listenerreihenfolgen,
Nexo-Itemupdates/Inventartransfers, Death-Drops/KeepInventory, Drop-Aufnahme durch andere Spieler vor
der Abrechnung, Plugintransfers in fremde Inventare sowie Folia-Regionswechsel.
Die Unit-Tests starten keinen Gameserver. Transfers, bei denen ein fremdes Plugin das ursprüngliche
NMS-Objekt durch eine Kopie an einem nicht beobachtbaren Ort ersetzt, müssen dessen Integration erhalten,
damit die Abrechnung das weitergegebene Exemplar erreicht.
