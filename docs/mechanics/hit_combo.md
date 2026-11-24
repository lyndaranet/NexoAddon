# Hit Combo (`hit_combo`)

Zählt bestätigte Treffer je Spieler, Fähigkeits-ID und Ziel. Der **Jägerbogen** belegt ein Ziel nach drei gültigen Pfeiltreffern mit höchstens vier Sekunden Abstand für drei Sekunden mit Langsamkeit II. Bei erfolgreicher Wirkung folgen zehn Sekunden Cooldown.

```yaml
jaegerbogen:
  itemname: "<green>Jägerbogen"
  material: BOW
  Mechanics:
    hit_combo:
      id: jaegerbogen
      slot: mainhand
      hits: 3
      max_interval: 4s
      reset_on_target_change: true
      melee: false
      projectiles: true
      cooldown: 10s
      targets:
        pvp: false
        exclude_bosses: true
      action:
        type: effects
        target: target
        effects:
          - type: SLOWNESS
            amplifier: 1
            duration: 3
```

Vollständiges Beispiel: [`HIT_COMBO_CONFIG_EXAMPLE.yml`](../../src/main/resources/examples/HIT_COMBO_CONFIG_EXAMPLE.yml).

## Konfiguration

| Feld | Bedeutung |
|---|---|
| `id` | Erforderliche, nicht leere, exakte Fähigkeits-ID. Gemeinsame ID bedeutet gemeinsame Entdopplung und gemeinsamen Spieler-Cooldown. |
| `slot` | Standard `mainhand`; außerdem `offhand`, `any` (beide Hände), `armor_head`, `armor_chest`, `armor_legs`, `armor_feet`. |
| `hits` | Erforderliche positive ganze Trefferanzahl. |
| `max_interval` | Erforderlicher positiver maximaler Abstand zwischen zwei Treffern, Sekunden oder bestehendes Zeitformat wie `4s`; auf ganze Sekunden gerundet, mindestens 1. Genau die konfigurierte Grenze ist noch gültig. |
| `reset_on_target_change` | Standard `true`. Ein bestätigter, durch alle Filter zugelassener Treffer auf ein anderes Ziel verwirft den bisherigen Fortschritt dieser ID. Bei `false` haben Ziele unabhängige Zähler. |
| `melee`, `projectiles` | Jeweils Standard `true`; mindestens eine Quelle muss aktiviert sein. |
| `cooldown` | Nicht negative Sekunden oder vorhandenes Zeitformat; Standard 0. Währenddessen werden keine Treffer gesammelt und keine neuen Projektilbindungen angelegt. |
| `targets` | Bestehende `CombatTargets`: `pvp: false`, `exclude_bosses: true`, optionale Listen `allow` und `deny` lebender Entity-Typen. |
| `action.type` | Aktuell ausschließlich die bestehende Effektaktion `effects`; Standard `effects`. Genau eine Aktionssektion, keine Befehle oder zusätzlichen Schadensaktionen. |
| `action.target` | `self` (Standard): ausschließlich positive Selbst-Buffs; `target`: ausschließlich negative Effekte auf das getroffene Ziel. |
| `action.effects` | Nicht leere Liste bestehender Effektdefinitionen mit `type`, `amplifier` (0–255, Standard 0) und `duration` (positive ganze Sekunden, Standard 1). Amplifier 1 entspricht Stufe II. |
| `worlds.allow`, `worlds.deny`, `requires` | Bestehende Welt-/Job-Voraussetzungen. |
| `conditions.sets` | Bestehende Ausrüstungssetprüfung, siehe [Passive Effect](passive_effect.md). |

Positive Alternative: `action: {type: effects, target: self, effects: [{type: SPEED, amplifier: 0, duration: 3}]}`. Die Aktionsliste wird einmal beim Erreichen der Schwelle ausgeführt; mehrere passende Items führen sie nicht mehrfach aus. Wenn wenigstens ein Effekt tatsächlich angenommen wird, gilt die Aktion als erfolgreich. Die positiven Regeln von `EquippedActions` bleiben unverändert.

Unbekannte Felder, falsche Typen und ungültige Zahlen werden mit Warnung verworfen. Unterschiedliche Definitionen derselben ID deaktivieren diese ID auf allen betroffenen Items. Trefferanzahl, Zeitfenster, Quellen, Zielwechselregel, Aktion, Zielfilter und Cooldown müssen übereinstimmen; Quellslot und Voraussetzungen dürfen variieren. `uses` wird nicht unterstützt.

## Treffer und Quellen

- Nahkampf verwendet ausschließlich `ENTITY_ATTACK` und `ENTITY_SWEEP_ATTACK` mit dem Spieler als direkter Quelle. Umweltschaden, Dornen, Selbsttreffer und nicht auflösbare Schützen zählen nicht.
- Bogen/Armbrust werden über `EntityShootBowEvent` an das tatsächlich verwendete Item und dessen Hand gebunden. Für geworfene Items verwendet Paper `PlayerLaunchProjectileEvent` mit der Identität des tatsächlich benutzten Stacks. Ein allgemeines, von einem Plugin gespawntes Projektil ohne solchen Abschussbeleg erhält keine Combo-Zuordnung. Die aktuelle Waffe beim Einschlag ist kein Herkunftsbeleg. Ein unbeteiligter Bogen in der anderen Hand verleiht fremden Projektilen keine Combo.
- Die ursprüngliche Quelle muss weiterhin mit denselben Voraussetzungen ausgerüstet sein. Waffenwechsel, Handtausch, Itemersatz, Ablegen und Verlust von Welt-/Job-/Setvoraussetzungen beenden die Bindung. Zurückwechseln reaktiviert eine bereits ungültig gewordene Projektilbindung nicht. Verbrauchte geworfene Items können deshalb keine Quelle mehr sein, wenn ihr Originalstack nicht mehr ausgerüstet ist.
- Mehrere passende Items derselben ID zählen je bestätigtem Schadensereignis einmal. Eine beim ersten Treffer bereits gültige alternative Originalquelle kann einen Nahkampf-Combo erhalten; Projektile gehören ausschließlich zu ihrem Abschussitem.
- Gezählt wird nach dem gesamten Schadenspfad: Ereignis endgültig nicht abgebrochen, positiver endlicher Restschaden **und tatsächlicher Gesundheitsverlust**. Vollständiges Blocken/Absorbieren und nur aufgerufene, aber nicht angewendete Ereignisse zählen nicht; Teilabsorption mit Gesundheitsverlust zählt.
- Gesundheitsgrenzen werden vor weiteren Schadens-/Heilereignissen und im Folgetick beobachtet. `TriggerEvents.confirmedHealthLoss` und `DamageGuardListener.beforeReactions` werden weiterverwendet. Mehrere Ziele innerhalb eines Ticks werden in tatsächlicher Ereignisreihenfolge verarbeitet.
- `TriggerEvents.reaction` verhindert, dass synchrone eigene Effektcallbacks neue Combos oder andere Schadensreaktionen einreihen. Periodischer Trankeffektschaden besitzt keine passende Angriffsquelle. Für zeitversetzte, von fremden Plugins neu als normale Angriffe erzeugte Ereignisse braucht es einen eigenen Herkunftsvertrag.

## Wirkung, Schutz und Lebenszyklus

Vor dem Zählen und der Wirkung werden Originalquelle, Voraussetzungen, lebendes Ziel und Schutz erneut geprüft. Die gemeinsam verwendeten `CombatTargets` und `TargetEffectAccess` schließen gezähmte Tiere, Vanilla-Wither/Enderdrache (standardmäßig), tote/entfernte/unverwundbare Ziele und standardmäßig PvP aus. PvP-Opt-in benötigt zusätzlich Welt-PvP und erlaubten Friendly Fire; Creative-/Spectator-Ziele bleiben ausgeschlossen. Auch Selbst-Buffs benötigen einen gültigen, erlaubten Treffer.

PlotSquared-Entitätsrechte, WorldGuard und MysticRifts-Teilnehmer-/Bossregeln entsprechen [Reactive Effect](reactive_effect.md#ziele-schutz-und-integrationsgrenzen). Unbekannte oder fehlerhafte Schutzadapter verweigern die Wirkung. Keine simulierten Nullschadensereignisse. Auf Paper besitzen beide Entitäten denselben Serverthread; auf Folia werden regionsfremde Schützen/Ziele konservativ verworfen.

Die Wirkung verwendet `PotionApplications` mit echten `EntityPotionEffectEvent`s und bestehender Effektresistenz. Native Immunität, abgesagte Anwendungen oder wirkungslose Vanilla-Zusammenführungen starten keinen Cooldown; tatsächlich angenommene Verkürzungen gelten als Erfolg.

Nach jedem Auslöseversuch ist die Combo des Ziels zurückgesetzt, auch bei abgelehnter Wirkung oder Ausnahme. Ausschließlich Erfolg startet den Cooldown; bei unabhängigen Zielzählern löscht Erfolg alle Zähler derselben ID. Erfolgreiche Effekte starten die Frist auch dann, wenn ein synchroner Callback das Quellitem ablegt.

Timeout, Ziel-Tod/-Entfernung und Ausrüstungsverlust löschen Fortschritt. Tödliche Treffer lösen keine Aktion mehr auf das tote Ziel aus. Zielzustände werden ereignisgesteuert und im Tick bereinigt. Projektilbindungen verschwinden bei Entfernung, ungültiger Quelle, abgesagtem Abschuss oder spätestens nach 60 Sekunden. Nach dem Einschlag bereits erfasste Schadensbelege dürfen noch bestätigt werden, wenn das Projektil entfernt wurde. Inaktive Spielerbeobachter werden beendet.

Logout, Reload und Disable verwerfen Combos, ausstehende Treffer und Projektile. Cooldowns bleiben als absolute Frist unter `nexoaddon:hit_combo_cooldown/<ID-Hash>` im Spieler-PDC erhalten, auch über Listenerersatz/Reconnect. Gespeichert werden sie regulär mit den Spielerdaten.

Direkte `setHealth`-Änderungen fremder Plugins ohne Ereignis können zwischen Beobachtungen keiner Schadensquelle sicher zugeordnet werden. Voraussetzungsausfälle ohne eigenes Änderungsereignis werden im nächsten Tick erkannt.

## Prüfung

`HitComboTest` prüft Zeit-/Zielwechselregeln, gleichzeitige Ziele, Entdopplung, Abschusszuordnung, Waffenwechsel, Schadensbestätigung, Voraussetzungen, Ablehnung, Rekursion, Lebenszyklus und Konfiguration. Die isolierte [`Prepare-PaperHitComboProbe.ps1`](../../scripts/Prepare-PaperHitComboProbe.ps1) verwendet ein explizites Paper-JAR und eine vorhandene akzeptierte EULA. Sie startet ausschließlich den Prüfplugin, bindet `127.0.0.1:29192` und beendet den Server nach `PASS`/`FAILED`.

Native Proben verwenden echte Schadens-/Trank-/Resistenz-/PDC-Pfade, synthetische Spieler und explizit ausgelöste Abschussereignisse mit echten Items; Beobachterticks und Uhr sind deterministisch gesteuert. Nexo und Schutzplugins werden dort nicht gestartet. Echte Client-Schüsse einschließlich Armbrust-Multishot/Piercing, Schildausrichtung, Nexo-Itemreload, Jobs/Sets, Regions-/Plotgrenzen, MysticRifts und tatsächliche Reconnects/Neustarts bleiben Zielserver-Integrationstests.

Ergebnisse: [Prüfbericht vom 22.11.2026](../verification/hit_combo-2026-11-22.md).

## Nächster-Treffer-Bonus (`action.next_hit`)

Neben oder statt Trankeffekten kann die Aktion den **nächsten bestätigten Treffer** des Spielers verstärken (Beispiel Polarjäger: „Nächster Treffer +20 % Schaden“).

| Key | Standard | Bedeutung |
|---|---|---|
| `action.next_hit.factor` | Pflicht | 0,1–5; multipliziert den Basisschaden (`event.getDamage()`) des nächsten Treffers. Rüstung, Resistenz und Verzauberungen wirken danach wie gewohnt. |
| `action.next_hit.window` | `5` | 1–60 ganze Sekunden (`6s`); danach verfällt der Bonus ungenutzt. |
| `action.next_hit.melee`, `action.next_hit.projectiles` | beide `true` | Welche Treffer den Bonus verbrauchen; mindestens eine Art muss aktiv sein. |

- `action.effects` ist optional, sobald `next_hit` gesetzt ist; beides lässt sich kombinieren (z. B. Tempo plus Bonus). Ohne `next_hit` bleibt `effects` Pflicht.
- Der Bonus wird beim Erreichen der Schwelle vorgemerkt (derselbe Zeitpunkt wie die Effektaktion) und startet bei Erfolg den normalen Cooldown. Der auslösende Treffer selbst bekommt ihn nie.
- Er ist **pro Spieler genau einer**: ein stärkerer Faktor ersetzt einen schwächeren, bei gleichem Faktor wird das Zeitfenster erneuert. Faktoren verschiedener IDs addieren oder multiplizieren sich nicht.
- Verbraucht wird er vom ersten Treffer des Spielers, der Quellart (Nahkampf/Projektil), den `targets`-Filtern und dem Selbsttreffer-Ausschluss genügt. Er läuft nach Schutzplugins (Priorität HIGH, abgebrochene Ereignisse zählen nicht). Wird der Treffer danach noch von einem anderen Plugin abgebrochen, ist der Bonus trotzdem verbraucht.
- Sekundärschaden (Blutungstakte, Double Strike, reflektierter Schaden, Reaktionen) verbraucht und erhält den Bonus nie.
- Der Bonus hängt nicht an der Waffe: ein Waffenwechsel nach Erreichen der Schwelle ändert nichts. Tod, Logout, Reload und Disable verwerfen ihn; der Cooldown bleibt persistent.
- Zusammen mit `event_trigger.damage_modifier` multiplizieren sich beide Faktoren auf den Basisschaden.

```yaml
polarjaeger:
  itemname: "<aqua>Polarjäger"
  material: BOW
  Mechanics:
    hit_combo:
      id: polarjaeger
      hits: 3
      max_interval: 4s
      melee: false
      projectiles: true
      cooldown: 12s
      action:
        type: effects
        target: self
        next_hit:
          factor: 1.2
          window: 6s
```

Vollständiges Beispiel: [HIT_COMBO_CONFIG_EXAMPLE.yml](../../src/main/resources/examples/HIT_COMBO_CONFIG_EXAMPLE.yml) (`polarjaeger`).
