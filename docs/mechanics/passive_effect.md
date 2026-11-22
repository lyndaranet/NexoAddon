# Passive Effect

> Wendet dauerhaft Potion-Effekte und/oder Attribut-Boni an, solange ein Item im konfigurierten Ausrüstungsslot getragen wird.

| | |
|---|---|
| **Config-Key** | `Mechanics.passive_effect` |
| **Gilt für** | Item (beliebiger Ausrüstungsslot je nach `slot`) |
| **Listener-Klasse** | `PassiveEffectMechanic.PassiveEffectMechanicListener` |
| **Toggle/Sneak-Verhalten** | Kein manuelles Toggle – automatisch aktiv, solange das Item im richtigen Slot sitzt und `conditions` erfüllt sind |

`passive_effect` gehört zum generischen MMO-Ability-Baukasten, unterscheidet sich aber von den trigger-basierten Abilities (right_click/sneak): Es ist dauerhaft "an", solange das Item getragen wird, und nutzt ein eigenständiges `conditions`-Set (Sneak/Sprint/Health/Biom/Tageszeit) statt des gemeinsamen Ability-Bedingungssystems.

## Was macht sie?

Alle passenden Items in Haupt-/Nebenhand und den vier Rüstungsslots wirken gleichzeitig. Slotregeln und Bedingungen gelten pro Quelle, auch bei zwei Kopien derselben Nexo-ID. Ein Task pro ausgerüstetem Spieler prüft die Slots jede Tick; Setbedingungen werden dabei immer neu geprüft, andere Bedingungen und Partikel pro Item im `reapply_ticks`-Intervall. Deaktivierte Bedingungen halten die Überwachung aufrecht.

Pro Potion-Typ gewinnt der höchste aktive `amplifier`. Gleichstände werden in fester Reihenfolge entschieden: Haupt-, Nebenhand, Kopf, Brust, Beine, Füße; danach Reihenfolge innerhalb der Effektliste. Beim Wegfall einer Quelle wird direkt auf die nächststärkere gültige Ausrüstungsquelle gewechselt.

Nur selbst angewendete Potion-Effekte werden entfernt. Stärkere oder gleich starke fremde Effekte behalten ihre Laufzeit und Darstellung. Verdrängte schwächere fremde Effekte und ihre Hintergrundkette werden mit weiterlaufender Restlaufzeit gesichert und wiederhergestellt. Fremde Änderungen werden über `EntityPotionEffectEvent` erkannt, einschließlich gleich aussehender Ersetzungen; Milch/Entfernung verwirft alte Sicherungen. Eigene Effekte, die durch einen stärkeren fremden Effekt in die Hintergrundkette geraten, werden anhand ihrer Herkunft bereinigt, ohne den sichtbaren fremden Effekt zu entfernen.

Die gemeinsame [effect_resistance](effect_resistance.md) kann neue fremde Anwendungen vor der Quellenverwaltung verkürzen oder blockieren. Der Tracker sichert dann deren tatsächlich akzeptierte Dauer. Eigene passive Aktualisierungen und die Wiederherstellung schon laufender fremder Sicherungen tragen einen internen Anwendungskontext und werden nicht erneut verkürzt oder durch Immunität blockiert. Fremde Anwendungen mit `Cause.PLUGIN` sind dadurch nicht allgemein ausgenommen; eine abgewehrte fremde Ersetzung verändert den Besitz der passiven Quelle nicht.

Ausrüstungsereignisse werden nach dem Commit in der nächsten Tick verarbeitet, einschließlich Inventar-Drag, Drop, Itembruch und Papers `EntityEquipmentChangedEvent` (z. B. Dispenser/Pluginänderungen). Login, Respawn, Weltwechsel, Tod, Logout, Config-Reload und Plugin-Disable sind angebunden. Bereits eingeloggte Spieler werden bei Registrierung und Reload berücksichtigt.

## Wann einsetzen?

- Ausrüstungssets mit passiven Boni (Ringe, Amulette, Rüstungsteile)
- Zustandsabhängige Buffs (Notfall-Regeneration bei niedriger HP, Sprint-Boost)
- Biom- oder tageszeitabhängige Ausrüstung (z. B. Nacht-Regeneration)

## Konfiguration

> Kein einzelner Pflicht-Key – schon ein leerer `Mechanics.passive_effect:`-Block aktiviert die Mechanic (dann ohne Effekte, nur ggf. Sounds/Partikel).

| Key | Typ | Default | Beschreibung |
|---|---|---|---|
| `Mechanics.passive_effect.slot` | `String` | `"mainhand"` | Slot, in dem das Item aktiv sein muss: `mainhand`, `offhand`, `armor_head`, `armor_chest`, `armor_legs`, `armor_feet`, oder `any` (= mainhand ODER offhand) |
| `Mechanics.passive_effect.reapply_ticks` | `int` | `40` | Intervall in Ticks, in dem Effekte erneuert und Bedingungen neu geprüft werden |
| `Mechanics.passive_effect.potion_effects` | `List<Map>` | `[]` | Liste der Potion-Effekte, s. Tabelle unten |
| `Mechanics.passive_effect.attribute_modifiers` | `List<Map>` | `[]` | Liste der Attribut-Modifikatoren, s. Tabelle unten |
| `Mechanics.passive_effect.conditions.on_sneak` | `bool` | `false` | Nur aktiv während der Spieler schleicht |
| `Mechanics.passive_effect.conditions.on_sprint` | `bool` | `false` | Nur aktiv während der Spieler sprintet |
| `Mechanics.passive_effect.conditions.health_below` | `int` | `100` | Nur aktiv, wenn die HP in Prozent ≤ diesem Wert liegt |
| `Mechanics.passive_effect.conditions.biomes` | `List<String>` | `[]` (kein Filter) | Nur aktiv in diesen Biomen (Registry-Key oder Legacy-Enum-Name) |
| `Mechanics.passive_effect.conditions.world_time` | `String` | `"any"` | Nur aktiv bei `day`, `night` oder `any` |
| `Mechanics.passive_effect.conditions.sets` | `List<Map>` | `[]` | Setanforderungen, alle per UND mit vorhandenen Bedingungen kombiniert; siehe unten |
| `Mechanics.passive_effect.ambient_particle` | `String` | keiner | Partikel bei der Intervallprüfung mit erfüllten Zustands- und Setbedingungen |
| `Mechanics.passive_effect.activate_sound` | `String` | keiner | Sound beim Aktivieren |
| `Mechanics.passive_effect.deactivate_sound` | `String` | keiner | Sound beim Deaktivieren |

**Felder pro `potion_effects`-Eintrag:**

| Key | Typ | Default | Beschreibung |
|---|---|---|---|
| `type` | `String` | – | **(Pflicht)** PotionEffectType |
| `amplifier` | `int` | `0` | Effektstufe (0 = Stufe I) |

**Felder pro `attribute_modifiers`-Eintrag:**

| Key | Typ | Default | Beschreibung |
|---|---|---|---|
| `attribute` | `String` | – | **(Pflicht)** Attribut, z. B. `GENERIC_MAX_HEALTH` (Legacy) oder `max_health` (Registry-Key) |
| `operation` | `String` | `ADD_NUMBER` | `AttributeModifier.Operation` (`ADD_NUMBER`, `ADD_SCALAR`, `MULTIPLY_SCALAR_1`) |
| `amount` | `double` | `0.0` | Wert des Modifikators |

## Beispiel

```yaml
GUARDIAN_CHESTPLATE:
  displayname: "<aqua>Guardian Chestplate"
  Mechanics:
    passive_effect:
      slot: armor_chest
      reapply_ticks: 60
      attribute_modifiers:
        - attribute: GENERIC_MAX_HEALTH
          operation: ADD_NUMBER
          amount: 8.0

CRISIS_AMULET:
  displayname: "<dark_red>Crisis Amulet"
  Mechanics:
    passive_effect:
      slot: offhand
      reapply_ticks: 40
      potion_effects:
        - type: REGENERATION
          amplifier: 2
      conditions:
        health_below: 30
        world_time: night
      activate_sound: ENTITY_EXPERIENCE_ORB_PICKUP
```

## Wiederverwendbare Setbedingungen

`Mechanics.equipment_sets` ist eine Liste frei gewählter Set-IDs am jeweiligen Nexo-Item. Auch Items ohne eigene `passive_effect` können Setmitglieder sein. Ein Item darf mehreren Sets angehören. Mitgliedschaften und `required_parts` verwenden exakte, groß-/kleinschreibungssensitive IDs; das Addon speichert dafür keine zusätzlichen Daten im ItemStack.

Unter `Mechanics.passive_effect.conditions.sets` steht eine Liste von Anforderungen:

| Feld pro Eintrag | Default | Bedeutung |
|---|---|---|
| `set` | Pflicht | Set-ID aus `Mechanics.equipment_sets` |
| `min_parts` | `1` | Ganze Mindestanzahl belegter passender Slots, mindestens 1 und höchstens Anzahl erlaubter Slots |
| `slots` | `[armor_head, armor_chest, armor_legs, armor_feet]` | Erlaubte Slots; zusätzlich sind `mainhand` und `offhand` möglich. `any` ist hier kein gültiger Slot. Slotnamen sind unabhängig von Groß-/Kleinschreibung. |
| `required_parts` | `[]` | Nexo-Item-IDs, die alle zusätzlich in diesen Slots als Mitglieder dieses Sets ausgerüstet sein müssen |

Pro Slot zählt genau ein Teil, unabhängig von der Stackgröße. Zwei Kopien derselben ID in zwei erlaubten Slots zählen als zwei Teile; für unterschiedliche Pflichtteile dient `required_parts`. Ein Pflichtteil im falschen Slot oder ohne passende Setzugehörigkeit erfüllt die Anforderung nicht. Die Slotliste gilt für die gesamte Anforderung, nicht separat je Pflichtteil. Leere Slots, Luft, leere Stacks, Vanilla-Items und das normale Inventar zählen nicht.

Alle Listeneinträge sind mit UND verknüpft, ebenso Setbedingungen und bestehende Sneak-/Sprint-/HP-/Biom-/Zeitbedingungen. Damit sind gemischte Kombinationen möglich, etwa zwei Guardian-Rüstungsteile **und** zwei Mage-Handitems. Ein Slot kann innerhalb jeder einzelnen Anforderung nur einmal zählen; ein Item mit mehreren Mitgliedschaften darf in mehreren Anforderungen zählen. Andere Sets verhindern einen Teilbonus nicht. Unbekannte Set- oder Item-IDs erfüllen keine Anforderung. Fehlende `sets` oder `sets: []` fügen keine Einschränkung hinzu.

Ungültige explizite Setbedingungen (z. B. falscher Listentyp, unbekannte Schlüssel/Slots, leere Slotliste oder unmögliche Mindestanzahl) überspringen die betroffene `passive_effect` mit einer Logwarnung. Ungültige Mitgliedschaften werden mit Warnung als leer behandelt. Bestehende Configs ohne Setfelder behalten ihre Defaults.

### Zweiteiler- und vollständiger Rüstungsset-Bonus

Der Helm trägt den Zweiteiler-Bonus, die Brustplatte den Vollset-Bonus. Bei vier Teilen bleiben beide aktiv; bei zwei beliebigen Guardian-Teilen einschließlich Helm nur dessen Speed-Bonus. Jeder Bonus wird einmal an seinem Träger definiert. Derselbe Attributbonus auf mehreren Trägern würde wie bisher pro Quelle addiert.

```yaml
SET_GUARDIAN_HELMET:
  material: DIAMOND_HELMET
  Mechanics:
    equipment_sets: [guardian]
    passive_effect:
      slot: armor_head
      potion_effects:
        - type: SPEED
          amplifier: 0
      conditions:
        sets:
          - set: guardian
            min_parts: 2
            slots: [armor_head, armor_chest, armor_legs, armor_feet]

SET_GUARDIAN_CHESTPLATE:
  material: DIAMOND_CHESTPLATE
  Mechanics:
    equipment_sets: [guardian]
    passive_effect:
      slot: armor_chest
      attribute_modifiers:
        - attribute: max_health
          operation: ADD_NUMBER
          amount: 8.0
      conditions:
        sets:
          - set: guardian
            min_parts: 4
            slots: [armor_head, armor_chest, armor_legs, armor_feet]
            required_parts: [SET_GUARDIAN_HELMET, SET_GUARDIAN_CHESTPLATE, SET_GUARDIAN_LEGGINGS, SET_GUARDIAN_BOOTS]

SET_GUARDIAN_LEGGINGS:
  material: DIAMOND_LEGGINGS
  Mechanics:
    equipment_sets: [guardian]

SET_GUARDIAN_BOOTS:
  material: DIAMOND_BOOTS
  Mechanics:
    equipment_sets: [guardian]
```

Das ladbare [Config-Beispiel](../../src/main/resources/examples/mmo/equipment_sets_example.yml) enthält zusätzlich einen Mischset-Bonus mit `on_sneak`, zwei Guardian-Rüstungsteilen und zwei Mage-Handitems.

Der gemeinsame `EquipmentSetEvaluator` liegt unter `items.conditions`: `snapshot(player, itemIdResolver)` liest die sechs Ausrüstungsslots, `matches(requirements, snapshot, membershipResolver)` prüft alle Anforderungen ohne Effekt- oder Schedulerabhängigkeit. `EquipmentSetConfig` stellt den Parser für weitere Mechanics bereit. Bisher verwendet nur `passive_effect` diese Setbedingungen; es gibt keine globale Bonusregistrierung. Ohne den konfigurierten Träger ist dessen Bonus inaktiv.

## Hinweise & Besonderheiten

- Attribut-Modifikatoren sind transient (`addTransientModifier`). Ihre Schlüssel enthalten Slot, unveränderte Nexo-ID als Hash und den Index des Config-Eintrags. Mehrere Boni auf dasselbe Attribut und gleiche Items in beiden Händen bleiben unabhängig. Änderungen werden abgeglichen; Logout/Disable entfernt eigene Werte explizit.
- Eine höhere Maximalgesundheit schafft nur Kapazität: Die aktuelle Gesundheit wird nicht erhöht. Sinkt das Maximum unter die aktuelle Gesundheit, wird diese auf das neue Maximum begrenzt, auch beim Verlust eines Setbonus und bei der Lifecycle-Bereinigung. Wiederholtes An-/Ablegen heilt nicht.
- Sneak/Sprint/HP/Biom/Tageszeit werden im `reapply_ticks`-Takt geprüft. Setbedingungen und Ausrüstung werden jede Tick abgeglichen; die Event-Verarbeitung verwendet die nach der Inventaränderung gültigen Slots.
- `slot: any` deckt nur `mainhand`/`offhand` ab, keine Rüstungsslots.
- Die bestehenden Config-Keys und Defaults bleiben erhalten. `reapply_ticks <= 0` wird zur Laufzeit wie `1` behandelt; Effektlaufzeiten werden gegen Integer-Überlauf begrenzt.
- Die Hintergrundketten-Anbindung nutzt die bereits vorhandene NMS-Abhängigkeit für den in `pom.xml` festgelegten Paper-Build. Bei einem Versionswechsel muss sie erneut geprüft werden.
- Fremdplugins dürfen Potion-Events weiterhin abbrechen. Verhindern sie die Entfernung eines eigenen Effekts, wird keine Entfernung erzwungen; dessen begrenzte Restlaufzeit bleibt bestehen. Direkte NMS-Manipulationen anderer Plugins ohne Bukkit-Events können nicht zuverlässig einer Quelle zugeordnet werden.

## Prüfung

`PassiveEffectMechanicTest`, `PassiveEffectConfigTest`, `EquipmentSetEvaluatorTest` und `EquipmentSetConfigTest` prüfen Mehrfachausrüstung, Slotregeln, stärkste Quelle/Rückfall, Gleichstände, Bedingungen, Quellen-/Config-Wechsel, fremde Effekte und Restlaufzeiten, Hintergrundketten-Sicherungen, Event-Cancellation, wiederholtes An-/Ablegen sowie Lifecycle-Bereinigung. Hinzu kommen Teil-/Voll-/Mischsets, Pflichtteile, Stackgrößen, Slotwechsel eines unterstützenden Items, Mitgliedschafts-Reload, ungültige Setconfigs, Config-Kompatibilität und Maximalgesundheit ohne Heilgewinn. Die vorhandene Maven-Testsuite bleibt Teil des Builds.

Der optionale `PaperPassiveProbe` verwendet das bestehende Muster eines synthetischen ServerPlayers. `scripts/Prepare-PaperPassiveProbe.ps1` bereitet einen isolierten Server mit einem vorhandenen Paper-JAR und einer bereits akzeptierten EULA-Datei vor. Er prüft native Effektketten, echte Potion-Events und Attribute ohne Nexo-Bootstrap; Ergebnisdatei `PASS` oder `FAILED` im Serververzeichnis.

Prüfstand 2026-11-22: `mvn -o -B package` erfolgreich, 439 Tests ohne Fehler/Überspringen (davon 27 für `passive_effect`). Der native Probe bestand jeweils 34 Prüfungen auf Paper 26.1.2 Build 59 (Projektabhängigkeit) und Build 74. Das umfasst auch fremde schwächere Effekte, die nur Darstellungsflags des sichtbaren Effekts ändern, sowie kürzere gleich starke Fremdeffekte. Die Server wurden nach dem Test beendet.

Set-Erweiterung 2026-11-22: `mvn -o -B package` erfolgreich, **455 Tests**, keine Fehler oder übersprungenen Tests; davon **43** in den vier oben genannten Klassen. Der erweiterte native Probe bestand **46 Prüfungen auf Paper 26.1.2 Build 59**, einschließlich Teil-/Voll-/Mischsets, Rückfall auf eigene/fremde Effekte, unterstützendem Slotwechsel, Mitgliedschaftsänderungen, duplikatfreien Modifikatoren und Gesundheitsbegrenzung ohne Heilung. Ausführung mit synthetischem Spieler ohne Nexo-Bootstrap, Server danach beendet.

**Noch auf einem laufenden Server mit Nexo und echten Clients prüfen:** Rechtsklick-/Shift-Klick-/Drag-Ausrüstung, Hotbar/Handtausch, Dispenser, Rüstungsbruch, Tod mit/ohne `keepInventory`, Respawn/Reconnect, Addon-/Nexo-Reload und Disable sowie Wechselwirkung mit Tränken, Beacons, Milch und den tatsächlich installierten Fremdplugins. Sounds/Partikel und die sichtbare Effektanzeige ebenfalls prüfen. Folia benötigt eine gesonderte Prüfung; die bestehende Bukkit-Scheduler-Architektur wurde beibehalten.
