# Charged Ability

`Mechanics.charged_ability` sammelt Ladungen aus gültigen Spielereignissen. Beim Schwellenwert erhält der Spieler Buffs oder einen endlichen [Absorption Shield](absorption_shield.md). Beispiele: **30 Erzabbauten → 5 Sekunden Eile I** oder **30 Steinabbauten → 4 Schutzherzen für maximal 10 Sekunden**. Die Fähigkeit verändert weder Werkzeug noch Nutzungszähler.

## Schema

| Key | Default | Bedeutung |
|---|---|---|
| `id` | Pflicht | Stabile, exakte Fähigkeits-ID, unabhängig von der Nexo-ID oder dem Item-Exemplar. Ladungen und Cooldown gelten pro Spieler und Fähigkeits-ID. |
| `slot` | `mainhand` | Vorhandene Slotregeln: `mainhand`, `offhand`, `armor_head`, `armor_chest`, `armor_legs`, `armor_feet`, `any`. `any` bedeutet Haupt- oder Nebenhand. |
| `threshold` | Pflicht | Positive ganze Anzahl gültiger Ereignisse pro Auslösung. Jedes passende Ereignis liefert **eine** Ladung, unabhängig von Schadenshöhe/Stackmenge. |
| `cooldown` | `0` | Bestehender strenger Zeitparser: Sekunden als Zahl oder z. B. `20s`, `5min`; Rundung auf ganze Sekunden. Startet erst nach erfolgreicher Aktion. |
| `charge_during_cooldown` | `false` | Standardmäßig werden während des Cooldowns beobachtete Ereignisse verworfen. Bei `true` bis zum Schwellenwert weitersammeln, jedoch während des Cooldowns nicht auslösen. |
| `triggers` | Pflicht | Nicht leere Liste mit `event: block_break`, `event: hit` oder `event: damage`. Mehrere passende Einträge zählen dasselbe Ereignis nur einmal. |
| `action.type` | `effects` | `effects` oder `absorption_shield`, jeweils auf den auslösenden Spieler. |
| `action.effects` | Pflicht bei `effects` | Bestehendes Effektschema: Liste mit `type`, `amplifier` (Standard 0 = Stufe I) und `duration` (Standard 1, ganze Sekunden). Mindestens ein gültiger Buff. |
| `action.points`, `action.duration` | Pflicht bei `absorption_shield` | Positive Absorptionspunkte (2 = 1 Herz) und Dauer wie `10s`. Siehe [Schildregeln](absorption_shield.md). Erfolg ausschließlich nach tatsächlichem Zusatzschutz; laufende Quellen werden nicht aufgefüllt. |
| `worlds`, `requires` | keine | Gemeinsame [MechanicLimits](../_limits.md), einschließlich Welt-/Job-/Level-/Prestigeprüfungen. |
| `conditions.sets` | keine | Gemeinsame [Setbedingungen](passive_effect.md) mit `set`, `min_parts`, `slots` und `required_parts`. |

Die Aktion `effects` akzeptiert ausschließlich vom Server als **BENEFICIAL** klassifizierte Effekte. Schädliche und neutrale Effekte, Befehle, Schaden und geplante Folgeaktionen sind als Aktion nicht zulässig. Damit können etwa Gift, Wither oder Todesexplosionen keine zeitversetzte Ladeschleife erzeugen. Die Anwendungsfunktion bleibt dieselbe wie bei bestehenden Effektauslösern und respektiert Effektresistenz und Bukkit-Potion-Events. Ein bereits stärkerer/längerer Effekt kann eine neue Anwendung ablehnen. `absorption_shield` ist eine separate endliche Aktion mit eigenen Restmengen und Quellenregeln; sie verwendet keinen Absorptions-Potion.

Unbekannte Felder, falsche Datentypen, unbekannte Filterwerte und ungültige Schwellenwerte/Effekte laden die gesamte Mechanic nicht und erzeugen eine Warnung. `uses` ist hier nicht vorgesehen: Ladungen sind Spielerdaten und keine Item-Nutzungen.

### Ladeereignisse und Filter

| Triggerfeld | Bedeutung |
|---|---|
| `event: block_break` | Erfolgreicher Bukkit- oder nativer Nexo-Custom-Blockabbau. |
| `blocks` | Nur für `block_break`: nicht leere Liste von Vanilla-Blöcken (`DIAMOND_ORE`, `minecraft:diamond_ore`) oder exakten `nexo:<block-id>`-Referenzen. Ohne Feld alle Blöcke. Vanilla-Filter schließen Nexo-Trägerblöcke aus; Nexo-IDs müssen bekannte Custom-Blöcke sein. |
| `event: hit` | Ausgeteilter Schaden an einem Lebewesen. Direkte Spielerangriffe und Projektile mit Spieler als Schütze. Kein selbst zugefügter Treffer. |
| `event: damage` | Vom Spieler erlittener Schaden, einschließlich Umweltschaden. |
| `targets` | Nur für `hit`/`damage`: nicht leere Liste lebender Bukkit-EntityTypes. Bei `hit` ist es das Opfer; bei `damage` der Angreifer bzw. Projektilschütze. Umweltschaden hat keinen Angreifer und passt nicht auf einen expliziten Zielfilter. Ohne Feld alle Ziele/Ursachen. |
| `causes` | Nur für Schadensereignisse: nicht leere Liste Bukkit-`DamageCause`-Werte, z. B. `ENTITY_ATTACK`, `PROJECTILE`, `FIRE`. Ohne Feld alle Ursachen. |
| `min_damage` | Nur für Schadensereignisse: endlicher, nicht negativer Mindest-Endschaden; Standard 0. Endschaden muss unabhängig davon immer **größer als 0** sein. |

Ein einziger gültiger Trigger reicht; die Filter innerhalb eines Triggers gelten gemeinsam. Eine ausdrücklich leere Filterliste ist ungültig und wird nicht zu einem ungefilterten Trigger.

```yaml
# Alternative Triggerliste für eine Kampffähigkeit:
triggers:
  - event: hit
    targets: [ZOMBIE, SKELETON]
    causes: [ENTITY_ATTACK, PROJECTILE]
    min_damage: 2
  - event: damage
    causes: [FIRE, FIRE_TICK]
    min_damage: 1
```

## Beispiel: Erzrausch

Die vollständige [CHARGED_ABILITY_CONFIG_EXAMPLE.yml](../../src/main/resources/examples/CHARGED_ABILITY_CONFIG_EXAMPLE.yml) enthält alle Vanilla-Erze einschließlich Tiefenschiefer-/Nether-Varianten und Ancient Debris. Eine kurze Variante:

```yaml
erzrausch_spitzhacke:
  material: DIAMOND_PICKAXE
  itemname: "<gold>Erzrausch"
  Mechanics:
    charged_ability:
      id: miner_ore_haste
      slot: mainhand
      threshold: 30
      cooldown: 20s
      charge_during_cooldown: false
      triggers:
        - event: block_break
          blocks: [DIAMOND_ORE, DEEPSLATE_DIAMOND_ORE, IRON_ORE, DEEPSLATE_IRON_ORE]
      action:
        type: effects
        effects:
          - type: HASTE
            amplifier: 0
            duration: 5
```

Für ein Custom-Erz `nexo:meine_erz_id` zu `blocks` hinzufügen. Die ID muss als Nexo-Custom-Block registriert sein.

## Auswertung, Erfolg und Rekursionsschutz

Vor der Implementierung geprüft: `EventTriggerMechanic`, `IncomingDamageListener`/`IncomingDamageConfig`, `OnHitMechanic`, `PotionApplications`, `DamageGuardListener`, `BlockLocatorMechanic`, `JobBoostMechanic.BlockFilter`, `MechanicLimits`, `EquipmentConditions`, `EquipmentSetEvaluator`, `EquipmentSetConfig` und die Registrierungs-/Reloadwege.

Wiederverwendet werden das bestehende Effektschema und dessen strenger Parser, der tatsächliche Anwendungs-Erfolgswert von `PotionApplications`, die Zeit-/Limitparser, die Vanilla-/Nexo-Blockfilter sowie sämtliche gemeinsamen Slot-/Set-/Welt-/Jobprüfungen. Die bisherige persistente Cooldownlogik von `damage_guard` wurde ohne Änderung ihrer Schlüssel in `PersistentCooldowns` ausgelagert. Beide Mechaniken verwenden sie nun gemeinsam. Die Prüfung wirksamen Endschadens ist mit `event_trigger.on_damage` geteilt.

Die Ausrüstung muss sowohl bei Beobachtung als auch bei Abschluss des Ereignisses berechtigt sein. Ein Ladungsereignis wird zunächst vorgemerkt; **eine gemeinsame Aufgabe je Spieler im Folgetick** wertet die endgültigen Ereignisdaten aus. Es gibt weder einen Task pro Ausrüstungsteil noch einen wiederholenden Lade-/Retry-Task.

- **Blockabbau:** Am Ereignisbeginn werden Material und Nexo-ID erfasst. Erst wenn das Ereignis abschließend nicht abgebrochen ist und der physische Block seinen ursprünglichen Materialtyp verlassen hat, wird gezählt. Ein bloß gesendetes `BlockBreakEvent` ohne Entfernung liefert nichts. Bukkit- und Nexo-Meldungen derselben Blockposition werden innerhalb des Batches zusammengeführt. Furniture-Abbau ist kein Custom-Blockabbau und wird nicht gezählt. Echte zusätzliche Abbauten anderer Mining-Mechaniken können zählen, sofern deren Events gültig sind und die Blöcke entfernt werden.
- **Schaden:** Nach der vollständigen Handlerliste zählen nur nicht abgebrochene Ereignisse mit endlichem, positivem Endschaden. Vollständig blockierte/absorbierte Treffer und Nullschaden zählen nicht. Änderungen durch `damage_guard` werden vor der Auswertung abgeschlossen. Der lokal eingebundene Paper-Servercode (`26.1.2` Build 59, `LivingEntity.hurtServer`/`actuallyHurt`, mit `javap` geprüft) wendet den Event-Endschaden erst nach der Handlerliste und der abschließenden Abbruchprüfung auf die Gesundheit an. Wie beim vorhandenen `event_trigger.on_damage` werden deshalb keine zwischen mehreren Treffern/Heilungen vertauschbaren Gesundheitsdifferenzen oder `lastDamageCause` als Trefferzähler verwendet.
- **Schwellenwert:** Die Menge wird am Schwellenwert gedeckelt. `effects` ist erfolgreich, sobald mindestens ein Effekt akzeptiert wurde. `absorption_shield` ist ausschließlich bei gemessenem zusätzlichem Schutz erfolgreich. Erst dann werden Ladungen verbraucht und der Cooldown gestartet. Bei mehreren Effekten ist ein Teilerfolg ein Erfolg; eine atomare Rücknahme akzeptierter Effekte gibt es nicht.
- **Fehlschlag:** Wenn alle Effekte abgelehnt werden oder ein Schild keinen Zusatzschutz gewährt, bleiben Ladungen erhalten. Im selben Batch gibt es höchstens einen fehlgeschlagenen Versuch je Fähigkeits-ID. Der nächste Versuch erfolgt erst bei einem neuen gültigen Ereignis. Exceptions werden abgefangen und je ID bis zum Reload einmal protokolliert; es entstehen keine automatischen Retry-Schleifen.
- **Eigene Folgeereignisse:** Während der synchronen Aktion blockiert eine gemeinsame Herkunftssperre alle neuen `charged_ability`-Ereignisse, auch für andere Fähigkeiten/Spieler. Die Sperre wird bereits bei der Ereignisbeobachtung geprüft, damit verzögerte Auswertung keine Rekursion ermöglicht. `finally` räumt sie auch bei Fehlern auf. Der auf positive Buffs begrenzte Aktionsumfang verhindert eigene zeitversetzte Schadensaktionen. Fremde Plugins, die außerhalb dieses Aufrufpfads später unabhängige Aktionen planen, haben keine durch Bukkit bereitgestellte Herkunftskennung.

Mehrere passende Ausrüstungsteile mit gleicher Fähigkeits-ID liefern pro Ereignis nur **eine** Ladung. Die Definition aus ID, Triggern, Schwellenwert, Cooldown, Sammelregel und Effekten muss bei allen Quellen gleich sein. Slot und Voraussetzungen dürfen abweichen. Widersprüche deaktivieren **alle** Quellen dieser ID beim Laden mit Warnung; es gewinnt nicht zufällig das zuletzt geladene Item. Als Quelle gilt die erste aktuell berechtigte Quelle in der bestehenden Reihenfolge Haupt-/Nebenhand/Kopf/Brust/Beine/Füße.

Bei vielen echten Ereignissen in einem Batch sind mehrere erfolgreiche Auslösungen möglich, wenn der Cooldown 0 ist. Bei aktivem Cooldown werden weitere Ereignisse standardmäßig verworfen. `charge_during_cooldown: true` sammelt höchstens bis zum Schwellenwert; nach Ablauf braucht es ein **neues gültiges Ereignis**, es gibt keine zeitgesteuerte automatische Auslösung.

## Lifecycle und Cooldown

| Vorgang | Ladungen / vorgemerkte Ereignisse | Cooldown |
|---|---|---|
| Letzte berechtigte Quelle abgelegt, Slotwechsel oder Bedingung verloren | Ladungen pausieren und bleiben erhalten. Ohne berechtigte Quelle beobachtete oder abgeschlossene Ereignisse zählen nicht. Erneutes Ausrüsten setzt denselben Stand fort. | Bleibt erhalten. |
| Andere Quelle derselben ID ausrüsten | Derselbe Spielerstand; kein zweiter Zähler. | Derselbe Cooldown. |
| Tod | Ladungen und ausstehender Batch gelöscht. Lethaler erlittener Schaden führt nach dem Tod zu keiner neuen Ladung. | Bleibt erhalten. |
| Logout | Ladungen gelöscht; Batch abgebrochen und gegen veraltete Ausführung abgesichert. | Bleibt erhalten, Zeit läuft offline weiter. |
| NexoAddon-/Item-Reload | Alle Ladungen gelöscht, Batches abgebrochen, alte Definitionen werden nicht ausgeführt. Bereits gewährte Buffs laufen normal aus. | Bleibt erhalten. |
| Disable/Listenerersetzung/regulärer Serverneustart | Kein Ladungsstand übernommen. | Absolute Ablaufzeit bleibt im Spieler-PDC gespeichert. |

Cooldown-Schlüssel: `nexoaddon:charged_ability_cooldown/<Hash der exakten Fähigkeits-ID>`. Das ist Spielerdaten-Persistenz; weder andere Nexo-Items derselben Fähigkeit noch Reconnect, Tod oder Reload umgehen den Cooldown. Ein Umbenennen der Fähigkeits-ID erzeugt absichtlich eine neue, unabhängige Fähigkeit. Die Persistenz ist lokal; serverübergreifender Betrieb benötigt übertragene Spielerdaten. Expirierte Einträge werden bei der nächsten Prüfung entfernt.

## Tests und verbleibende Servertests

Verifiziert am 22.11.2026 mit dem lokalen IntelliJ-Maven: gezielter Lauf `mvn -o -Dtest=ChargedAbilityTest,IncomingDamageConfigTest,IncomingDamageListenerTest,DamageGuardListenerTest,DamageGuardWindowTest,BlockLocatorMechanicTest test` erfolgreich; vollständiger Build nach der Schildanbindung mit `mvn -o package`: **574 Tests bestanden**, darunter **32 Charged-Ability-Tests**, keine Fehler oder übersprungenen Tests. Protokolle: `logs/charged-ability-tests.log` und `logs/absorption-shield-build.log`. Das erzeugte `target/NexoAddon-1.17.0.jar` enthält Mechaniken und Beispiel-YAMLs. Bestehende Deprecation-/JDK-/Logging-Warnungen bleiben; `git diff --check` meldet keine Whitespacefehler. Die native Schildprobe ist in [absorption_shield.md](absorption_shield.md) dokumentiert.

Die serverlosen Tests in `ChargedAbilityTest` decken Schwellenwert 1/30 und mehrere Auslösungen, Block-/Nexo-/Entity-/Ursachenfilter, Projektile, Null-/ungültigen Schaden, späte Abbrüche, tatsächliche Blockentfernung, doppelte Bukkit-/Nexo-Meldungen, mehrere Ausrüstungsteile/Spieler/Fähigkeits-IDs, Set-/Welt-/Voraussetzungsprüfungen, fehlgeschlagene und teilweise erfolgreiche Aktionen, Exceptions, Rekursion, Cooldown-Sammelregeln, Lifecycle, stale Callbacks und die ausgelieferte Beispiel-YAML ab. Die Tests von `event_trigger.on_damage`, `damage_guard` und `block_locator` prüfen zusätzlich die ausgelagerten gemeinsamen Helfer.

Auf Staging verbleiben:

1. Erzrausch mit echten Vanilla- und Nexo-Erzen testen: genau der 30. gültige Abbau gewährt Eile I für 5 Sekunden. Nexo-ID, Trägermaterial, abgebrochener und erfolgloser Abbau sowie native Nexo-/Bukkit-Doppelmeldungen prüfen. Schutzplugins und zusätzliche Mining-Abbauten einbeziehen.
2. Treffer direkt und per Projektil; PvP-/Regionsschutz, Schild, Rüstung, volle Absorption, `damage_guard`, Unverwundbarkeit, Nullschaden und späte Eventänderungen prüfen. Keine Ladung bei tatsächlich verhindertem Schaden.
3. Effektresistenz, bereits stärkere/längere Eile und durch Fremdplugins abgebrochene Potion-Events testen. Vollständige Ablehnung muss den Ladungsstand bewahren; es darf ohne neues Ereignis keinen erneuten Versuch geben.
4. Mehrere Quellen derselben ID, Set-/Job-/Weltwechsel, Werkzeugbruch, Ablegen, Tod, Reconnect, Nexo-Item-Reload und Serverneustart während des Cooldowns prüfen. Keine doppelte Ladung und kein Cooldown-Reset.
5. Synchron durch Potion-Listener ausgelöste Folgeereignisse und Aktionen fremder Plugins prüfen. Vollständig innerhalb eines Ticks entfernter und am selben Ort identisch neu gesetzter Block kann im Folgetick nicht als Entfernung bestätigt werden und wird konservativ nicht gezählt. Reale Plugin-/Folia-Eventreihenfolgen benötigen einen Servertest; die Tests starten keinen Minecraft-Server.
