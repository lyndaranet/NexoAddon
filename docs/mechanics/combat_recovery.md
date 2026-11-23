# Combat Recovery (`combat_recovery`)

Startet nach bestätigtem ausgeteiltem oder erlittenem Schaden eine begrenzte Erholungsphase. Nach einer kampffreien Wartezeit wird schrittweise geheilt. **Zwei Lebenspunkte entsprechen einem Herz.** Fehlende Gesundheit allein startet keine Erholung.

```yaml
feldsanitaeter:
  itemname: "<green>Feldsanitäter"
  material: IRON_CHESTPLATE
  Mechanics:
    combat_recovery:
      id: feldsanitaeter
      slot: armor_chest
      wait: 8s
      amount: 1
      interval: 2s
      budget: 6
      max_duration: 30s
```

Das Beispiel heilt nach acht kampffreien Sekunden erstmals einen Lebenspunkt und danach alle zwei Sekunden einen weiteren, insgesamt höchstens sechs Lebenspunkte (drei Herzen). Das Budget zählt ausschließlich die eigene tatsächlich gewährte Heilung. Vollständige Datei: [`COMBAT_RECOVERY_CONFIG_EXAMPLE.yml`](../../src/main/resources/examples/COMBAT_RECOVERY_CONFIG_EXAMPLE.yml).

## Konfiguration

| Feld | Standard | Bedeutung |
|---|---|---|
| `id` | erforderlich | Nicht leere exakte Fähigkeits-ID. Gleiche ID teilt eine Phase und ein Budget je Spieler. |
| `slot` | `armor_chest` | `mainhand`, `offhand`, `any`, `armor_head`, `armor_chest`, `armor_legs`, `armor_feet`. Wie bei den anderen Ausrüstungsmechaniken bedeutet `any` beide Hände. |
| `wait` | `8s` | Kampffreie Wartezeit; nicht negativ. |
| `amount` | `1` | Positive endliche Lebenspunkte je Intervall; Dezimalwerte erlaubt. |
| `interval` | `2s` | Abstand zwischen Heilungsversuchen, mindestens eine Sekunde. |
| `budget` | `6` | Positive endliche Lebenspunkte insgesamt je Phase; Dezimalwerte erlaubt. |
| `max_duration` | `30s` | Maximale Laufzeit ab Ablauf der Wartezeit; mindestens eine Sekunde. |
| `worlds.allow`, `worlds.deny`, `requires` | optional | Gemeinsame Welt-/Job-Voraussetzungen. |
| `conditions.sets` | optional | Gemeinsame [Ausrüstungssetbedingungen](passive_effect.md). |

Zeitwerte verwenden den bestehenden Parser: numerische Sekunden oder z. B. `8s`, `2min`. Sie werden wie die bestehenden Mechanic-Zeitwerte auf ganze Sekunden gerundet. Unbekannte Felder, ungültige Werte und widersprüchliche Definitionen derselben ID werden mit Warnung verworfen. Für gleiche IDs müssen Wartezeit, Heilmenge, Intervall, Budget und Laufzeit übereinstimmen; Slot und Voraussetzungen dürfen zwischen Items abweichen. `uses` ist nicht unterstützt. Verschiedene Fähigkeits-IDs sind unabhängige Erholungen.

## Schadensbestätigung und Kampfunterbrechung

Die Mechanic verwendet `TriggerEvents.confirmedHealthLoss` und `DamageGuardListener.beforeReactions`: Erst nach dem vollständigen Schadensereignis muss ein tatsächlicher Gesundheitsverlust beobachtet sein. Abgebrochene Treffer, endgültiger Nullschaden, vollständiges Blocken/Absorbieren und Ereignisse ohne tatsächliche Anwendung zählen nicht. Teilabsorption mit Gesundheitsverlust zählt.

Ausgeteilter Schaden zählt nur an lebenden Entitäten und wird dem verantwortlichen Spieler zugeordnet: direkter lebender Verursacher oder lebender Projektilschütze. Auch zugeordneter Magieschaden kann zählen. Das Projektil darf nach dem Treffer verschwinden. Fehlende oder Block-Schützen bekommen keine ausgeteilte Schadensgutschrift. Ein tödlicher Treffer kann dem überlebenden Angreifer noch zugerechnet werden.

Jeder bestätigte Treffer setzt den Kampfzeitpunkt zurück und ersetzt die bisherige Phase durch eine neue Wartephase mit eigenem Gesamtbudget. Das gilt für weiteren Kampf und für **jeden tatsächlich erlittenen Umweltschaden**, etwa Fall-, Feuer- oder Giftschaden. Selbstschaden zählt als erlittener Schaden, ohne doppelte ausgeteilte Gutschrift. Abgebrochener oder wirkungsloser weiterer Schaden setzt die Wartezeit nicht zurück. Noch unbestätigte Treffer pausieren eigene Heilung bis zur Entscheidung, damit kein Treffer mit einem gleichzeitigen Heilungsschritt konkurriert.

Gesundheitsgrenzen werden vor weiterem Schaden, vor Heilungsereignissen und beim Folgetick erfasst. Direkte fremde `setHealth`-Manipulationen ohne Ereignis zwischen diesen Beobachtungen sowie ungewöhnlich ineinander verschachtelte native Schadenspfade sind ohne einen zusätzlichen Herkunftsvertrag nicht lückenlos einzelnen Quellen zuzuordnen.

## Heilung und Budget

Jeder Versuch erzeugt genau ein reguläres `EntityRegainHealthEvent` mit Grund `CUSTOM`. Listener können es abbrechen oder seine Menge ändern. Nach allen Listenern werden Ausrüstung, Voraussetzungen, Sitzung, neuer Schaden, verbleibendes Budget und die **aktuelle** Maximalgesundheit erneut berücksichtigt.

- Abbruch, Nullbetrag, negative oder nicht endliche Eventmenge gewähren keine eigene Heilung und verbrauchen kein Budget. Ein neuer Versuch folgt frühestens nach dem nächsten Intervall, innerhalb derselben Laufzeit.
- Erhöhte Eventmengen sind zulässig, bleiben aber durch Restbudget und aktuelle fehlende Gesundheit begrenzt. Kleinere Mengen verbrauchen nur ihren tatsächlichen Zuwachs.
- Fremde direkte oder verschachtelte Heilung innerhalb eines Listeners wird nicht dem eigenen Budget zugerechnet. Die eigene Gesundheitsdifferenz wird erst nach den Listenern gemessen.
- Paper speichert Gesundheit als Float. Die Zielgesundheit wird nach unten auf einen darstellbaren Wert begrenzt, damit Rundung ein kleines Restbudget nicht überschreitet. Winzige nicht darstellbare Reste können bis zum Laufzeitende ungenutzt bleiben.
- Neuer Schaden während eines Heilungslisteners verhindert den eigenen Commit und startet nach Bestätigung eine neue Wartezeit. Verlust der Ausrüstung/Voraussetzungen oder Logout während des Listeners verhindert ebenfalls die Anwendung.

Die Phase endet bei voller Gesundheit, ausgeschöpftem Budget oder **Erreichen** der Laufzeitgrenze. Das gilt auch bei voller Gesundheit während der Wartezeit. Eine spätere Erhöhung der Maximalgesundheit oder anderweitig fehlende Gesundheit startet sie nicht erneut. Nach Lag wird maximal ein Schritt pro Intervall gewährt; es gibt keine nachgeholten Heilungsserien. Zeiten verwenden dieselbe reale Millisekunden-Uhr wie vorhandene Fristen.

## Ausrüstung und Lebenszyklus

`EquipmentConditions`, `EquipmentSetEvaluator` und `EquipmentBinding` werden gemeinsam mit den vorhandenen Mechanics genutzt. Jede Phase bleibt an ihre ursprünglichen gültigen Quellitems gebunden. Mehrere Teile derselben ID erhöhen weder Heilmenge noch Budget. Fällt eine Quelle weg, kann eine andere bereits zur Phase gehörende Originalquelle derselben ID fortsetzen. Nachträgliche Ersatzitems übernehmen keine Phase.

Ablegen der letzten gültigen Quelle, verlorene Welt-/Job-/Setbedingungen, Tod, Quit, Reload und Disable beenden die Phase. Bereits vorgemerkte Schadensmeldungen werden sitzungsgebunden verworfen und dürfen nicht in eine neue Sitzung gelangen. Anlegen, Respawn, Reconnect, Reload und Listenerersatz registrieren nur die Beobachtung; sie stellen weder alte Phasen wieder her noch vergeben neues Budget. Erst ein neuer bestätigter Treffer mit gültiger Ausrüstung kann wieder eine Phase beginnen. Es gibt keine Offline-Heilung oder nachträgliche Offline-Gutschrift. Die Zustandsverwaltung braucht deshalb keine persistierte aktive Phase.

Auf Folia wird Gesundheit am Opfer bestätigt; Heilung, Phasen und aktuelle Ausrüstungsprüfungen laufen auf dem Thread des jeweiligen Spielers. Für regionsfremde Projektilschützen wird ausschließlich der zuletzt auf ihrem eigenen Thread veröffentlichte unveränderliche Ausrüstungsstand verwendet und später erneut gegen die Originalitems geprüft. Die Mechanic liest deren Inventar nicht vom Opferthread aus. Unaufgelöste ausgeteilte Treffer blockieren eigene Heilung bis zur Bestätigung. Entitätsentfernung und Tod räumen ausstehende Beobachtungen auf.

## Prüfung

Automatisierte Tests: `CombatRecoveryTest`, einschließlich Kampf-/Umweltunterbrechungen, Projektilen, ungültigen Schützen, veröffentlichten regionsfremden Bindungen, Heilungsänderungen, Budget-/Laufzeit-/Maximalgesundheitsgrenzen, Duplikaten und Lifecycle.

Die [`Prepare-PaperCombatRecoveryProbe.ps1`](../../scripts/Prepare-PaperCombatRecoveryProbe.ps1) baut eine isolierte native Probe mit explizitem Paper-JAR und vorhandener akzeptierter EULA. Sie nutzt echte native Schadens-/Projektil-/Absorptionspfade und echte Heilungsereignisse, einen synthetischen Spieler und deterministische manuelle Beobachterticks; Nexo wird nicht gestartet. Details und verbleibende Zielservertests: [Prüfbericht](../verification/combat_recovery-2026-11-22.md).
