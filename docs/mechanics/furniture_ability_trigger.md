# Furniture Ability Trigger

> Ein Nexo-Furniture löst bei Klick eine Fähigkeit aus (aktuell einen Partikelstrahl), mit Cooldown pro Spieler und Furniture-Instanz.

| | |
|---|---|
| **Config-Key** | `Mechanics.furniture.ability_trigger` |
| **Gilt für** | Furniture |
| **Listener-Klasse** | `FurnitureAbilityListener` (`items/furniture/`) |
| **Toggle/Sneak-Verhalten** | `trigger: right_click` oder `shift_right_click`; kein Toggle |

## Was macht sie?

Der Listener hängt sich bei `MONITOR` an Nexos `NexoFurnitureInteractEvent` und löst den eingebetteten Beam aus. Er **ändert oder storniert das Nexo-Event nie** und überspringt Klicks, die Nexo mit `useFurniture == DENY` abgelehnt hat; nur die Haupthand zählt. Der Strahl beginnt am Furniture (`from: furniture_front`, Blickrichtung des Furniture, `offset` wird mit dessen Yaw gedreht) oder am Auge des Spielers (`eye_of_player`). Der Beam-Kern (`BeamCore`) ist derselbe wie beim Item-[Beam](beam.md), nur mit zusätzlichen Obergrenzen für Reichweite und Partikel.

## Wann einsetzen?

- Deko-Laser, Leuchtfeuer oder Leitstrahlen, die Spieler per Klick aktivieren
- Event-Aufbauten mit einem Furniture als „Kanone“
- Gegner-Fallen mit `damage > 0` (Plot-Schutz wird dann geprüft)

## Konfiguration

| Key | Typ | Default | Beschreibung |
|---|---|---|---|
| `...ability_trigger.ability` | `String` | `beam` | Aktuell nur `beam` |
| `...trigger` | `String` | `right_click` | `right_click` oder `shift_right_click` |
| `...cooldown` | Zeit | `0` | Zahl in Sekunden oder `5s`/`2min`; pro Spieler **und** Furniture-Instanz, nur im Speicher, beim Verlassen gelöscht |
| `...from` | `String` | `furniture_front` | `furniture_front` oder `eye_of_player` |
| `...offset.x / y / z` | `double` | `0` | Rechts/oben/vorn relativ zum Furniture, je ±16 |
| `...max_range` | `double` | `32` | Harte Reichweite, 1–64, unabhängig von `beam.range` |
| `...max_particles_per_trigger` | `int` | `400` | Partikelbudget je Auslösung, 1–2000 |
| `...permission` | `String` | keine | Zusätzliche Permission |
| `...beam` | Abschnitt | **(Pflicht)** | Wie [`Mechanics.beam`](beam.md) (ohne `trigger`/`cooldown`, die gelten oben); `damage` ist standardmäßig `0` |
| `...worlds`, `requires` | – | unbeschränkt | [MechanicLimits](../_limits.md); `uses` wird abgelehnt (kein Item, das den Zähler trägt) |

Ungültige Werte laden die Mechanic nicht (Warnung mit Item-ID und Grund).

## Beispiel

Vollständig: [`FURNITURE_ABILITY_TRIGGER_CONFIG_EXAMPLE.yml`](../../src/main/resources/examples/FURNITURE_ABILITY_TRIGGER_CONFIG_EXAMPLE.yml).

```yaml
test_strahlmast:
  Mechanics:
    furniture:
      ability_trigger:
        trigger: right_click
        cooldown: 5s
        from: furniture_front
        offset: { x: 0, y: 1.2, z: 0.5 }
        max_range: 24
        beam:
          range: 20
          damage: 0
```

## Hinweise & Besonderheiten

- **Nexos eigene Interaktionen:** Ein einfacher Klick löst bei Furniture mit `states`/Licht bereits Nexos Zustandswechsel aus; beides passiert dann gleichzeitig. Für getrennte Auslösung Nexo mit `on_sneak: true` konfigurieren (Zustand per Sneak-Klick) und hier `trigger: right_click`, oder umgekehrt. Sitzen (`seats`) bleibt davon unberührt.
- **Reihenfolge:** Nexo feuert sein Event zuerst, NexoAddon lauscht danach bei `MONITOR`; Nexos Ergebnis kann der Trigger nicht beeinflussen.
- **Chunks:** Der Strahl endet an nicht geladenen Chunks (kein Laden).
- Schaden (`beam.damage > 0`) wird nur ausgelöst, wenn der Plot-/Schutz-Check an der Furniture-Position erlaubt.
- Folia: Der Trigger läuft im Event-Thread der Furniture-Region; Wesen außerhalb dieser Region werden nicht garantiert getroffen.
