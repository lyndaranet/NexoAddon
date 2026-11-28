# Extra Jump (`extra_jump`)

Ermöglicht eine endliche Anzahl zusätzlicher Luftsprünge nach jeder bestätigten Landung. Für Paper auf der verwendeten Projektbasis 26.1.2; keine zusätzliche Folia-Unterstützung.

## Eingabe und Sprungbudget

Die Sprungtaste zweimal innerhalb von **sieben Serverticks** kurz drücken und dazwischen loslassen. Gehaltene Tasten und weitere Eingabeänderungen zählen nicht als neue Tastendrücke. Der erste Druck beim normalen Absprung darf der erste Teil des Doppeldrucks sein. Jeder weitere Luftsprung benötigt wieder ein neues Paar; am Boden wird kein zusätzlicher Impuls ausgelöst. Bei niedrigen TPS entspricht das Fenster entsprechend mehr Echtzeit.

Die Implementierung nutzt Papers [`PlayerInputEvent`](https://jd.papermc.io/paper/26.1.2/org/bukkit/event/player/PlayerInputEvent.html) und [`Input.isJump()`](https://jd.papermc.io/paper/26.1.2/org/bukkit/Input.html). Sie setzt **weder `allowFlight` noch `flying`** und fängt keine fremden Flugumschaltungen ab. Es gibt deshalb keine temporären Flugrechte, die beim Ablegen oder Deaktivieren wieder entfernt werden müssten.

Eine Landung erfordert zwei unmittelbar aufeinanderfolgende Serverticks mit Bodenmeldung, einer horizontal überlappenden Block-Kollisionsoberseite direkt unter den Füßen (1 mm Toleranz), nahezu unveränderter Fußhöhe und ohne Aufwärtsbewegung. Platten, Treppen und Zaunoberseiten werden anhand ihrer tatsächlichen Kollisionsformen geprüft. Ein clientseitiges `onGround`, Wandkontakt oder ein einzelner Bodentick genügt nicht. Ungeladene Chunks werden nicht nachgeladen.

Das Budget gehört zum Spieler und wird am Boden durch das erste gültige Item bestimmt. Die feste Reihenfolge lautet Haupthand, Nebenhand, Kopf, Brust, Beine, Füße. Mehrere Items addieren weder Anzahl noch Impuls. Während des Fluges gilt höchstens das bei der letzten Landung bestimmte Budget, zusätzlich begrenzt durch `count` der aktuell gültigen Quelle. Wechsel zu stärkeren Stiefeln, Ablegen/Anlegen oder eine andere Item-ID füllen nichts auf. Ohne gültige Ausrüstung beim letzten bestätigten Bodenkontakt gibt es bis zur nächsten Landung keine Sprünge. Am Boden kann die neue Ausrüstung nach zwei Beobachtungen verwendet werden.

## Konfiguration

| Schlüssel | Standard | Bedeutung |
|---|---|---|
| `slot` | `armor_feet` | `mainhand`, `offhand`, `any` (beide Hände), `armor_head`, `armor_chest`, `armor_legs`, `armor_feet` |
| `count` | `1` | Ganze Zahl 1–8, zusätzliche Luftsprünge pro Landung |
| `vertical_strength` | `0.6` | Neue Y-Geschwindigkeit, endlich, größer 0 und höchstens 2 Blöcke/Tick |
| `horizontal_impulse` | `0.25` | Zusätzlicher Impuls in horizontaler Blickrichtung, endlich, 0–2; vorhandene horizontale Bewegung bleibt erhalten, das Ergebnis wird auf 2 Blöcke/Tick begrenzt |
| `cooldown` | `0` | Gemeinsamer Spieler-Cooldown zwischen Luftsprüngen, Sekunden oder z. B. `2s`; gemeinsame Zeitparser runden auf ganze Sekunden |
| `worlds.allow` / `worlds.deny` | leer | Gemeinsame Weltbedingungen; Ausschluss hat Vorrang |
| `requires` | fehlt | Gemeinsame Job-/Level-/Prestige-Voraussetzungen |
| `conditions.sets` | leer | Gemeinsame Ausrüstungssetbedingungen, siehe [wiederverwendbare Setbedingungen](passive_effect.md#wiederverwendbare-setbedingungen) |

Unbekannte Felder, falsche Slots, Bruchteile bei `count` und nicht endliche/ungültige Zahlen deaktivieren die betroffene Mechanic mit einer Warnung. `uses` und Fallschadenschutz sind nicht Teil dieser Mechanic. Ein senkrechter Blick ohne horizontale Richtung fügt keinen Horizontalimpuls hinzu.

Vor dem Impuls werden Slot, Originalitem, aktuelle Definition, Welt-/Job- und Setbedingungen, Bewegungszustand, Budget und Cooldown erneut geprüft, auch nach den Schutzabfragen. Der Cooldown verwendet den vorhandenen persistenten Spieler-PDC-Helper mit einem gemeinsamen Schlüssel für alle `extra_jump`-Items. Itemwechsel, Landung, Reconnect und Reload umgehen einen laufenden Cooldown nicht.

## Beispiel: Windsprung-Stiefel

```yaml
windsprung_stiefel:
  itemname: "<aqua>Windsprung-Stiefel"
  material: LEATHER_BOOTS
  Mechanics:
    extra_jump:
      slot: armor_feet
      count: 1
      vertical_strength: 0.6
      horizontal_impulse: 0.25
      cooldown: 0s
```

Kopierbare Datei: [`EXTRA_JUMP_CONFIG_EXAMPLE.yml`](../../src/main/resources/examples/EXTRA_JUMP_CONFIG_EXAMPLE.yml).

## Zustände, Schutz und Grenzen

- Creative/Spectator, vorhandenes `allowFlight`, aktiver Pluginflug, Gleiten, Fahrzeuge, Schwimmen/Wasser/Lava und Riptide sperren den Sprung. Getragene Brustitems mit der `GLIDER`-Komponente (insbesondere Elytren) haben bereits vor Beginn des Gleitens Vorrang, damit der Luftsprung die Gleitaktivierung nicht übernimmt. Nach Verlassen dieser Zustände wird eine neue Landung benötigt.
- Erfolgreiche Teleports (auch innerhalb derselben Welt), Weltwechsel, Tod, Respawn, Logout, Join und Mechanic-Reload verwerfen Budget und Tastensequenz. Eine Ankunft in der Luft erteilt nichts; eine Ankunft auf Boden kann erst nach zwei neuen bestätigten Beobachtungen wieder freischalten. Abgebrochene Teleports ändern den Zustand nicht. Disable beendet die Paper-Task und verwirft den Sitzungszustand; fremde Flugrechte bleiben bestehen.
- Fallstrecke, Unverwundbarkeit und Schadensereignisse werden nicht verändert. Es gibt keine pauschale Fallschadenimmunität. Die weitere Flugbahn und Vanilla-/Servermechaniken bestimmen den tatsächlichen Schaden; fremde Plugins oder spezielle Landeblöcke können ihn weiterhin beeinflussen.
- `ItemProtection` prüft `canUse` und `canInteract` am Start und am rechnerischen Endpunkt des ersten Impulsticks. Für PlotSquared gelten echte Owner-/Trusted-/Member-Rechte über `isAdded` (Member nur bei Online-Owner), Denied-Listen und native Admin-Interaktionsrechte. Der reine Ban-Check des ProtectionLib-Plotadapters wird ersetzt; weitere Schutzadapter und ihre Ablehnungen bleiben aktiv. Adapterfehler verweigern den Sprung. Das sind Nutzungs-/Interaktionsrechte, keine allgemeine Bewegungs- oder Flugerlaubnis. Es werden keine Bau-/Abbaurechte für Bewegung verlangt und keine künftige Flugbahn vorab autorisiert. Normale `PlayerMoveEvent`-/Velocity-Schutzregeln bleiben aktiv; es gibt keinen Teleport oder Anticheat-Bypass.
- Die vorhandenen Bewegungsmechaniken besitzen keinen gemeinsamen Anticheat-Freigabeadapter. Insbesondere wird das pauschale `allowFlight`-Verfahren des Grappling Hooks nicht übernommen. Anticheats (z. B. Vulcan) müssen serverseitige Sprungimpulse akzeptieren oder vom Betreiber passend konfiguriert werden. Schutzplugin-Regeln über die ganze Flugbahn bleiben Aufgabe ihrer Bewegungslistener.
- Die Bodenmeldung und Eingaben stammen weiterhin vom Client. Geometrie und zwei Beobachtungen härten die Budgetfreigabe ab, ersetzen aber kein Anticheat. Direkte Positionsmanipulation ohne Bukkit-Teleportereignis und Zustandswechsel zwischen zwei Beobachtungen sind nicht vollständig beobachtbar. Bewegliche Entitäten/Fahrzeuge zählen nicht als Blocklandefläche; zwei bestätigte Bodenticks können sehr schnelles erneutes Abspringen bewusst verzögern.
- Bei nachträglich verworfenem oder verändertem Velocity-Paket wird ein bereits abgebuchter Sprung nicht zurückerstattet. Damit können externe Ablehnungen kein wiederholbares Budget erzeugen. Das betrifft keine vor dem Impuls abgelehnten Schutz-/Voraussetzungsprüfungen.

Automatisierte Prüfungen und die verbleibende Client-Testliste stehen im [Prüfbericht](../verification/extra_jump-2026-11-22.md).
