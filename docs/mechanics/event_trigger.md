# Event Trigger

> Reagiert auf Kills, eingehenden Spielerschaden und skaliert ausgehenden Schaden unter Bedingungen.

| | |
|---|---|
| **Config-Key** | `Mechanics.event_trigger` |
| **Gilt für** | `on_kill`/`damage_modifier`: Haupthand; `on_damage`: konfigurierter Ausrüstungsslot |
| **Listener-Klasse** | `EventTriggerMechanic.EventTriggerMechanicListener`, `IncomingDamageListener` |
| **Toggle/Sneak-Verhalten** | Kein Toggle – wirkt automatisch im jeweiligen Slot |

`on_kill`, `damage_modifier` und `on_damage` sind unabhängig voneinander und einzeln oder zusammen nutzbar. Die Mechanic ergänzt `on_hit` (Effekte auf das angegriffene Ziel) und `passive_effect` (wiederkehrende Ausrüstungseffekte).

## Was macht sie?

**`on_kill`:** Tötet der Spieler mit dem Item in der Haupthand ein Wesen aus dem `mob_filter` (leer = alle), erhält *er* die konfigurierten Effekte (jeder mit eigener `chance`) und optional werden Konsolenbefehle ausgeführt. Spieler als Opfer sind standardmäßig ausgenommen (`include_players: false`). Ein optionaler Cooldown gilt pro Spieler und Item; während er läuft, passiert beim Kill nichts.

**`damage_modifier`:** Trifft der Spieler mit dem Item ein Wesen und ist die Bedingung erfüllt, wird der Basisschaden des Treffers mit `factor` multipliziert (`2.0` = doppelter Schaden). Die Rüstungs-/Resistenz-Reduktion von Vanilla wird danach aus dem neuen Basiswert berechnet; andere Schadensquellen werden nicht einzeln verändert. `world_time` wird wie bei `passive_effect` ausgewertet: `day` ist Weltzeit unter 12000 Ticks, `night` ist alles ab 12000. Bei `biomes` zählt das Biom des Spielers.

**`on_damage`:** Erleidet der Spieler erlaubten Schaden, erhält er die konfigurierten Trankeffekte. `min_damage` bezieht sich auf `EntityDamageEvent.getFinalDamage()` nach allen Reduktionen, einschließlich Absorption (1 Schadenspunkt = ein halbes Herz). Abgebrochene Vorgänge und Endschaden ≤ 0 lösen niemals aus. Eine Chance wird einmal für die gesamte Reaktion gewürfelt. Nur wenn mindestens ein Effekt von Paper angenommen wird, wird die Reaktion abgerechnet; vollständig abgelehnte/abgebrochene Potion-Effekte kosten nichts.

Befehle oder Effekte aus `on_kill` können selbst Schaden oder Kills auslösen. Dagegen sperrt die Mechanic den Spieler (Muster von `area_ability`) bis die Befehle im nächsten Tick gelaufen sind: In dieser Zeit greifen weder `damage_modifier` noch `on_kill` erneut für ihn.

**Zusammen mit [`damage_guard`](damage_guard.md):** `on_damage` verwendet den nach dem Schutz und allen
weiteren Listenern verbleibenden Endschaden. Bei Teilreduktion gelten dessen `min_damage`-Grenzen;
vollständig abgefangene oder unabhängig abgebrochene Treffer lösen keine Reaktion aus. Teilen Schutz
und Reaktion dasselbe Nutzungslimit, werden zuerst alle reservierten Schutzaktivierungen abgerechnet.
Die letzte Schutzladung kann daher keine zusätzliche Reaktion bezahlen.

## Wann einsetzen?

- Nachtwaffe: doppelter Schaden nur bei Nacht
- Sonnenklinge: Bonus-Schaden nur am Tag oder in bestimmten Biomen
- Jagdklingen je Mob-Typ: Zombie-Klinge gibt Speed, Spinnen-Klinge Schadensbonus gegen Spinnen
- Kill-Belohnungen per Befehl (Kill-Zähler, Währung, Loot)

## Konfiguration

| Key | Typ | Default | Beschreibung |
|---|---|---|---|
| `Mechanics.event_trigger.on_kill.mob_filter` | `List<String>` | `[]` | EntityTypes, bei denen `on_kill` auslöst; leer = alle. Ein Filter ohne einen einzigen gültigen Eintrag deaktiviert `on_kill` (statt es auf alle zu öffnen) |
| `Mechanics.event_trigger.on_kill.include_players` | `boolean` | `false` | Auch Spieler als Opfer zählen |
| `Mechanics.event_trigger.on_kill.cooldown` | `int`/`String` | `0` | Cooldown pro Spieler und Item (`10`, `10s`, `5min`, ...); `0` = keiner |
| `Mechanics.event_trigger.on_kill.effects` | `List<Map>` | `[]` | Effekte für den Killer (Felder unten) |
| `Mechanics.event_trigger.on_kill.commands` | `List<String>` | `[]` | Konsolenbefehle mit `{player}` und `{target}`; laufen im nächsten Tick |
| `Mechanics.event_trigger.damage_modifier.factor` | `double` | `1.0` | Schadensmultiplikator, `>= 0`; negative Werte deaktivieren `damage_modifier` |
| `Mechanics.event_trigger.damage_modifier.world_time` | `String` | `any` | `day`, `night` oder `any`; ungültig deaktiviert `damage_modifier` |
| `Mechanics.event_trigger.damage_modifier.mob_filter` | `List<String>` | `[]` | Nur bei diesen EntityTypes; leer = alle (auch Spieler) |
| `Mechanics.event_trigger.damage_modifier.biomes` | `List<String>` | `[]` | Nur in diesen Biomen des Spielers; leer = überall |

> `on_kill` lädt nur mit mindestens einem gültigen Effekt oder Befehl. Ohne einen gültigen Unterabschnitt lädt die gesamte Mechanic nicht.

**Felder pro `on_kill.effects`-Eintrag:**

| Key | Typ | Default | Beschreibung |
|---|---|---|---|
| `type` | `String` | – | **(Pflicht)** PotionEffectType (Legacy-Name oder Registry-Key) |
| `amplifier` | `int` | `0` | Effektstufe (0 = Stufe I) |
| `duration` | `int` | `1` | Dauer in Sekunden |
| `chance` | `double` | `1.0` | Wahrscheinlichkeit 0.0–1.0, pro Effekt gewürfelt |

### Eingehender Schaden: `on_damage`

Alle folgenden Felder liegen unter `Mechanics.event_trigger.on_damage`:

| Key | Typ | Default | Beschreibung |
|---|---|---|---|
| `slot` | String | Pflicht | `mainhand`, `offhand`, `armor_head`, `armor_chest`, `armor_legs`, `armor_feet`; `any` bedeutet wie bei `passive_effect` eine der beiden Hände |
| `causes` | Liste von Strings | `[]` | Paper `EntityDamageEvent.DamageCause`-Namen; leer = alle. Nahkampf: `ENTITY_ATTACK`, `ENTITY_SWEEP_ATTACK`; Fall: `FALL` |
| `min_damage` | Zahl | `0` | Endschaden muss mindestens diesen Wert erreichen und immer positiv sein; endlich und ≥ 0 |
| `chance` | Zahl | `1.0` | Endlich, 0–1; `0` löst nie aus, `1` immer; ein Wurf pro Ereignis und Reaktion |
| `cooldown` | Zahl/String | `0` | Sekunden oder Dauer wie `10s`, `5min`, `2h`, `500ms`; Rundung auf ganze Sekunden wie bei bestehenden Mechanics; endlich, nicht negativ, höchstens 2147483647 Sekunden |
| `effects` | Liste von Maps | Pflicht | Mindestens ein Effekt; Ziel ist immer der getroffene Spieler |
| `effects[].type` | String | Pflicht | PotionEffectType als Legacy-Name oder Registry-Key, z. B. `REGENERATION`, `minecraft:speed` |
| `effects[].amplifier` | Ganzzahl | `0` | 0–255; `0` = Stufe I |
| `effects[].duration` | Ganzzahl | `1` | Sekunden, 1–107374182 (Umrechnung in Ticks ohne Überlauf) |
| `uses`, `worlds`, `requires` | Abschnitte | keine Limits | Gemeinsame [MechanicLimits](../_limits.md), direkt im `on_damage`-Abschnitt |

Ungültige Werte deaktivieren den gesamten `on_damage`-Unterabschnitt. Die Lade-Warnung nennt Item-ID und Feldpfad (bei Effekten inklusive Index); gültige `on_kill`/`damage_modifier` bleiben geladen. Es gibt keine zusätzlichen Auslöse-/Cooldown-Nachrichten. `uses.lore` und `requires.message` verwenden die vorhandene MiniMessage-/Limits-Konvention; es werden keine neuen Language-Schlüssel benötigt.

**Zeitpunkt und Exemplarbindung:** Beim Damage-Event auf `LOWEST` wird die Ausrüstung erfasst, ohne Effekte, Nutzungen oder Inventaränderungen. Auf dem Spieler-/Entity-Scheduler wird einen Tick später der endgültige Abbruchstatus und Endschaden desselben Events geprüft. Auch ein nach unserem Listener abgebrochener Treffer kostet deshalb nichts. Spieler müssen weiterhin online, gültig und lebendig sein; Logout und Tod verwerfen ausstehende Reaktionen auch nach schnellem Relog/Respawn. Reloads verwerfen ausstehende alte Konfigurationen. Limits werden bei der Ausführung geprüft.

Das ursprüngliche NMS-Stack-Objekt muss weiterhin im erfassten Slot liegen. Nexo-ID oder identische Metadaten allein genügen nicht. Ein Austausch gegen ein anderes Exemplar derselben ID, Slotwechsel oder Entfernen verhindert die Reaktion. Diese konservative Bindung verwirft auch ein durch ein anderes Plugin vollständig neu aufgebautes Stack-Objekt. Reine Haltbarkeits-/Metadatenänderungen am selben Stack behalten die Bindung.

**Abrechnung und Mehrfachausrüstung:** Pro Ereignis und Nexo-ID wird dieselbe Reaktion höchstens einmal ausgewertet, auch bei `any` in beiden Händen. Reihenfolge: Haupthand, Nebenhand, Kopf, Brust, Beine, Füße. Das erste weiterhin gebundene, nicht leere passende Exemplar wird verwendet. Verschiedene Nexo-IDs können unabhängig reagieren. Der Cooldown gilt pro Spieler und Nexo-ID nur für `on_damage`, auch nach Itemwechsel und Relog; er liegt im Speicher und endet bei Plugin-/Serverneustart. Fehlende Voraussetzungen, leerer Nutzungsstand, fehlgeschlagene Chance oder komplett abgelehnte Effekte starten keinen Cooldown. Die letzte Nutzung führt die Reaktion noch aus, dann greifen `destroy`, `keep` oder `consume` wie üblich. Mehrere Treffer im selben Tick werden getrennt verarbeitet; ein erfolgreicher erster Treffer sperrt nachfolgende über den Cooldown.

**Geprüfter Paper-Ablauf:** Das Modul bindet `paper-api:26.1.2.build.59-stable` und `paper-nms:26.1.2.build.59-stable-SNAPSHOT` ein. Das Manifest des lokal aufgelösten Server-JARs nennt `26.1.2-59-b8b4a1c` (Git-Commit `b8b4a1c`). In diesem JAR ruft `LivingEntity.hurtServer` zuerst `handleEntityDamage` auf (vollständige Bukkit-Handlerliste), liest dann `getFinalDamage()` und ruft `actuallyHurt` auf. Dort folgt die `isCancelled()`-Prüfung vor der Anwendung auf die Gesundheit. `MONITOR` liegt also noch vor dem Abschluss. Die Sources dieses API-JARs enthalten kein Damage-Post-Event. Außerdem verwirft `CraftLivingEntity.addPotionEffect` in diesem Build den internen Erfolgswert und gibt stets `true` zurück. Für die Abrechnung nutzt der Auslöser daher `LivingEntity.addEffect` mit demselben `PLUGIN`-Cause und unverändertem Bukkit-Potion-Event; dessen Rückgabewert berücksichtigt abgebrochene oder abgelehnte Effekte. Verifiziert über `javap -p -c` am eingebundenen NMS-JAR; die [Paper-API-Dokumentation](https://jd.papermc.io/paper/26.1.2/org/bukkit/event/entity/EntityDamageEvent.html) beschreibt Endschaden und Abbruchstatus. Ein Gesundheitsvergleich oder `lastDamageCause` wird nicht verwendet, damit mehrere Treffer/Heilung zwischen Event und Ausführung keine Treffer vertauschen.

### Beispiele: Regeneration nach Nahkampf, Geschwindigkeit nach Fall

Diese Beispiele werden auch als [auslieferbare YAML-Datei](../../src/main/resources/examples/mmo/event_trigger_damage_example.yml) mitgeliefert und im Test über `ItemConfigUtil` geladen.

```yaml
regenerationsbrust:
  material: IRON_CHESTPLATE
  Mechanics:
    event_trigger:
      on_damage:
        slot: armor_chest
        causes: [ENTITY_ATTACK, ENTITY_SWEEP_ATTACK]
        min_damage: 2.0
        chance: 0.25
        cooldown: 20s
        effects:
          - type: REGENERATION
            amplifier: 0
            duration: 5
        uses:
          max: 50
          on_empty: keep
          lore: '<gray>Reaktionen: <white>{uses}/{max}'

fallstiefel:
  material: LEATHER_BOOTS
  Mechanics:
    event_trigger:
      on_damage:
        slot: armor_feet
        causes: [FALL]
        min_damage: 1.0
        chance: 1.0
        cooldown: 10s
        effects:
          - type: SPEED
            amplifier: 1
            duration: 8
```

### Verifikation und offene Staging-Fälle

Ausgeführt: `mvn -o clean verify` mit JDK 25, BUILD SUCCESS; im isolierten Commit-Inhalt 102 Tests, im vollständigen vorhandenen Arbeitsstand 150 Tests, jeweils 0 Fehler und 0 übersprungen. Darunter sind 28 neue Tests für Laden und Ausführung von `on_damage`. Plugin-Artefakt: `target/NexoAddon-1.17.0.jar`.

Automatisiert: späte Cancellation, spätere Endschadensänderung/Nullschaden, Ursachenfilter, inklusive Mindestschadensgrenze, Chance samt 0/1 und Grenzwurf, Cooldown-Grenze, abgelehnte Effekte/Abrechnung, alle `on_empty`-Modi, Mehrfachausrüstung, identische Nexo-ID beim Austausch, Slotwechsel, Logout/Tod, Reload und mehrere ausstehende Treffer. Konfigurationstests prüfen Wertebereiche, Feld-Diagnosen und beide Beispiele über den Produktionsloader.

Auf einem Staging-Server bleiben echte Paper/Nexo-Inventarspiegel mit Rüstungsverschleiß, Schutzplugins mit später Cancellation, Absorption/Schilde, stärkere bestehende bzw. abgebrochene Potion-Effekte, letzte Nutzung aller Modi sowie schnelle Inventarwechsel/Logout und Folia-Regionswechsel im Zusammenspiel zu prüfen. Die Tests simulieren die spätere Eventänderung und Scheduler-Ausführung; sie starten keinen vollständigen Gameserver.

## Beispiel

```yaml
nachtklinge:
  material: NETHERITE_SWORD
  Mechanics:
    event_trigger:
      damage_modifier:
        world_time: night
        factor: 2.0

zombieklinge:
  material: IRON_SWORD
  Mechanics:
    event_trigger:
      on_kill:
        mob_filter: [ZOMBIE, HUSK, DROWNED]
        cooldown: 0
        effects:
          - type: SPEED
            amplifier: 1
            duration: 15
            chance: 1.0
```
