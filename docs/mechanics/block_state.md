# Block State

`Mechanics.block_state` ändert per Rechtsklick mit der Haupthand genau eine Eigenschaft am
angeklickten Vanilla-Block. Ein Item wählt eine Operation und eine explizite Material-Allowlist.
Es gibt keinen Radius, Materialwechsel, Drop oder eigenen Nexo-Blockzustand.

| Key unter `Mechanics.block_state` | Typ | Default / Bedeutung |
|---|---|---|
| `operation` | String, Pflicht | `rotate_facing`, `cycle_axis` oder `toggle_open` (Groß-/Kleinschreibung egal) |
| `materials` | nicht leere Liste, Pflicht | Vanilla-Materialnamen; auch `minecraft:oak_stairs`. Alle Einträge müssen zur Operation passen. |
| `cooldown` | Integer | `0`; Sekunden, Bereich `0..86400`, pro Spieler und Nexo-Item-ID |
| `uses` | Abschnitt | Gemeinsame MechanicLimits: `max`, `on_empty: destroy\|keep\|consume`, optional `lore` |
| `worlds` | Abschnitt | Gemeinsame MechanicLimits: `allow`, `deny`; `deny` hat Vorrang |
| `requires` | Abschnitt | Gemeinsame MechanicLimits: `job`, `min_level`, `min_prestige`, optional `message` |

`cooldown` akzeptiert hier ausschließlich ganze Sekunden, keine Zeitstrings. Die übrigen
Limit-Details stehen in [`_limits.md`](../_limits.md). Es gibt keine zusätzlichen
Permission-, Sound-, Partikel- oder `messages`-Config-Keys für diese Mechanic.

`rotate_facing` nutzt Bukkit `Directional`: NORTH → EAST → SOUTH → WEST → NORTH und
überspringt nicht zulässige Richtungen. Ein bisher vertikales Facing beginnt bei NORTH
beziehungsweise der ersten erlaubten horizontalen Richtung. Mindestens zwei horizontale
Richtungen müssen unterstützt sein. `cycle_axis` nutzt `Orientable`: X → Y → Z → X,
ebenfalls nur mit erlaubten Achsen und mindestens zwei Auswahlmöglichkeiten. `toggle_open`
invertiert ausschließlich `Openable.open`, etwa bei Türen, Falltüren und Zauntoren.

Unbekannte Operationen, fehlende/leere Listen, Item-Materialien, unbekannte Materialien und
unpassende Eigenschaften lehnen die gesamte `block_state`-Konfiguration des Items ab.
Die Warnung enthält Item-ID, `Mechanics.block_state` und den Fehlergrund. Beispiel:
`cycle_axis` mit `OAK_STAIRS` ist ungültig. Betten und Truhen sind als mehrteilige
Facing-Ziele bewusst ausgeschlossen, da deren Ausrichtung allein keine konsistente
horizontale Blockstruktur ergibt. Andere Mechaniken des Items werden weiterhin geladen.
Pro Werkzeug sollte nur eine Mechanic mit derselben Rechtsklick-Aktivierung konfiguriert sein.

## Beispiele

```yaml
stair_wand:
  material: STICK
  Mechanics:
    block_state:
      operation: rotate_facing
      materials: [OAK_STAIRS, STONE_BRICK_STAIRS]
      cooldown: 1
      uses:
        max: 100
        on_empty: keep
        lore: '<gray>Nutzungen: <white>{uses}/{max}'
      worlds:
        allow: [plots]
        deny: []
      requires:
        job: baumeister # muss im installierten JobSystem existieren
        min_level: 20
        min_prestige: 0
        message: '<red>Baumeister Level <level> benötigt.'

log_wand:
  material: STICK
  Mechanics:
    block_state:
      operation: cycle_axis
      materials: [OAK_LOG, STRIPPED_OAK_LOG, SPRUCE_LOG]
      uses:
        max: 100
        on_empty: keep
      worlds:
        allow: [plots]

door_wand:
  material: STICK
  Mechanics:
    block_state:
      operation: toggle_open
      materials: [OAK_DOOR, IRON_DOOR, OAK_TRAPDOOR, OAK_FENCE_GATE]
      cooldown: 1
      uses:
        max: 100
        on_empty: keep
      worlds:
        allow: [plots]
```

Eine direkt ladbare Beispieldatei liegt unter
[`BLOCK_STATE_CONFIG_EXAMPLE.yml`](../../src/main/resources/examples/BLOCK_STATE_CONFIG_EXAMPLE.yml).
Die Job-Voraussetzung ist dort zur Anpassung an den Server auskommentiert.

## Zustände und Türen

Die Mechanic klont die vollständige vorhandene BlockData und verwendet nur den Setter der
gewählten Eigenschaft. Waterlogging, Treppenhälfte und -form, Türanschlag, Powered und alle
weiteren Eigenschaften bleiben erhalten. Schreiben ohne Physik verhindert zusätzliches
Vanilla-Umschalten beziehungsweise eine automatische Synchronisierung nur einer Türhälfte.
Es wird keine neue Standard-BlockData aus dem Material aufgebaut.

Bei Bukkit-Türen gehören die untere und obere Hälfte zu einer Transaktion, unabhängig davon,
welche angeklickt wurde. Material, entgegengesetzte Hälften und sämtliche anderen Eigenschaften
müssen zusammenpassen. Beide Positionen werden vor der Vormerkung und unmittelbar vor dem
Schreiben autorisiert; anschließend müssen beide vollständigen Sollzustände übereinstimmen.
Dies gilt auch für `rotate_facing` auf Türen. Fehlende, gemischte oder widersprüchliche
Türhälften werden nicht repariert oder teilweise geändert. Zwei nebeneinanderstehende Türen
sind zwei getrennte Türen; die Nachbartür wird nicht mitgeschaltet.

Nexo Custom Blocks und Furniture werden über die Nexo-APIs anhand der Position und Mechanic
erkannt, nicht anhand einer Material-Heuristik. Ein freigegebenes Vanilla-Trägermaterial
ermöglicht damit keinen Zugriff auf ein Nexo-Objekt; beide Türpositionen werden geprüft.
Bei API-Fehlern erfolgt keine Änderung. Die gemeinsame Erkennung liegt in `PlacementSupport`
und verwendet die APIs der eingebundenen Nexo-Version 1.22.0-dev.7. Temporäre Positionen
aus `temporary_blocks` sind für diese Mechanic ebenfalls gesperrt.

Bei ignorierten/fehlgeschlagenen Writes wird der gesicherte BlockState ohne Physik
wiederhergestellt, soweit die Position noch den eigenen Sollzustand trägt. Fremde
Ersatzblöcke werden wie bei `block_transform` nicht überschrieben. Fehlgeschlagene
Wiederherstellungen werden geloggt; sie gelten niemals als abrechenbarer Erfolg.

## Schutz, Interaktion und Abrechnung

`BlockStateAccess` verwendet die gemeinsame `ProtectionQueries`-Discovery direkt, damit von
ProtectionLib verschluckte Providerfehler keinen Zugriff erlauben. Andere registrierte Provider
müssen Break-, Build-, Interact- und Use-Rechte an jeder Position bestätigen.

Bei PlotSquared gelten Änderungsrechte über `plot.isAdded` mit Owner/Trusted und dessen
Online-Owner-Regel für Member. Ein öffentlicher Use-/Interact-Schalter allein genügt nicht.
Verweigerte Spieler, fremde/unbeanspruchte Plots und Straßen werden abgewiesen; außerhalb
einer PlotArea gelten die übrigen Schutzprüfungen. Diese konservative Policy entspricht
`mob_pull`; Plot-Admin-Bypasses werden nicht eigens nachgebildet.

WorldGuard prüft Build mit BLOCK_BREAK und BLOCK_PLACE an jeder Position. Für Openable-Ziele
kommen INTERACT und USE hinzu; der native Session-Bypass wird berücksichtigt. LWC und
LockettePro werden für Openable-Ziele über dieselbe Sperrprüfung wie bei `container_sort`
gefragt, bei Türen für beide Hälften. Unverfügbare/inkompatible Schutzabfragen verweigern
den Vorgang.

Der Listener wartet bis zur abschließenden MONITOR-Grenze, bevor er den Klick übernimmt.
Ablehnungen von LOWEST bis HIGHEST sowie von vorher ausgeführten MONITOR-Listenern führen
zu keiner Vormerkung. Beim übernommenen Klick werden Vanilla-Block- und Item-Verwendung
unterdrückt, auch bei leeren Nutzungen, Cooldown oder verweigertem Zugriff. Weitere
Block-/Luft-/Offhand-Interaktionen desselben Spielers im Aktivierungstick werden ebenfalls
unterdrückt. Eine bereits wartende Aktivierung kann keine zweite vormerken.

Der eigentliche Commit läuft einen Tick später auf dem Player-Scheduler. Vollständiger
Blockzustand, Schutz, Welten/Job, Konfigurationsidentität, ausgewählter Slot, konkretes
NMS-Itemexemplar und dessen Inhalt werden erneut geprüft. Ungeladene beziehungsweise auf
Folia nicht dem Thread gehörende Positionen werden verweigert, ohne Chunks zu laden.
Itemtausch, Logout, Tod, Weltwechsel oder Reload können keinen Verbrauch auf ein anderes
Exemplar umleiten. Eine Nutzung und der Cooldown werden erst nach vollständiger
Bestätigung gebucht; ungeeignete, unveränderte, geschützte und fehlgeschlagene Ziele sind frei.

Bukkit schreibt MONITOR als reine Beobachtungsphase vor. Die eigene finale Unterdrückung
ist hier die Übergabe an die Mechanic; fremde Plugins dürfen danach die Freigabe nicht
verändern. Eine spätere erneute `setCancelled(true)`-Zuweisung ist von den bereits eigenen
DENY-Werten im Bukkit-Event nicht unterscheidbar. Das ist eine API-Grenze und muss mit dem
tatsächlichen Staging-Pluginbestand geprüft werden. Späteres Wiederfreigeben wird beim
Commit erkannt und verwirft die Vormerkung. Ein Plugin, das trotz DENY selbst die Welt
ändert, fällt zusätzlich durch den vollständigen Zustandsvergleich auf.

Language-Keys: `nexoaddon.block_state.success`, `.denied`, `.changed`, `.empty`, `.cooldown`
(letzterer mit `{0}` für Sekunden). Optionaler `LanguagePlayer`, deutscher MiniMessage-
Fallback und Actionbar folgen den bestehenden Mechaniken. DE/EN-Import:
[`block_state_languages.sql`](../../src/main/resources/block_state_languages.sql).

## Verifikation und offene Staging-Fälle

Automatisierte Tests prüfen Operationen einschließlich Wrap-around und eingeschränkter
Auswahl, Eigenschaftserhalt, Config-Validierung und Item-ID im Ladefehler, Materialfilter,
Nexo-/Furniture-Abweisung, Türpaarplanung, verzögerte Einzelaktivierung, Schutz-Nachprüfung,
Wiederherstellung und erfolglose Abrechnung. Die Bukkit-/Provider-Verträge werden dabei
mit zustandsbehafteten Test-Doubles geprüft; ein echter Paper-Server wird nicht gestartet.

Ausgeführt am 19.11.2026 mit JDK 25 (Compiler-Release 21): vollständiger Modul-Build
`mvn -o -B clean verify`, **BUILD SUCCESS**, 249 Tests, keine Fehler und keine übersprungenen
Tests. Davon sind 35 Tests für `block_state` neu. Das fertige, mit Shade gebaute Plugin liegt
unter `target/NexoAddon-1.17.0.jar`; Klassen, Beispieldatei und Language-SQL sind im JAR geprüft.
`git diff --check` meldet keine Whitespace-Fehler. Bestehende API-/JDK-Deprecation-Warnungen
bleiben bestehen.

Vor Produktivbetrieb auf Staging prüfen:

- Fremde Plots mit öffentlichen Use-/Interact-Flags, Owner/Trusted/Member mit Owner online
  und offline, verweigerte Spieler, Straßen, unbeanspruchte und verbundene Plots.
- WorldGuard Build/BLOCK_BREAK/BLOCK_PLACE/USE/INTERACT-Deny und nativer Bypass; LWC-/
  LockettePro-Sperre jeweils nur auf der oberen beziehungsweise unteren Türhälfte.
- Reale Haupt-/Offhand- und Block-/Luft-Paketfolgen mit Stick sowie platzier-/benutzbaren
  Items, schnellen Rechtsklicks und Cooldown 0: genau eine Änderung/eine Nutzung je Aktivierung.
  Zusätzlich späte HIGHEST-Ablehnung und MONITOR-Verhalten aller eingesetzten Schutzplugins.
- Beide angeklickten Hälften von Holz-/Eisentüren; fehlende/widersprüchliche Hälften,
  Redstone/Powered, Türanschlag und Türen an Schutzgrenzen. Eine Nachbartür bleibt separat.
- Wassergetränkte obere Ecktreppen und Falltüren: alle übrigen Eigenschaften exakt erhalten;
  Nexo-Blöcke sowie Furniture mit Block-/Paket-Hitboxen und freigegebenem Trägermaterial.
- Folia-Regionsgrenzen, Itemtausch/Drop/Logout/Reload während des vorgemerkten Ticks und
  tatsächliche PDC-/Lore-Abrechnung einschließlich letzter Nutzung und Language-Ausgabe.
