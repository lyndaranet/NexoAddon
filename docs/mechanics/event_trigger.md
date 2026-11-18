# Event Trigger

> Reagiert auf Kills und skaliert Schaden unter Bedingungen: `on_kill` gibt dem Spieler Effekte/Befehle beim Töten, `damage_modifier` multipliziert den Treffer-Schaden (Nachtwaffe, Sonnenklinge, Jagdklingen je Mob-Typ).

| | |
|---|---|
| **Config-Key** | `Mechanics.event_trigger` |
| **Gilt für** | Item (Waffe, Haupthand) |
| **Listener-Klasse** | `EventTriggerMechanic.EventTriggerMechanicListener` |
| **Toggle/Sneak-Verhalten** | Kein Toggle – wirkt automatisch, solange das Item in der Haupthand liegt |

`on_kill` und `damage_modifier` sind unabhängig voneinander und einzeln oder zusammen nutzbar. Die Mechanic ergänzt `on_hit` (Effekte auf das Ziel) und `passive_effect` (`conditions.world_time`), ersetzt sie aber nicht.

## Was macht sie?

**`on_kill`:** Tötet der Spieler mit dem Item in der Haupthand ein Wesen aus dem `mob_filter` (leer = alle), erhält *er* die konfigurierten Effekte (jeder mit eigener `chance`) und optional werden Konsolenbefehle ausgeführt. Spieler als Opfer sind standardmäßig ausgenommen (`include_players: false`). Ein optionaler Cooldown gilt pro Spieler und Item; während er läuft, passiert beim Kill nichts.

**`damage_modifier`:** Trifft der Spieler mit dem Item ein Wesen und ist die Bedingung erfüllt, wird der Basisschaden des Treffers mit `factor` multipliziert (`2.0` = doppelter Schaden). Die Rüstungs-/Resistenz-Reduktion von Vanilla wird danach aus dem neuen Basiswert berechnet; andere Schadensquellen werden nicht einzeln verändert. `world_time` wird wie bei `passive_effect` ausgewertet: `day` ist Weltzeit unter 12000 Ticks, `night` ist alles ab 12000. Bei `biomes` zählt das Biom des Spielers.

Befehle oder Effekte aus `on_kill` können selbst Schaden oder Kills auslösen. Dagegen sperrt die Mechanic den Spieler (Muster von `area_ability`) bis die Befehle im nächsten Tick gelaufen sind: In dieser Zeit greifen weder `damage_modifier` noch `on_kill` erneut für ihn.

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

> `on_kill` lädt nur mit mindestens einem gültigen Effekt oder Befehl. Ohne gültigen `on_kill` und `damage_modifier` lädt die gesamte Mechanic nicht.

**Felder pro `effects`-Eintrag:**

| Key | Typ | Default | Beschreibung |
|---|---|---|---|
| `type` | `String` | – | **(Pflicht)** PotionEffectType (Legacy-Name oder Registry-Key) |
| `amplifier` | `int` | `0` | Effektstufe (0 = Stufe I) |
| `duration` | `int` | `1` | Dauer in Sekunden |
| `chance` | `double` | `1.0` | Wahrscheinlichkeit 0.0–1.0, pro Effekt gewürfelt |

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
