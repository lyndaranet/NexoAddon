# Measure

> Messstab für Bauspieler: zwei Klicks setzen zwei Punkte, die Actionbar zeigt Maße und Volumen, ein Partikelrahmen markiert den Bereich nur für den haltenden Spieler.

| | |
|---|---|
| **Config-Key** | `Mechanics.measure` |
| **Gilt für** | Item (Haupthand) |
| **Listener-Klasse** | `MeasureListener` (Maths in `MeasureGeometry`) |
| **Bedienung** | `pos1_trigger` (Default Linksklick auf Block), `pos2_trigger` (Rechtsklick auf Block), `reset_trigger` (Shift + Rechtsklick in die Luft) |

## Was macht sie?

Der Stab verändert nichts an der Welt und lädt keine Chunks. Punkt 1 und 2 werden pro Spieler im Arbeitsspeicher gehalten. Solange ein Messstab in der Haupthand liegt, zeigt ein gemeinsamer Task für alle Spieler die Maße in der Actionbar und zeichnet die 12 Kanten des Bereichs als Partikel nur für diesen Spieler. Ist nur ein Punkt gesetzt, zeigt der Stab live die Maße bis zum anvisierten Block (gedrosselt). Der Linksklick auf einen Block baut ihn nicht ab (das Event wird abgebrochen), ein Rechtsklick öffnet keine Kiste.

Anzeige-Platzhalter (MiniMessage): `<x>` `<y>` `<z>` (Kantenlängen inklusive der Endblöcke), `<volume>`, `<area>` (x·z), `<distance>` (Abstand der Mittelpunkte, 1 Nachkommastelle), `<blocks>` (Nicht-Luft-Blöcke, nur mit `count_blocks`, sonst `?`), `<pos1>`, `<pos2>`.

## Wann einsetzen?

- Bauwettbewerbe und Plot-Welten: Grundflächen und Höhen prüfen
- Vorab Maße für `builder_wand` oder Schablonen messen
- Admin-Werkzeug zum schnellen Abmessen

## Konfiguration

| Key | Typ | Default | Beschreibung |
|---|---|---|---|
| `pos1_trigger` / `pos2_trigger` | String | `left_click` / `right_click` | `left_click`, `right_click`, `shift_left_click`, `shift_right_click`, jeweils auf einen Block |
| `reset_trigger` | String | `shift_right_click` | wirkt nur in die Luft; alle drei Klicks müssen verschieden sein |
| `target` | String | `block` | `block` oder `face` (Messpunkt ist der Block vor der angeklickten Seite) |
| `max_range` | int | `128` | maximale Kantenlänge, darüber gibt es eine Meldung statt der Anzeige |
| `outline` | bool | `true` | Partikelrahmen (nur Kanten), nur für den Spieler |
| `outline_particle` (+ `_color`) | Partikel | `DUST` (`#40CEFC`) | Partikel ohne Zusatzdaten oder DUST mit `outline_particle_color` |
| `outline_interval` | int | `10` | Ticks zwischen zwei Updates (2–100) |
| `outline_max_points` | int | `400` | Punktbudget pro Update; große Bereiche bekommen größeren Punktabstand |
| `count_blocks` | bool | `false` | Nicht-Luft-Blöcke zählen, budgetiert (4096 Zellen pro Task-Lauf und Spieler), nur geladene Chunks; ein `+` hinter der Zahl markiert übersprungene Chunks |
| `count_max_volume` | int | `32768` | größere Bereiche werden nicht gezählt |
| `chat_summary` | bool | `true` | Zusammenfassung im Chat, sobald Punkt 2 gesetzt ist (mit Blockzahl nach Abschluss der Zählung) |
| `actionbar` | MiniMessage | Language-DB (`measure.display`) | `<gray>Maße: <white><x>×<y>×<z> <dark_gray>\| <gray>Volumen: <white><volume>`; leer = keine Anzeige |
| `messages.<name>` | MiniMessage | Language-DB | `pos1_set`, `pos2_set`, `reset`, `too_large`, `summary`, `summary_blocks`; leer = aus |
| `worlds`, `requires`, `conditions.sets` | – | – | Gemeinsame [MechanicLimits](../_limits.md); `uses` wird mit Warnung abgelehnt |

## Beispiel

```yaml
messstab:
  material: SPYGLASS
  Mechanics:
    measure:
      count_blocks: true
      chat_summary: true
      actionbar: "<gray>Maße: <white><x>×<y>×<z> <dark_gray>| <gray>Blöcke: <white><blocks>"
```

Vollständig mit Testitem: [MEASURE_CONFIG_EXAMPLE.yml](../../src/main/resources/examples/MEASURE_CONFIG_EXAMPLE.yml).

## Hinweise & Besonderheiten

- **Zustand:** Punkte liegen nur im Arbeitsspeicher und werden bei Weltwechsel, Logout, Tod, Reload und Shutdown gelöscht. Anzeige und Rahmen gibt es nur, solange ein Messstab in der Haupthand liegt; die Punkte bleiben beim Wegstecken erhalten.
- **Performance:** Ein einziger Task (alle 5 Ticks) für alle Spieler; Rahmen und Zählung sind budgetiert, es gibt keinen Task pro Item.
- **Ohne Rechte:** Der Stab misst überall, wo der Spieler Blöcke anklicken kann; er verändert nichts und braucht daher kein Baurecht.
- **Kein Block:** Das Item wird nie als Block platziert.
- **Konflikte:** `measure` belegt Links- und Rechtsklick und lässt sich nicht mit `builder_wand`, `random_place`, `area_plant` oder den übrigen Rechtsklick-Mechanics am selben Item kombinieren (der Loader warnt und lädt `measure` nicht).
