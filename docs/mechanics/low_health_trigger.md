# Low Health Trigger

`Mechanics.low_health_trigger` führt beim bestätigten Übergang von oberhalb auf oder unter eine Lebensschwelle eine endliche Aktion auf dem Spieler aus. Bloßes Ausrüsten, Login, Reload, Änderungen der Maximalgesundheit oder anhaltend niedrige Gesundheit lösen keine Aktion aus.

## Konfiguration

| Feld | Bedeutung |
|---|---|
| `id` | Pflicht: stabile, exakte Fähigkeits-ID. Ausrüstungsteile derselben ID teilen Erholungssperre und Cooldown. |
| `slot` | Standard `mainhand`; gemeinsame Slotregeln: `mainhand`, `offhand`, `armor_head`, `armor_chest`, `armor_legs`, `armor_feet`, `any` (Haupt-/Nebenhand). |
| `threshold` | Pflicht: positive Lebenspunkte als Zahl (2 Punkte = 1 Herz) oder Prozentstring, z. B. `"30%"`. Prozente beziehen sich auf den aktuellen Wert von `MAX_HEALTH`, einschließlich Modifikatoren. |
| `recovery` | Pflicht: größere Schwelle in derselben Einheit wie `threshold`, z. B. `"60%"`. Erneute Freigabe bei **mindestens** diesem Wert. |
| `cooldown` | Standard `0`; bestehender Zeitparser: Sekunden oder z. B. `90s`. Startet nur bei tatsächlicher erfolgreicher Wirkung. |
| `action.type` | `effects` (Standard) oder `absorption_shield`. |
| `action.effects` | Bestehendes Effektschema: nicht leere Liste aus `type`, `amplifier` (0 = I), `duration` (ganze Sekunden). Ausschließlich vom Server als beneficial klassifizierte Effekte. |
| `action.points`, `action.duration` | Bei `absorption_shield`: Punkte und Dauer nach den bestehenden [Schildregeln](absorption_shield.md). |
| `worlds`, `requires` | Gemeinsame [Welt-/Job-/Level-/Prestigebedingungen](../_limits.md). |
| `conditions.sets` | Gemeinsame [Ausrüstungssetbedingungen](passive_effect.md). |

Unbekannte Felder, ungültige Zahlen, Prozentwerte außerhalb `(0, 100]`, fehlende/zu niedrige Erholungsschwelle, gemischte Einheiten und ungültige Aktionen laden die Mechanik nicht. `uses`, Befehle und geplante Schadensaktionen sind hier nicht vorgesehen. Definitionen derselben ID müssen bezüglich Schwellen, Cooldown und Aktion identisch sein; Slot und Voraussetzungen dürfen sich unterscheiden. Bei Konflikten werden alle Quellen dieser ID deaktiviert und protokolliert. Neue IDs beschreiben absichtlich unabhängige Fähigkeiten.

## Beispiel: Zweiter Atem

Vollständige Datei: [LOW_HEALTH_TRIGGER_CONFIG_EXAMPLE.yml](../../src/main/resources/examples/LOW_HEALTH_TRIGGER_CONFIG_EXAMPLE.yml).

```yaml
zweiter_atem:
  material: IRON_CHESTPLATE
  itemname: "<green>Zweiter Atem"
  Mechanics:
    low_health_trigger:
      id: second_wind
      slot: armor_chest
      threshold: "30%"
      recovery: "60%"
      cooldown: 90s
      action:
        type: effects
        effects:
          - type: REGENERATION
            amplifier: 1
            duration: 5
```

Bei 20 maximalen Lebenspunkten muss tatsächlicher Schaden von **mehr als 6 auf höchstens 6** Punkte führen. Regeneration II hält fünf Sekunden. Der erfolgreiche Effekt startet 90 Sekunden Cooldown. Zusätzlich muss die Gesundheit mindestens 12 Punkte erreichen, bevor ein neuer Übergang auslösen kann. Bei 40 Maximalpunkten gelten entsprechend 12 und 24 Punkte. Absolut konfigurierte Schwellen bleiben unverändert.

Eine Schildaktion verwendet dieselbe Trigger- und Erholungslogik:

```yaml
action:
  type: absorption_shield
  points: 8
  duration: 5s
```

## Schadensbestätigung und Auslösung

Der Listener erfasst Ausrüstung und Gesundheit vor Schaden und bestätigt den Verlust auf dem Spielerthread nach Abschluss des nativen Schadenspfads. Nachfolgende Schadens-/Heilungsereignisse liefern Zwischenwerte für mehrere Ereignisse innerhalb eines Ticks. Späte Abbrüche und endgültige Schadensänderungen werden erneut gelesen; positiver berechneter Schaden allein reicht nicht. Vollständig absorbierter, abgebrochener oder nicht angewendeter Schaden zählt nicht. Vorher-/Nachhervergleich verwendet dieselbe aktuelle Maximalgesundheit am Messendpunkt; eine reine Attributänderung erzeugt keinen Lebensübergang.

Ein toter, ungültiger oder ausgeloggter Spieler erhält keine Aktion. Ein durch ein Vanilla-Totem geretteter, tatsächlich lebender Spieler kann bei bestätigtem Verlust auf die Schwelle auslösen. Ein Custom-Totem, das das Schadensereignis abbricht, zählt nicht als Schadensübergang. Bereits stärkere/längere Totem-Regeneration kann den neuen Effekt ablehnen: dann beginnt kein Cooldown. Wird der Spieler vor der Auswertung wieder über die Auslöseschwelle geheilt, gibt es keine nachträgliche Rettungswirkung.

Jedes bestätigte Unterschreiten verbraucht **höchstens einen Versuch pro Fähigkeits-ID**, auch während eines Cooldowns oder bei inzwischen verlorener Ausrüstung/Voraussetzung. Die Erholungssperre wird vor jeder Aktion gespeichert. Abgelehnte/fehlgeschlagene Aktionen werden nicht automatisch wiederholt. Cooldownablauf allein gibt die Fähigkeit nicht frei. Auch zuerst bei niedriger Gesundheit beobachtete Ausrüstung muss vor einem späteren Versuch die Erholungsschwelle erreichen.

Vor jeder Einzelwirkung werden ursprüngliches Item-Exemplar, Slot, aktuelle Mechanikdefinition, Set-, Welt- und Jobbedingungen sowie der lebende Spieler erneut geprüft. Mehrere gültige ursprüngliche Quellen derselben ID ermöglichen einen einzigen Versuch, solange eine davon noch vorhanden ist. Ein nachträglich ausgerüstetes Ersatzexemplar kann einen alten Treffer nicht übernehmen. Endliche Schilde bleiben an eine ursprüngliche Quelle gebunden.

`EquippedActions` wird auch von Charged Ability verwendet. Effekte laufen über `PotionApplications` mit dem tatsächlichen NMS-Erfolgswert und den vorhandenen Potion-/Resistenzregeln. Schilde laufen über `AbsorptionShieldManager` mit gemessenem Zusatzschutz. Mindestens eine akzeptierte Einzelwirkung genügt für Erfolg; vollständig abgelehnte Aktionen starten keinen Cooldown. Synchron aus eigenen Aktionen ausgelöste Schadensereignisse werden schon bei der Erfassung gegen Rekursion gesperrt. Die Beschränkung auf positive, endliche Aktionen verhindert eigene zeitversetzte Schadensschleifen.

## Lifecycle und Persistenz

| Vorgang | Verhalten |
|---|---|
| Ablegen, Slot-/Exemplar-/Welt-/Set-/Jobwechsel | Kein Reset von Erholung oder Cooldown; ausstehende Aktionen benötigen eine noch gültige ursprüngliche Quelle. |
| Heilung ohne ausgerüstete Quelle | Tatsächliche Erholung wird weiter beobachtet; sie gibt die Fähigkeit frei, vergibt aber keine Aktion und löscht keinen Cooldown. |
| Tod/Logout | Ausstehende Übergänge werden ohne Aktion abgeschlossen und verworfen. Erholung und Cooldown bleiben im Spieler-PDC. |
| Reconnect/Respawn | Keine Rettungsaktion durch den Lifecycle selbst; aktuelle Gesundheit entscheidet über erreichte Erholung. |
| Item-/Plugin-Reload, Disable/Neustart | Ausstehende bestätigte Übergänge bleiben verbraucht. Alte Callbacks sind ungültig; PDC bleibt erhalten. |

Cooldowns verwenden `nexoaddon:low_health_trigger_cooldown/<ID-Hash>` mit absoluter Ablaufzeit; Zeit läuft offline weiter. Erholung verwendet `nexoaddon:low_health_trigger_recovery/<ID-Hash>` und speichert Einheit und Schwelle des verbrauchten Übergangs. Ein Reload mit niedrigerer `recovery` hebt eine bestehende Erholungspflicht nicht auf. Persistenz gilt für regulär gespeicherte lokale Spielerdaten; serverübergreifende Nutzung benötigt deren Übertragung.

## Verifikation und verbleibende Servertests

Verifiziert am 22.11.2026: `mvn -o -B package` erfolgreich mit **618 Tests**, darunter **44 Low-Health-Tests**, ohne Fehler oder übersprungene Tests. Der gezielte Lauf mit `LowHealthTriggerTest,ChargedAbilityTest` besteht alle **76 Tests**. Protokolle: `logs/low-health-build.log` und `logs/low-health-tests.log`. Das erzeugte `target/NexoAddon-1.17.0.jar` enthält Mechanik, gemeinsame Aktionen und Beispiel-YAML. `git diff --check` ist erfolgreich; bestehende Deprecation-/JDK-/Logging-Warnungen bleiben.

Die native Prüfung des finalen Stands auf **Paper 26.1.2-74-e4e17fc** besteht **28 Prüfungen**, einschließlich echter Absorption, Schwellen/Erholung, dynamischer Maximalgesundheit, später Eventänderungen, abgelehnter Effekte, Rekursion, Ausrüstungs-/Reloadverhalten, Vanilla-Totem und tödlichem Schaden. Ergebnis: `C:/temp/nexo-low-health-probe-20261122/server/PASS`; Protokoll: `console-final-verified.log` im selben Verzeichnis. Der isolierte Server wurde regulär heruntergefahren.

Die Unit-Tests in `LowHealthTriggerTest` prüfen inklusive Grenzen, absolute/prozentuale Schwellen, dynamische Maximalgesundheit, Erholung, Absorption, Abbrüche, späte Änderungen, Tod, Totems, Ablehnung/Exceptions, doppelte Ausrüstung/Events, Exemplarbindung, Voraussetzungen, Rekursion, mehrere Treffer, Lifecycle und die Beispiel-YAML. Die Charged-Ability-Tests prüfen zusätzlich die unveränderte gemeinsame Aktionsausführung.

[PaperLowHealthTriggerProbe.java](../../src/integration/java/zone/vao/nexoAddon/items/mechanics/PaperLowHealthTriggerProbe.java) und [Prepare-PaperLowHealthTriggerProbe.ps1](../../scripts/Prepare-PaperLowHealthTriggerProbe.ps1) ermöglichen eine isolierte native Prüfung. Die Probe verwendet echte Paper-Schadens-, Totem-, Effekt- und Schildpfade mit synthetisch verbundenem Spieler, injizierter Uhr und manuell ausgeführten Watchern. Nexo wird dabei nicht gestartet.

Auf Staging bleiben echte Nexo-Items/Clients mit vollständigem Pluginbestand, Set-/Jobwechsel, Custom-Totems, Schutz-/Heilungsplugins, echter Reconnect/Respawn/Serverneustart und Folia zu prüfen. Ereignisse und Gesundheitsmessungen sind keine allgemeine Transaktionshistorie für opake direkte `setHealth`-/NMS-Schreibzugriffe fremder Plugins: vollständig zwischen zwei Messpunkten verborgene Zustandswechsel können konservativ ausfallen und sollten mit den konkreten Fremdplugins getestet werden.
