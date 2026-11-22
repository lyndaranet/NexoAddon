# Effect Resistance

`Mechanics.effect_resistance` schützt einen Spieler gegen **neue** Potion-Effektanwendungen und
Ersetzungen, solange das Item im passenden Slot liegt und alle Voraussetzungen erfüllt sind.
Ein Effekt kann verkürzt oder vollständig abgewehrt werden. Seine Stärke (`amplifier`) und seine
Ambient-/Partikel-/Icon-Flags werden nicht verändert. Ausrüsten, Ablegen, Slot-/Setwechsel und Reload
ändern keine schon laufenden Effekte oder deren vorhandene Hintergrundketten.

## Tatsächliches Config-Format

| Feld unter `Mechanics.effect_resistance` | Default | Bedeutung |
|---|---|---|
| `slot` | Pflicht | `mainhand`, `offhand`, `armor_head`, `armor_chest`, `armor_legs`, `armor_feet`, `any` (= nur beide Hände) |
| `effects` | Pflicht | Nicht leere Liste der folgenden Effekteinträge; pro Effekttyp genau ein Eintrag |
| `ignore_causes` | `[]` | Ausgenommene `EntityPotionEffectEvent.Cause`-Namen, z. B. `COMMAND`, `BEACON` oder `PLUGIN` |
| `worlds.allow` / `worlds.deny` | `[]` | Bestehende Weltprüfung; `deny` hat Vorrang |
| `requires` | keiner | Bestehende Jobvoraussetzung mit `job`, `min_level`, `min_prestige`, `message`, siehe [MechanicLimits](../_limits.md) |
| `conditions.sets` | `[]` | Gemeinsame [Setbedingungen](passive_effect.md), einschließlich `set`, `min_parts`, `slots`, `required_parts` |

| Feld pro `effects`-Eintrag | Default | Bedeutung |
|---|---|---|
| `type` | Pflicht | Registry-Key wie `minecraft:wither`/`poison` oder unterstützter Legacy-Name wie `WITHER`/`POISON` |
| `immune` | `false` | `true` blockiert die neue Anwendung vollständig, auch bei unbegrenzter Dauer |
| `duration_factor` | Pflicht ohne Immunität | Endliche Zahl von 0 bis 1. `0.7` bedeutet **30 % kürzer**, nicht 70 % kürzer. |
| `min_duration_ticks` | `0` | Optionale ganze Mindestdauer von 0 bis 2147483647 Ticks; 20 Ticks entsprechen normalerweise einer Sekunde |

`immune: true` darf nicht mit Dauerfeldern kombiniert werden. Dauerfaktoren und Mindestdauern
werden als YAML-Zahlen angegeben, nicht als Text oder Zeitangaben wie `1s`. Slot-, Effekt- und
Cause-Namen sind unabhängig von Groß-/Kleinschreibung; Nexo-/Set-IDs folgen der gemeinsamen exakten
ID-Prüfung. Mehrere Setbedingungen und die Welt-/Jobprüfung gelten gleichzeitig (UND).

Die Mechanic ist dauerhaft und verbraucht keine Ladungen. `uses`, Cooldowns, Zufallswahrscheinlichkeit,
Plugin-/Bossnamen oder andere nicht aufgeführte Felder werden nicht angeboten. Falsche Typen,
unbekannte Schlüssel, Effekttypen und Causes, doppelte Effekte und ungültige Bedingungen deaktivieren
die gesamte betroffene `effect_resistance` mit einer Logwarnung samt Item-ID und Feldpfad. Andere
Mechanics des Items bleiben ladbar; Configs ohne `effect_resistance` bleiben unverändert.

## Dauer und Kombination mehrerer Items

Für eine endliche Eingangsdauer `D`, Faktor `f` und Mindestdauer `M` in Ticks gilt:

```text
Ergebnis = min(D, max(M, floor(D × f)))
```

Es wird mit dem konfigurierten Dezimalfaktor auf ganze Ticks **abgerundet**, ohne zusätzliche Ticks
durch binäre Gleitkomma-Artefakte zu verlieren (`90 × 0.7 = 63`). Eine Mindestdauer verlängert niemals eine schon kürzere
Anwendung. Beispiele: `D=100, f=0.7, M=0` ergibt 70 Ticks; `D=21, f=0.7, M=20` ergibt 20 Ticks;
`D=10, M=20` bleibt höchstens 10 Ticks. Wird eine positive endliche Dauer auf null gekürzt, blockiert dies nur die neue
Anwendung. `duration_factor: 1` ist ohne Wirkung.

Bei mehreren passenden Items gewinnt **Immunität vor jeder Dauerverkürzung**, ansonsten die
kürzeste resultierende Dauer für die konkrete Anwendung. Faktoren werden nicht multipliziert.
Mindestdauern fließen in diese Auswahl ein: Faktor 0.5 mit Minimum 80 ergibt bei 100 Ticks 80;
Faktor 0.7 ohne Minimum gewinnt mit 70. Bei Gleichstand gilt Haupt-/Nebenhand/Kopf/Brust/Beine/Füße.
Jeder physische Slot wird einmal geprüft; Stackgrößen verändern die Wirkung nicht.

Eine unbegrenzte Bukkit-Dauer (`-1`) bleibt bei jeder bloßen Faktorregel **unbegrenzt**, auch bei
Faktor null. Sie lässt sich nicht sinnvoll um einen Prozentanteil verkürzen; Mindestdauern wandeln
sie ebenfalls nicht in eine endliche Dauer um. Für solche Anwendungen ausdrücklich `immune: true`
verwenden. Bereits laufende unbegrenzte Effekte werden auch beim Anlegen eines Immunitätsitems nicht
gelöscht.

## Ereignisse, Quellen und `passive_effect`

`EffectResistanceListener` prüft `ADDED` und `CHANGED` auf HIGHEST. Bereits abgesagte Änderungen
werden respektiert. Auch neue schwächere Anwendungen mit `isOverride() == false` werden behandelt,
bevor Paper sie möglicherweise in die Hintergrundkette aufnimmt. Entfernung, Milch und Ablauf sowie
die automatische Beförderung eines bereits laufenden Hintergrundeffekts (`Cause.EXPIRATION`) werden
nicht erneut verkürzt.

Die gepinnte Paper-API hat keinen Setter für `EntityPotionEffectEvent.getNewEffect()`. Bei einer
Verkürzung wird deshalb das Originalevent abgesagt und **nur die verkürzte neue Anwendung** synchron
erneut durch Papers `addEffect` geschickt. Dabei bleibt der ursprüngliche Cause erhalten. Die
Vanilla-Zusammenführung entscheidet weiter über sichtbare Stärke, Dauer und Hintergrundeffekte:
Eine kurze neue Anwendung ersetzt z. B. nicht automatisch einen gleich starken länger laufenden
Effekt. Zur Immunität wird ausschließlich das neue Event abgesagt. Es gibt kein
`removePotionEffect(type)` und kein Löschen der bestehenden Quellenkette.

Eigene Ersatzanwendungen werden im gemeinsamen `PotionApplications`-Kontext an Spieler, Effekt,
Cause und konkretes Event gebunden und nicht ein zweites Mal gekürzt. Der Kontext endet auch bei
Ausnahmen. Die Eventidentität verhindert außerdem eine doppelte Verarbeitung desselben Events.
Jede separate fremde Neuanwendung wird erneut von ihrer eigenen Eingangsdauer aus bewertet;
eine permanente Neuanwendung alle paar Ticks kann daher weiterhin einen dauerhaft sichtbaren Effekt
erzeugen.

Die von `passive_effect` verwalteten eigenen Aktualisierungen **und Wiederherstellungen bereits
laufender fremder Sicherungen** tragen einen gezielten internen Kontext und sind von der Resistenz
ausgenommen. So gehen Quellenbesitz, ungekürzte eigene Laufzeiten und bereits berechnete fremde
Restlaufzeiten nicht verloren; eine bereits auf 250 Ticks verkürzte Sicherung wird beim Wiederherstellen
nicht noch einmal auf 125 Ticks verkürzt. Neue fremde Anwendungen während eines passiven Effekts
unterliegen weiterhin der Resistenz. Eine blockierte fremde Ersetzung darf dem Tracker den Besitz
seines eigenen Effekts nicht entziehen. Es gibt **keine allgemeine Ausnahme für `Cause.PLUGIN`**.

Der gemeinsame `EquipmentConditions`-Helper verwendet dieselben Slot-, Welt-/Job- und Setprüfungen
wie `damage_guard`; `passive_effect` und `IncomingDamageListener` verwenden dieselbe Slotprüfung.
Die Resistenz liest die Ausrüstung bei jeder neuen Anwendung; sie braucht keinen Polling-Task.

## Beispiele

Die beiden Beispiele stehen auch als ladbare [effect_resistance_example.yml](../../src/main/resources/examples/mmo/effect_resistance_example.yml)
bereit und werden über den Produktionsloader geprüft.

```yaml
aschefilter:
  material: AMETHYST_SHARD
  Mechanics:
    effect_resistance:
      slot: offhand
      effects:
        - type: WITHER
          duration_factor: 0.7
          min_duration_ticks: 0

giftabwehr:
  material: TURTLE_HELMET
  Mechanics:
    effect_resistance:
      slot: armor_head
      effects:
        - type: POISON
          immune: true
```

Der Aschefilter verkürzt neue Wither-Anwendungen um 30 %, ohne ihre Stärke zu ändern. Die Giftabwehr
blockiert neue Giftanwendungen; bereits vorhandenes Gift bleibt beim Aufsetzen unverändert.

## Herkunft und Integrationsgrenzen

`ignore_causes` verwendet ausschließlich den Cause, den Paper am Event meldet. Ein Cause bezeichnet
die Anwendungsart, **nicht** zuverlässig das verursachende Plugin oder den Boss. `PLUGIN` umfasst
verschiedene Plugins und Bossfähigkeiten gemeinsam, `UNKNOWN` liefert keine weitergehende Herkunft.
Es gibt daher keine vermeintlich sichere Ausnahme für einzelne Bossnamen, Skills oder Plugins.
Ein einzelnes ausgenommenes Item setzt andere weiterhin passende Resistenzitems nicht außer Kraft.

Bossfähigkeiten, die normale Potion-Events auslösen, werden nach diesen Regeln behandelt. Direkte
NMS-Manipulationen ohne Bukkit-Event, direkte Schadens-/Attributänderungen, visuelle Fakeeffekte oder
andere nicht als Potion-Anwendung ausgeführte Fähigkeiten sind damit nicht abgedeckt. Das betrifft
auch Soforteffekte, wenn deren nativer Anwendungspfad kein solches Event erzeugt. Die ursprüngliche
NMS-Verursacher-Entity ist im Bukkit-Potion-Event nicht zugänglich und kann bei der Ersatzanwendung
nicht zuverlässig weitergereicht werden; der Event-Cause bleibt erhalten.
Zusätzliche Metadaten oder eine vom Aufrufer eigens mitgelieferte neue NMS-Hintergrundkette sind im
Bukkit-Eingangseffekt ebenfalls nicht enthalten und können bei der Ersatzanwendung nicht rekonstruiert
werden. Die schon am Spieler vorhandenen nativen Hintergrundketten werden hingegen weiter von Paper
zusammengeführt und durch Immunität unverändert erhalten.

Andere Plugins sehen das abgesagte Originalevent und bei Verkürzung ein zusätzliches Event mit
verkürzter Dauer. Sie dürfen auch diesen Ersatz abbrechen; späteres absichtliches Wiederfreigeben
des Originals kann die Resistenz umgehen. Eine spezifische Eventreihenfolge unter Fremdplugins muss
auf Staging geprüft werden. Ein direkter äußerer NMS-`addEffect`-Aufruf erhält wegen des abgesagten
Originals weiterhin `false`, auch wenn der verkürzte Ersatz angenommen wurde. Der gemeinsame
`PotionApplications.apply`-Helper berücksichtigt dieses Ergebnis für eigene ressourcenabhängige
Aufrufer (`event_trigger.on_damage`); fremde Plugins benötigen bei Bedarf eine passende Integration.

Die NMS-Brücke verwendet die vorhandene Paper-26.1.2-Build-59-Abhängigkeit. Ein Paper-Versionswechsel
benötigt erneute native Prüfung. Echte Clients mit Nexo, die konkrete Bossplugin-Konfiguration und
Folia-Regionswechsel bleiben gesonderte Staging-Fälle.

## Ausgeführte Prüfungen

Prüfstand **22.11.2026**, JDK 25 und Maven aus IntelliJ:

- `mvn -o -B package`: **496 Tests**, keine Fehler oder übersprungenen Tests. Buildlog:
  `target/effect-resistance-build.log`; Artefakt: `target/NexoAddon-1.17.0.jar`.
- 14 Fälle in `EffectResistanceListenerTest`, sechs in `EffectResistanceConfigTest` und zwei zusätzliche
  Fälle in `PassiveEffectMechanicTest` prüfen Verkürzung, Immunität, Floors/Rundung/Grenzen,
  Mehrfachausrüstung, wiederholte/verschachtelte Anwendungen, eigene Ersatz- und passive Updates,
  stärkere/schwächere Quellen, Hintergrundanwendungen, fremde Abbrüche, Slot-/Set-/Configwechsel,
  Welt-/Jobvoraussetzungen, unbegrenzte Dauer und tatsächliche Config-Beispiele.
- `PaperEffectResistanceProbe`: **43 native Prüfungen auf Paper 26.1.2 Build 59 bestanden**. Echte
  `addEffect`-Aufrufe, sichtbare Effekte und Hintergrundketten, Weiterlaufen/Beförderung einer
  Hintergrundquelle, neue stärkere/schwächere Anwendungen, Immunität ohne Löschen alter Quellen,
  Cause-Weitergabe, fremde Veto-Listener, Mindest-/unbegrenzte Dauer, Mehrfachausrüstung, Slot-/Setwechsel
  und die tatsächliche `passive_effect`-Quellenverwaltung sind enthalten.
- Zusätzlich wurde der vorhandene `PaperPassiveProbe` gegen die aktuellen gemeinsamen Helfer ausgeführt:
  **46 native Prüfungen auf Paper 26.1.2 Build 59 bestanden**, einschließlich eigener/fremder Quellen,
  nativer Hintergrundketten, Attributen und Setwechseln. Beide isolierten Server wurden nach den Tests beendet.

`scripts/Prepare-PaperEffectResistanceProbe.ps1` bereitet aus vorhandenem Paper-JAR und bereits
akzeptierter EULA ein frisches isoliertes Serververzeichnis vor. Parameter: `-PaperJar`,
`-AcceptedEulaFile`, `-Maven`, `-RunDirectory`. Im erzeugten `server`-Verzeichnis startet
`java '-Djline.terminal=dumb' -Xmx1G -jar paper.jar --nogui` den Probe, der `PASS` oder `FAILED` schreibt
und den Server beendet. Er verwendet einen synthetischen Spieler mit echten Paper-Events und
Effektketten; Addon-/Nexo-Bootstrap und reale Bossplugins/Clients werden nicht gestartet.
