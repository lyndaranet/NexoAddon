# Job Trigger

> Löst Befehle, Nachrichten und Sounds aus, wenn der Spieler im Lyndara-JobSystem ein Level erreicht, prestigt oder einen Tagesauftrag abschließt, solange das Item im konfigurierten Slot liegt.

| | |
|---|---|
| **Config-Key** | `Mechanics.job_trigger` |
| **Gilt für** | Item |
| **Listener-Klasse** | kein Bukkit-Listener: `JobTriggerMechanic` hängt über `JobSystemHook` an den Post-Events des JobSystems |
| **Toggle/Sneak-Verhalten** | Immer aktiv, solange das Item im `slot` liegt |

## Was macht sie?

Das JobSystem meldet nach der Vergabe `JobLevelUpEvent`, `JobPrestigeEvent` und `JobOrderCompleteEvent`. NexoAddon prüft dann die Items des Spielers (Haupthand, Nebenhand, Rüstung) und führt für jedes passende `job_trigger`-Item alle Trigger aus, deren Ereignis, Job und Level- bzw. Prestige-Filter passen. Befehle laufen als Konsole einen Tick später, damit sie nicht in die laufende Job-Aktualisierung hineinfunken. Das Ereignis ist nur lesbar, der Trigger kann die Belohnung nicht verändern.

## Wann einsetzen?

- Talisman, der bei Level 25, 50 oder Prestige einen Crate-Key oder ein Nexo-Item gibt
- Sound und Nachricht beim Level-Up, nur wenn ein bestimmtes Item getragen wird
- Belohnung pro erledigtem Tagesauftrag für Spieler mit einem Item im Ausrüstungsslot

## Konfiguration

| Key | Typ | Default | Beschreibung |
|---|---|---|---|
| `Mechanics.job_trigger.slot` | `String` | `any` | Wo das Item liegen muss: `mainhand`, `offhand`, `armor_head`, `armor_chest`, `armor_legs`, `armor_feet` oder `any` (irgendein Ausrüstungsslot). Ungültig: Mechanic lädt nicht (Warnung) |
| `Mechanics.job_trigger.triggers` | `List<Map>` | – | **(Pflicht)** Liste von Triggern, siehe unten. Ohne gültigen Trigger lädt die Mechanic nicht |
| `Mechanics.job_trigger.worlds.*` | – | – | Weltbeschränkung, siehe [_limits.md](../_limits.md) |
| `Mechanics.job_trigger.requires.*` | – | – | Job-Voraussetzung, siehe [_limits.md](../_limits.md) |

Felder eines Triggers:

| Key | Typ | Default | Beschreibung |
|---|---|---|---|
| `on` | `String` | – | **(Pflicht)** `level_up`, `prestige` oder `order_complete` |
| `job` | `String` oder `List<String>` | `any` | Job-ID (Enum-Name oder deutscher Name ohne Umlaute) oder `any` |
| `levels` | `List<int>` | leer | Nur bei `level_up`: nur bei diesen Leveln; leer = jedes Level |
| `prestiges` | `List<int>` | leer | Nur bei `prestige`: nur bei diesen Stufen; leer = jede Stufe |
| `commands` | `List<String>` | leer | Konsolenbefehle. Platzhalter: `{player}`, `{uuid}`, `{job}` (Enum-Name), `{job_name}` (deutscher Name), `{level}`, `{prestige}` |
| `message` | `String` (MiniMessage) | – | Nachricht an den Spieler. Platzhalter: `<player>`, `<job>`, `<level>`, `<prestige>` |
| `sound` | `String` | – | Bukkit-Sound, wird dem Spieler vorgespielt |

Ein Trigger ohne `commands`, `message` und `sound` wird mit Warnung übersprungen.

## Beispiel

```yaml
talisman_des_gelehrten:
  material: PAPER
  Mechanics:
    job_trigger:
      slot: offhand
      triggers:
        - on: level_up
          job: graeber
          levels: [25, 50]
          message: "<green>Gräber Level <level> erreicht!"
          sound: ENTITY_PLAYER_LEVELUP
          commands:
            - "nexo give {player} crate_key_common 1"
        - on: order_complete
          commands:
            - "eco give {player} 50"
```

## Hinweise & Besonderheiten

- **Soft-Dependency:** Ohne JobSystem auf dem Server (oder mit einem JobSystem ohne die Post-Events) bleibt die Mechanic inaktiv, siehe [Job Boost](job_boost.md#abhängigkeit-vom-jobsystem).
- **Mehrere Level auf einmal:** Das JobSystem feuert pro erreichtem Level ein Event, ein doppeltes Level-Up löst die Trigger also zweimal aus, in Reihenfolge.
- **Nach Prestige:** Das Level startet wieder bei 1, `levels: [25]` löst deshalb in jedem Prestige-Durchlauf erneut aus. Für einmalige Belohnungen den Befehl selbst absichern (z. B. Permission oder Cooldown im Ziel-Plugin).
- **Befehle sind Konsolenbefehle:** Sie laufen mit Konsolenrechten. Nur Befehle eintragen, die du kontrollierst; die Platzhalter enthalten keine Spielereingaben außer dem Spielernamen.
- **Gleiches Item mehrfach:** Dasselbe Nexo-Item in zwei Slots löst nur einmal aus.
