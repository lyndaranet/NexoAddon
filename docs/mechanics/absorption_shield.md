# Absorption Shield

`absorption_shield` gewährt eine endliche Menge zusätzlicher Absorption. **2 Absorptionspunkte entsprechen einem Schutzherz**; `points: 8` sind vier Herzen. Schaden verbraucht die Punkte tatsächlich. Ausrüsten, Login, Quellenwechsel und erneute Ausrüstungsprüfungen gewähren keinen neuen Schutz.

Vollständige Beispiele für Steinpanzer und einen eigenständigen Rechtsklick-Talisman: [ABSORPTION_SHIELD_CONFIG_EXAMPLE.yml](../../src/main/resources/examples/ABSORPTION_SHIELD_CONFIG_EXAMPLE.yml).

## Steinpanzer

```yaml
steinpanzer:
  material: DIAMOND_PICKAXE
  itemname: "<gray>Steinpanzer"
  Mechanics:
    charged_ability:
      id: steinpanzer
      slot: mainhand
      threshold: 30
      cooldown: 20s
      triggers:
        - event: block_break
          blocks: [STONE, DEEPSLATE]
      action:
        type: absorption_shield
        points: 8
        duration: 10s
```

Der 30. gültige Steinabbau gewährt bis zu vier zusätzliche Schutzherzen für maximal 10 Sekunden. Verbrauch und verlorene Ausrüstungsbedingungen können die Laufzeit verkürzen. Die [Charged Ability](charged_ability.md) verbraucht Ladungen und startet ihren vorhandenen persistenten Cooldown **nur nach einem gemessenen positiven Zuwachs** des tatsächlichen Absorptionswerts. Abgelehnte Quellen oder fehlende native Kapazität lassen Ladungen erhalten; es gibt keinen automatischen Retry.

## Eigenständige Mechanic und Schema

```yaml
schildtalisman:
  material: AMETHYST_SHARD
  itemname: "<aqua>Schildtalisman"
  Mechanics:
    absorption_shield:
      id: schildtalisman
      slot: offhand
      points: 8
      duration: 10s
      cooldown: 20s
```

Ein Rechtsklick fordert die erste berechtigte Quelle in der bestehenden Reihenfolge Haupt-/Nebenhand/Kopf/Brust/Beine/Füße an. Es wird ausschließlich das Haupthand-Interaktionsereignis verarbeitet; die Schildquelle darf trotzdem in der Nebenhand oder einem Rüstungsslot liegen. Verweigerte Itemnutzung wird berücksichtigt. Die Mechanic verbraucht kein Item.

| Feld | Bedeutung |
|---|---|
| `points` | Pflicht; positive endliche Zahl, auch Bruchteile. Einheit Schadenspunkte, **2 = 1 Herz**. Innerhalb des nativen Float-Wertebereichs. |
| `duration` | Pflicht; vorhandener Zeitparser: Zahl in Sekunden oder `10s`, `2min` usw.; auf ganze Sekunden gerundet, mindestens 1 Sekunde. Absolute Ablaufzeit, spätestens beim folgenden Tick überprüft. |
| `id` | Nur eigenständig: exakte stabile Quellen-ID, Standard Nexo-ID. Gleiche ID teilt Quellensperre und Cooldown. |
| `slot` | Nur eigenständig: Standard `mainhand`; vorhandene Regeln mit `offhand`, `armor_head/chest/legs/feet`, `any` (= Hände). |
| `cooldown` | Nur eigenständig: Standard 0; vorhandener Zeitparser. Startet nur bei Zusatzschutz. Als Charged-Aktion gilt deren Cooldown. |
| `worlds`, `requires`, `conditions.sets` | Gemeinsame Welt-/Job-/Level-/Prestige-/Setprüfungen. Für Charged-Aktionen an der Fähigkeit konfigurieren, nicht unter `action`. |

Unbekannte Felder, ungültige Mengen/Dauer oder Bedingungen laden die Mechanic nicht. `uses`, automatisches Auffüllen und additive Kombination eigener Quellen sind nicht vorgesehen. Paper-Serverlimits und fremde Attributmodifikatoren können die tatsächliche Gewährung begrenzen. Nur der bestätigte Zuwachs wird der Quelle gutgeschrieben.

## Quellen und Verbrauch

Jede erfolgreiche Aktivierung besitzt Restmenge, unveränderliche Ablaufzeit und eine Bindung an das ursprüngliche Item-Exemplar im ursprünglichen physischen Slot. Die native Stack-Identität und die gemeinsamen Slot-/Bedingungs-/Setprüfungen werden wiederverwendet. Andere Exemplare gelten nicht als Ersatzquelle. Ein Watcher je Spieler prüft aktive Schilde jede Tick; es gibt keinen Task je Quelle, der Schutz erneuert.

Es wirkt das **Maximum der eigenen Restmengen**, niemals deren Summe. Eine neue Quelle wird nur akzeptiert, wenn sie dieses Maximum erhöht; nur die Differenz wird gewährt. Beispiel: A besitzt 8 Punkte. B mit 4 wird abgelehnt, B mit 12 gewährt weitere 4. Schaden von 3 reduziert A auf 5 und B auf 9. Ablegen von B lässt nur die bereits reduzierten 5 Punkte von A übrig. Ein Quellenwechsel erzeugt keinen unversehrten Ersatzschild.

Bestätigter Absorptionsverbrauch wird parallel von **allen** eigenen Quellen abgezogen. Rechnerisch wird eigener Schutz vor fremdem Schutz verbraucht. Vollständig verbrauchte Quellen liefern nichts mehr. Eine andere, bisher nicht laufende Quelle kann durch eine neue ausdrückliche Aktivierung Zusatzschutz gewähren; die Ausrüstungsprüfung allein tut das nie.

**Dieselbe Quelle** bleibt bis zu ihrer ursprünglichen Ablaufzeit gesperrt, auch nach vollständigem Verbrauch, Ablegen, Bedingungsverlust, Tod, Logout oder Reload. Der Spieler-PDC speichert die Sperre unter `nexoaddon:absorption_shield_source_cooldown/<Hash>`. Quellen heißen `item:<id>` bzw. `charged:<ability-id>`; sie sind getrennte Aktivierungsquellen, teilen jedoch dieselbe nicht additive Verwaltung. Normale Mechanic-/Charged-Cooldowns sind zusätzliche, unabhängige Sperren und bleiben unverändert erhalten.

## Paper-API und fremde Absorption

Geprüft: `PassivePotionTracker`, `PotionApplications`, gemeinsame Ausrüstungsprüfungen und die eingebundenen `paper-api:26.1.2.build.59-stable` / `paper-nms:26.1.2.build.59-stable-SNAPSHOT`. Die Bytecodeprüfung mit `javap` bestätigt, dass `setAbsorptionAmount(double)` intern auf **MAX_ABSORPTION** begrenzt wird. Bei Kapazität 0 gewährt ein nacktes `setAbsorptionAmount(8)` nichts. Die native Schadensanwendung verbraucht `DamageModifier.ABSORPTION` erst nach der Handlerliste; auch vollständige Absorption mit Endschaden 0 verbraucht Schildpunkte, abgebrochener Schaden nicht.

Eine normale Absorptions-Potion setzt `max(bisheriger Wert, Potionmenge)` und bietet keine eigene Restquelle. Die eingebundene API besitzt kein Ereignis für jede direkte Änderung des Absorptionswerts. Daher werden **kein Absorptions-Potion und keine alten Gesamt-Snapshots** für eigene Schilde verwendet. Die Verwaltung erhöht ausschließlich einen eindeutig benannten transienten Kapazitätsmodifikator; fremde Basiswerte/Modifikatoren werden nicht überschrieben.

Ablauf oder Beendigung ziehen nur die bekannte eigene Restmenge vom **aktuellen** Gesamtwert ab. Beispiel: Fremde 4 + eigene 8 = 12; nach 3 verbrauchten Punkten bleiben eigene 5 + fremde 4. Beim eigenen Ablauf werden 5 entfernt, nicht der alte Gesamtwert 4 zurückgeschrieben. Beobachtete Zuwächse sind fremd. Schadensbelege verhindern, dass ein Fremdzuwachs im selben Tick eigenen Verbrauch verdeckt und Schutz auffüllt.

**Fremde Absorptions-Potions haben Vorrang:** Bei einem beobachteten, zu diesem Zeitpunkt nicht abgebrochenen `EntityPotionEffectEvent` für Absorption enden eigene Schilde vor der nativen Übernahme. Das gilt auch für Änderung, Entfernung, Milch und Ablauf eines vorhandenen Effekts. So kann ein goldener Apfel seine Herzen gewähren, ohne beim späteren eigenen Ablauf gelöscht zu werden. Eigene Quellensperren bleiben erhalten. Bereits abgebrochene Potion-Ereignisse beenden keinen Schild. Fremde Potions werden weder entfernt noch mit einem früheren Zustand restauriert.

**Herkunftsgrenzen:** Paper speichert nur eine gemeinsame Zahl. Identische direkte Überschreibungen und sich ausgleichende unbekannte NMS-/Pluginänderungen sind nicht unterscheidbar. Ein beobachteter Rückgang ohne erklärenden Schadensbeleg führt deshalb konservativ zum Aufgeben eigener Eigentumszuordnung; der möglicherweise fremde Rest wird später nicht gelöscht. Ein Austausch bei identischem Zahlenwert ist dagegen nicht erkennbar. Beliebige direkte Schreibzugriffe, künstlich gesendete Schadensereignisse, nach MONITOR noch abgebrochene Potion-Ereignisse und im selben Aufruf verschachtelte fremde Schäden/Änderungen lassen sich mit dieser API nicht vollständig zuordnen. Für vollständige Herkunftsgarantien müssen die beteiligten Plugins einen gemeinsamen Absorptionsdienst oder einen Adapter benutzen.

Wenn ein Plugin fremde Punkte in unserer Kapazität ablegt, bleibt nötigenfalls ausschließlich der transiente **Kapazitätsmodifikator** bestehen, bis seine Entfernung den fremden Wert nicht mehr begrenzen würde. Diese Kapazitätslease gewährt keine Punkte. Sie wird während der Laufzeit geprüft und kann bei Login/Listenerersetzung wieder aufgenommen werden. Logout/Shutdown stoppen ihre Tasks, ohne den fremden Rest durch Kapazitätsentfernung abzuschneiden. Fremde Plugins sollten eigene Kapazität bereitstellen. Nach einem harten Prozessabbruch sind transiente Kapazität und opake Eigentumsänderungen nicht sicher rekonstruierbar.

## Lifecycle und Verifikation

Abschlussprüfung am **22.11.2026**: `mvn -o package` erfolgreich, **574 Tests**, keine Fehler/übersprungenen Tests; darunter **23 Schildtests** und **32 Charged-Ability-Tests**. Protokoll: `logs/absorption-shield-build.log`. JAR-Inhalt mit Mechanic, Verwaltung und Beispiel-YAML geprüft; `git diff --check` ohne Whitespacefehler.

Zusätzliche echte Paper-Probe auf **26.1.2-74-e4e17fc**: **31 native Prüfungen bestanden**, einschließlich realem Teil-/Vollverbrauch, Ablauf, fremden Absorptions-Potions vor/nach der Aktivierung, mehreren Quellen, abgebrochenem Schaden, direkten Fremdzuwächsen/Ersatzwerten, einem opaken NMS-Wert über der Kapazitätsgrenze sowie Steinpanzer und persistenter Cooldown-Abrechnung. Abschließendes Ergebnis: `C:/temp/nexo-absorption-probe-20261122/server/PASS`; Log `console-final-verified.log` im selben Verzeichnis. Der isolierte Server wurde anschließend regulär heruntergefahren. Begrenzung: synthetisch verbundener Spieler, injizierte Uhr und manuell ausgeführte Watcher; Nexo wurde nicht gestartet.

Ablegen, Ersatzexemplar, anderer Slot oder verlorene Welt-/Job-/Setbedingung beendet die betroffene Quelle spätestens beim nächsten Tick. Vor Schaden wird zusätzlich geprüft; nötigenfalls wird nur der bereits vorberechnete Absorptionsanteil korrigiert. Tod, Logout, Reload und Disable entfernen ausschließlich bekannte eigene Restpunkte. Kein Login/Reload/Ausrüstungswechsel vergibt einen neuen Schild. Quellensperren und bestehende Cooldowns bleiben im Spieler-PDC; sie laufen offline weiter. Bereits verbrauchter Schutz wird nicht restauriert.

`AbsorptionShieldTest` prüft Einheiten, Bruchteile, Teil-/Vollverbrauch, Ablauf, Quellenkombination, Ablehnung, fremde Zuwächse/Ersatzwerte, Potion-Vorrang, Kapazitätsleases und Lifecycle. `ChargedAbilityTest` prüft Ressourcenverbrauch nur nach zusätzlichem Schutz und unveränderte Ladungen/Cooldowns bei Ablehnung.

Eine native Paper-Probe steht in [PaperAbsorptionShieldProbe.java](../../src/integration/java/zone/vao/nexoAddon/items/mechanics/PaperAbsorptionShieldProbe.java). [Prepare-PaperAbsorptionShieldProbe.ps1](../../scripts/Prepare-PaperAbsorptionShieldProbe.ps1) baut sie in einem frischen isolierten Verzeichnis außerhalb von Pfaden mit `!`; Parameter: `-PaperJar`, vorhandene `-AcceptedEulaFile`, `-Maven`, `-RunDirectory`. Sie nutzt echte Paper-Schadens-/Potion-/Attributpfade mit synthetisch verbundenem ServerPlayer, injizierter Uhr und manuell ausgeführten Watchern. Charged Ability erhält gültige Blockabbau-Belege. Nexo-Klassen sind nur für Eventsignaturen vorhanden; Nexo wird nicht gestartet. Ein echter Client-/Nexo-Miningpfad wird damit nicht behauptet.

Auf Staging verbleiben echte Client-Abbauten, Nexo-Items und Ersatzexemplare, Set-/Jobwechsel, goldene/verzauberte Äpfel und Milch mit dem vollständigen Pluginbestand, andere Absorptionsplugins sowie echter Tod/Reconnect/Reload/Neustart. Folia und regionsübergreifende Ereignisse sind separat zu prüfen.
