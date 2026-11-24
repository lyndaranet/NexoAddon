# Double Strike

`Mechanics.double_strike` plant nach bestätigtem direktem Nahkampftreffer einen verzögerten Zusatztreffer auf genau dasselbe Ziel. Sweeps und Projektile lösen nicht aus. Die gemeinsame Trefferbestätigung verlangt tatsächlichen Gesundheitsverlust nach vollständigem Event-Durchlauf.

## Konfiguration

| Key | Standard | Bedeutung |
|---|---|---|
| `id` | Pflicht | Fähigkeits-ID; Deduplizierung und Cooldown pro Spieler/ID. Widersprüchliche Definitionen werden abgelehnt. |
| `slot` | `mainhand` | Gemeinsamer Ausrüstungsslot. |
| `chance` | `1` | 0–1, einmal je bestätigtem Treffer und ID. |
| `delay_ticks` | `12` | Ganzzahl 10–100 Serverticks ab Bestätigung im Folgetick. |
| `damage_factor` | `0.5` | 0,05–2 mal bestätigter Basisschaden des Ursprungsevents. |
| `max_damage` | `10` | 0,5–1000 Lebenspunkte vor erneuter Rüstung. |
| `range` | `4.5` | Entfernung der Entity-Positionen, 1–8 Blöcke. |
| `cooldown` | `0` | Sekunden/Zeitangabe; persistent und erst nach Gesundheitsverlust des Zusatztreffers. |
| `targets.pvp` | `false` | Opt-in plus reguläre Welt-/Team-/Schutzrechte. |
| `targets.exclude_bosses` | `true` | Gemeinsamer Bossfilter; gezähmte Tiere bleiben ausgeschlossen. |
| `targets.allow`, `targets.deny` | `[]` | Gemeinsame Entity-Typfilter. |
| `worlds`, `requires`, `conditions.sets` | keine | Vorhandene Voraussetzungen. `uses` ist nicht unterstützt. |

## Berechnung und Ausführung

Grundlage ist `EntityDamageEvent.getDamage()` des bestätigten Ursprungstreffers nach dessen Listener-Durchlauf, vor Rüstung/Resistenz/Absorption. Zusatzbetrag = `min(max_damage, basis * damage_factor)`. Es wird kein bereits durch Rüstung reduzierter Endschaden erneut multipliziert. Beispiel: Basis 8, Faktor 0,5 und Deckel 3 ergeben einen neuen normalen Spielerschaden von 3; die dann aktuelle Rüstung und alle Schadenslistener wirken erneut. Fremde Plugins können diesen regulären Ereignisbetrag nachträglich verändern.

Die ursprünglichen physischen Iteminstanzen werden festgehalten. Direkt vor Ausführung müssen Spieler, Ziel, Welt, Ausrüstung, Slot, Job/Set, Reichweite und Schutz erneut passen. Identische Fähigkeiten mehrerer Ausrüstungsteile werden nur einmal gewürfelt/geplant; mindestens eine ursprüngliche Quelle muss noch gültig sein. Während ein Auftrag derselben ID aussteht, wird kein weiterer geplant. Verschiedene IDs sind eigenständige Fähigkeiten.

Die Standardverzögerung liegt außerhalb der üblichen halben Vanilla-Unverwundbarkeitszeit. Hat ein neuer Treffer die Frames verlängert, wartet der Auftrag höchstens weitere 20 Serverticks; dann verfällt er. Frames werden niemals zurückgesetzt. Ein abgesagter/abgewehrter Zusatztreffer startet keinen Erfolgscooldown.

Die gemeinsame Reaktionsmarkierung unterdrückt erneute Doppelschläge, Blutungen, Lebensraub, Combos, Vergeltung und Addon-OnHit/EventTrigger-Folgen. Reguläre Schadensereignisse und defensive Schadensreduktionen bleiben aktiv.

## Lebenszyklus und Beispiel

Logout, Tod, Weltwechsel oder Entfernung von Spieler/Ziel verwerfen offene Aufträge. Reload/Disable verwirft ebenfalls; bereits gestartete Cooldowns bleiben persistent. Keine Zielsuche, kein Chunkladen, keine nachgeholten Treffer.

Vollständiges Item: [DOUBLE_STRIKE_CONFIG_EXAMPLE.yml](../../src/main/resources/examples/DOUBLE_STRIKE_CONFIG_EXAMPLE.yml). Prüfbericht: [combat_fluid_infinite_verification.md](combat_fluid_infinite_verification.md).
