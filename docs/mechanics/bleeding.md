# Bleeding

`Mechanics.bleeding` erzeugt nach einem bestätigten Nahkampftreffer eine Blutung. `ConfirmedMeleeHits` wartet den vollständigen Schadensablauf ab: abgesagte Treffer, null Schaden und reine Absorptionsverluste lösen nichts aus. Direkte Treffer und Nahkampf-Sweeps sind zulässig; Projektile nicht.

## Konfiguration

| Key | Standard | Bedeutung |
|---|---|---|
| `id` | Pflicht | Fähigkeits-ID; identische IDs auf mehreren Items werden dedupliziert. Widersprüchliche Definitionen werden nicht geladen. |
| `slot` | `mainhand` | Gemeinsame Slotprüfung, z. B. `offhand`, `armor_head`, `armor_chest`, `armor_legs`, `armor_feet`, `any` (beide Hände). |
| `chance` | `1` | Wahrscheinlichkeit 0–1; ein Wurf je ID und bestätigtem Treffer. |
| `duration` | `5` | 1–600 Sekunden, auch z. B. `6s`. |
| `interval_ticks` | `20` | 10–200 Serverticks; höchstens so lang wie die Dauer. |
| `damage` | `1` | 0,1–20 Lebenspunkte je Takt, vor Reduktionen des Schadenstyps. |
| `max_total_damage` | `1000` | Obergrenze je laufendem Zustand (mindestens `damage`, höchstens 1000); effektiv zusätzlich durch `damage * floor(duration * 20 / interval_ticks)` begrenzt. |
| `cooldown` | `0` | Sekunden/Zeitangabe; persistent pro Spieler und ID, beginnt bei Anwendung/Auffrischung. |
| `targets.pvp` | `false` | Spieler benötigen zusätzlich Welt-PvP, Team- und Schutzfreigabe. |
| `targets.exclude_bosses` | `true` | Wither und Enderdrache ausschließen. Rift-Freigabe bleibt zusätzlich nötig. |
| `targets.allow`, `targets.deny` | `[]` | Entity-Typen; deny hat Vorrang. Gezähmte Tiere bleiben ausgeschlossen. |
| `worlds`, `requires`, `conditions.sets` | keine | Vorhandene Welt-, Job- und Ausrüstungsset-Prüfungen. `uses` ist hier nicht unterstützt. |

## Auffrischung, mehrere Angreifer und Schaden

Genau ein Zustand je Ziel/ID. Ein erneuter gültiger Treffer setzt ausschließlich die Restlaufzeit zurück. Er setzt weder Takt noch Restbudget zurück. Der erste Angreifer behält Zuordnung und Verantwortung, auch wenn jemand anderes auffrischt. Nach Budgetende oder Ablauf kann ein späterer Treffer einen neuen Zustand beginnen. Verschiedene IDs dürfen nebeneinander wirken, hart begrenzt auf vier pro Ziel und 512 beobachtete Ziele. Beispiel: 6 Sekunden, Intervall 20, Schaden 1 und Gesamtdeckel 4 ergeben höchstens vier tatsächlich wirkende Lebenspunkte je Zustand, auch bei vielen Angreifern/Auffrischungen.

Jeder Takt verwendet reguläres `LivingEntity.damage` mit `DamageType.MAGIC` und verursachendem Spieler. Vanilla-Magieschaden umgeht gewöhnliche Rüstung; Resistenz, passende Verzauberungen, Absorption, Unverwundbarkeit und Schadensereignisse gelten regulär. Keine Frames werden zurückgesetzt. Der eingereichte Betrag ist auf das verbleibende Budget begrenzt, bestätigter Gesundheitsverlust wird davon abgezogen. Andere Plugins können reguläre Schadensbeträge verändern; ein durch sie vergrößerter einzelner Treffer kann diesen Eingangsdeckel überschreiten. Abgesagter Schaden kostet kein Budget, die Laufzeit vergeht trotzdem.

Vor jedem Schaden werden Besitzer, Welt, Ziel-/Haustier-/Bossfilter und `TargetEffectAccess` erneut geprüft. Schutzentzug beendet den Zustand. Ausrüstung/Set/Job werden bei Anwendung und bestätigter Auffrischung geprüft; eine schon angewandte Blutung benötigt keine dauerhaft gezogene Waffe. Die gemeinsame Reaktionsmarkierung verhindert Blutung, Double Strike, Lebensraub, Combo, Vergeltung und weitere Addon-Kampfreaktionen aus diesen Takten.

## Lebenszyklus und Beispiel

Tod, Entity-Entfernung/Chunk-Unload, Logout oder Weltwechsel des Besitzers/Ziels entfernen die Zustände. Reload/Disable verwirft alle Blutungen; Cooldowns bleiben persistent. Kein Chunk wird geladen. Es gibt pro Scheduler-Aufruf höchstens einen Schadenstakt, keine nachgeholten Salven nach Lag/Pausen. Laufzeit zählt Serverticks.

Vollständiges Item: [BLEEDING_CONFIG_EXAMPLE.yml](../../src/main/resources/examples/BLEEDING_CONFIG_EXAMPLE.yml). Prüfungen und verbleibende Integrationstests: [combat_fluid_infinite_verification.md](combat_fluid_infinite_verification.md).
