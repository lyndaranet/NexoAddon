# Retaliation Pulse (`retaliation_pulse`)

Löst nach **bestätigtem Gesundheitsverlust** des überlebenden Trägers eine Welle um den Träger aus, die konfigurierte **negative Trankeffekte** an nahe, feindliche Ziele verteilt. Beispiel: Die **Frostwelle** belegt bis zu fünf feindliche Mobs im Umkreis von drei Blöcken drei Sekunden mit Langsamkeit I und hat 15 Sekunden Cooldown.

```yaml
frostwelle:
  itemname: "<aqua>Frostwelle"
  material: DIAMOND_CHESTPLATE
  Mechanics:
    retaliation_pulse:
      id: frostwelle
      slot: armor_chest
      radius: 3
      max_targets: 5
      chance: 1.0
      cooldown: 15s
      causes: [ENTITY_ATTACK, ENTITY_SWEEP_ATTACK, PROJECTILE]
      line_of_sight: true
      effects:
        - type: SLOWNESS
          amplifier: 0
          duration: 3
      targets:
        hostile_only: true
        pvp: false
        exclude_bosses: true
```

Vollständige Beispieldatei: [`RETALIATION_PULSE_CONFIG_EXAMPLE.yml`](../../src/main/resources/examples/RETALIATION_PULSE_CONFIG_EXAMPLE.yml). Neue, eigenständige Mechanic: bestehende Items und Konfigurationen ohne `retaliation_pulse` verhalten sich unverändert.

## Konfiguration

| Feld | Bedeutung |
|---|---|
| `id` | Erforderliche, nicht leere Fähigkeits-ID. Gemeinsame ID = gemeinsame Trefferentdopplung, gemeinsamer Zufallswurf und gemeinsamer Spieler-Cooldown. |
| `slot` | Standard `armor_chest`; außerdem `mainhand`, `offhand`, `any`, `armor_head`, `armor_legs`, `armor_feet`. |
| `radius` | Kugelradius um den Träger in Blöcken, 0,5–16, Standard 3. |
| `max_targets` | Ganze Zahl 1–64, Standard 5. |
| `chance` | 0–1, Standard 1. Genau ein Wurf je Treffer und ID (nicht je Ziel). |
| `cooldown` | Sekunden oder Zeitformat wie `15s`, `2min`; Standard 0. |
| `causes` | Liste von Bukkit-`DamageCause`-Namen; Standard `ENTITY_ATTACK`, `ENTITY_SWEEP_ATTACK`, `PROJECTILE`. Leer oder unbekannt ist ein Fehler. Anders als `reactive_effect` ist kein Angreifer nötig (z. B. `FALL`, `FIRE`). |
| `line_of_sight` | Standard `true`: nur Ziele mit Sichtkontakt (`Player#hasLineOfSight`). |
| `effects` | Nicht leere Liste aus `type`, `amplifier` (0–255, Standard 0), `duration` (ganze Sekunden, Standard 1). Nur Effekte der Kategorie `HARMFUL`; nützliche oder neutrale Effekte werden abgelehnt. |
| `targets.hostile_only` | Standard `true`: nur Mobs, die Paper als `Enemy` führt. `false` hebt das auf (z. B. Dorfbewohner). Rüstungsständer sind immer ausgeschlossen. |
| `targets.pvp` | Standard `false`; Spieler nur bei `true`, dann auch bei `hostile_only: true`. Zusätzlich gelten Welt-PvP und Friendly-Fire des Ziels. |
| `targets.exclude_bosses` | Standard `true`: Vanilla-Wither und Enderdrache. Rift-Bosse bleiben unabhängig davon ausgeschlossen. |
| `targets.allow` / `targets.deny` | Entitätstypen; `deny` hat Vorrang, leeres `allow` erlaubt alle sonst gültigen. |
| `worlds.allow`, `worlds.deny`, `requires`, `conditions.sets` | Bestehende Welt-/Job-/Setvoraussetzungen. `uses` wird nicht unterstützt. |

Unbekannte Felder, falsche Typen/Bereiche und widersprüchliche Definitionen derselben ID (Effekte, Radius, Limit, Chance, Cooldown, Ursachen, Sichtkontakt, Zielfilter) verwerfen die Mechanic mit Warnung. Slot und Voraussetzungen dürfen je Quellitem variieren.

## Ablauf

1. **Bestätigung:** Prüfung nach dem gesamten nativen Schadenspfad (wie `reactive_effect`): Ereignis nicht abgebrochen, positiver Restschaden **und** beobachteter Gesundheitsverlust, ausgewertet vor weiteren Schadens-/Heilereignissen und im Folgetick. Abgebrochene, vollständig geblockte oder absorbierte Treffer zählen nicht, Teilabsorption mit Gesundheitsverlust schon. Gestorbene oder ausgeloggte Träger lösen nichts aus.
2. **Quelle:** Ausrüstung, Slot, Bedingungen und Set werden beim Treffer erfasst und **unmittelbar vor Ausführung sowie vor jedem Ziel** erneut geprüft. Mehrere Teile derselben ID ergeben pro Treffer höchstens eine Welle und einen Zufallswurf.
3. **Zielauswahl:** Kandidaten sind bereits geladene Entitäten innerhalb der Kugel; es werden keine Chunks nachgeladen. Reihenfolge: Entfernung², bei Gleichstand die Entitäts-UUID (deterministisch). Je Ziel nacheinander: Regionseigentum, Zielfilter, Sichtkontakt, Schutzprüfung, erneute Quellprüfung.
4. **Zielbegrenzung:** `max_targets` zählt Ziele, die Filter, Sichtkontakt und Schutz bestanden und bei denen Effekte versucht wurden. Verweigerte oder verdeckte Ziele verbrauchen keinen Platz; immune Ziele schon. Je Welle werden höchstens die 64 nächsten Kandidaten geprüft, damit Schutzabfragen in Mobfarmen begrenzt bleiben.
5. **Wirkung:** Über die bestehende `PotionApplications`-Verwaltung mit echten `EntityPotionEffectEvent`s. Native Immunität und `effect_resistance` des Ziels bleiben wirksam (inkl. verkürzter Dauer); Vanilla-Zusammenführung bestehender Effekte.
6. **Cooldown:** Startet erst, wenn **mindestens ein Ziel tatsächlich einen Effekt erhält**, und zwar sofort beim ersten Erfolg (auch wenn ein synchroner Callback danach das Item ablegt). Ohne Treffer, bei Schutzverweigerung oder Immunität aller Ziele entsteht kein Cooldown.

## Schutz vor Mehrfach- und Schleifenauslösung

- Die Welle läuft innerhalb der gemeinsamen Reaktionssperre `TriggerEvents.reaction`. Schadensereignisse, die synchron aus der Welle entstehen (auch über andere Mechaniken oder Spieler), werden von `retaliation_pulse`, `reactive_effect`, `event_trigger.on_damage`, `low_health_trigger`, `charged_ability` ignoriert. Reflektierte Pfeile sind ausgenommen.
- Pro Spieler läuft höchstens eine Verarbeitung; ein erneuter Abschluss während der Welle wird verworfen. Mehrere Treffer im selben Tick: jeder Treffer wird mit seiner eigenen Gesundheitsgrenze geprüft; mit `cooldown > 0` entsteht nur eine Welle, mit `cooldown: 0` je bestätigtem Treffer eine.
- Absolute Fristen liegen unter `nexoaddon:retaliation_pulse_cooldown/<ID-Hash>` im Spieler-PDC und überstehen Ausrüstungswechsel, Reconnect, Reload und Listenerersatz. Bei Quit, Tod, Reload oder Disable werden ausstehende Wellen verworfen, Fristen bleiben. Wie bei anderen Spieler-PDC-Daten gibt es keine zusätzliche Crash-Durability-Zusage.

## Schutz und Grenzen

`TargetEffectAccess.mayAffect` prüft jedes Ziel einzeln (Welt-PvP, Friendly-Fire, PlotSquared-Entitätsentscheidung, WorldGuard an Träger- und Zielposition, MysticRifts-Teilnahme/Boss). Nicht unterstützte, deaktivierte oder fehlerhafte Schutzanbieter verweigern die Wirkung. Weitere PvP-/Schutzplugins, die nur Schadens-Listener besitzen, können einen nicht schädigenden Trankeffekt nicht prüfen; dafür wäre ein expliziter Adapter nötig.

**Bossfilter:** Es gibt nur zwei tatsächlich verfügbare Erkennungen: Vanilla-Wither/Enderdrache (`exclude_bosses`) und der MysticRifts-Vertrag. Für MythicMobs oder andere Boss-Plugins existiert hier keine Erkennung; Namen oder Metadaten werden nicht geraten. Solche Typen über `deny` ausschließen.

Auf Folia werden Ziele außerhalb der aktuellen Region vor dem Lesen ihres Zustands verworfen; reale Regionswechsel wurden nicht getestet (Zielplattform ist Paper). Version 1 verteilt ausschließlich Trankeffekte; Schaden, Rückstoß und Partikel sind nicht Teil der Mechanic.

## Prüfung

JUnit: `RetaliationPulseTest` (Bestätigung, Ursachen, gemischte Zielgruppen, Sichtkontakt, Zielbegrenzung und Gleichstände, Schutzverweigerung, Effektimmunität, mehrere Treffer im selben Tick, Rekursion, Reentranz, Lebenszyklus, Konfiguration, Beispieldatei). Native Paper-Probe: [`Prepare-PaperRetaliationPulseProbe.ps1`](../../scripts/Prepare-PaperRetaliationPulseProbe.ps1). Ergebnisse und offene Zielservertests: [Prüfbericht](../verification/retaliation_pulse-2026-11-23.md).
