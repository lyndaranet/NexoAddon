# Reactive Effect (`reactive_effect`)

Wendet nach **bestätigtem Gesundheitsverlust** des ausgerüsteten Spielers einen konfigurierten Trankeffekt auf den verantwortlichen Angreifer an. Beispiel: Der **Frostpanzer** belegt einen gültigen Angreifer drei Sekunden mit Langsamkeit I und hat zehn Sekunden Cooldown.

```yaml
frostpanzer:
  itemname: "<aqua>Frostpanzer"
  material: DIAMOND_CHESTPLATE
  Mechanics:
    reactive_effect:
      id: frostpanzer
      slot: armor_chest
      effect:
        type: SLOWNESS
        amplifier: 0
        duration: 3
      chance: 1.0
      cooldown: 10s
      targets:
        pvp: false
        exclude_bosses: true
        allow: []
        deny: []
```

Vollständige Beispieldatei: [`REACTIVE_EFFECT_CONFIG_EXAMPLE.yml`](../../src/main/resources/examples/REACTIVE_EFFECT_CONFIG_EXAMPLE.yml).

## Konfiguration

| Feld | Bedeutung |
|---|---|
| `id` | Erforderliche, nicht leere Fähigkeits-ID. Gemeinsame ID bedeutet gemeinsame Trefferentdopplung und gemeinsamen Spieler-Cooldown. |
| `slot` | Standard `armor_chest`; außerdem `mainhand`, `offhand`, `any`, `armor_head`, `armor_legs`, `armor_feet`. Wie bei anderen Ausrüstungsmechaniken bedeutet `any` beide Hände. |
| `effect.type` | Erforderlicher bekannter Trankeffekttyp, z. B. `SLOWNESS`. |
| `effect.amplifier` | Ganzzahl 0–255, Standard 0. `0` entspricht Stufe I. |
| `effect.duration` | Positive ganze Sekunden, Standard 1; maximal `Integer.MAX_VALUE / 20`. |
| `chance` | Auslösechance 0–1, Standard 1. Genau ein Versuch je Treffer und ID. |
| `cooldown` | Nicht negative Sekunden oder vorhandenes Zeitformat wie `10s`, `2min`; Standard 0. Wie bestehende Cooldowns auf ganze Sekunden gerundet. |
| `targets.pvp` | Standard `false`; Spieler nur bei explizitem `true` und erlaubtem PvP. |
| `targets.exclude_bosses` | Standard `true`: Vanilla-Wither und Enderdrache ausschließen. Rift-Berechtigungen gelten unabhängig davon. |
| `targets.allow` | Optionale Liste lebender Bukkit-Entitätstypen; leer erlaubt alle sonst gültigen Typen. |
| `targets.deny` | Optionale Ausschlussliste; hat Vorrang vor `allow`. |
| `worlds.allow`, `worlds.deny`, `requires` | Bestehende Welt-/Job-Voraussetzungen. |
| `conditions.sets` | Bestehende Setprüfung mit `set`, `min_parts`, `slots` und optionalen Item-Vorgaben; siehe [Ausrüstungssetbedingungen](passive_effect.md). |

Unbekannte Felder, ungültige Typen/Zahlen oder widersprüchliche Definitionen derselben Fähigkeits-ID werden mit Warnung verworfen. Für dieselbe ID müssen Effekt, Chance, Cooldown und Zielfilter identisch sein; Slot und Voraussetzungen dürfen je Quellitem variieren. `uses` wird hier nicht unterstützt.

## Auslösung und Lebenszyklus

- Nahkampf (`ENTITY_ATTACK`, `ENTITY_SWEEP_ATTACK`) verwendet die lebende Schadensquelle. Projektile verwenden den beim Treffer ermittelten lebenden Schützen; das Projektil darf anschließend verschwinden. Spender, fehlende Schützen, Selbsttreffer, Umweltschaden und andere/unbekannte Ursachen (einschließlich Dornen) lösen nichts aus.
- Prüfung nach dem gesamten nativen Schadenspfad: endgültiges Ereignis nicht abgebrochen, positiver endlicher Restschaden **und** beobachteter Gesundheitsverlust. Vollständig geblockte/absorbierte Treffer und Ereignisse ohne tatsächliche Anwendung lösen nichts aus. Teilabsorption ist erlaubt, wenn Gesundheit sinkt. Gestorbene Träger führen keine Reaktion aus.
- Gesundheitsgrenzen werden vor weiteren Schadens-/Heilereignissen und beim Folgetick erfasst. Das nutzt dieselbe Bestätigungsregel und `DamageGuardListener.beforeReactions` wie die bestehenden Schadensreaktionen. Direkte `setHealth`-Manipulationen fremder Plugins ohne Ereignis zwischen diesen Beobachtungen lassen sich keiner Quelle sicher zuordnen.
- Vor der Wirkung werden ursprüngliches Item/Slot, aktuelle Definition, Welt/Job/Set und Ziel erneut geprüft. Ein gültiges zweites, bereits beim Treffer getragenes Quellitem derselben ID kann einspringen. Nachträglich angelegte Ersatzitems können den Treffer nicht übernehmen.
- Mehrere Teile derselben ID ergeben nur einen Versuch je Treffer. Die gemeinsame Reaktionssperre in `TriggerEvents` verhindert spieler- und listenerübergreifend, dass synchrone Folgeaktionen von `reactive_effect`, `event_trigger.on_damage`, `low_health_trigger` oder `charged_ability` weitere Schadensreaktionen dieser Mechanics einreihen. Effekt-Ticks ohne auflösbaren Nahkampf-/Projektilangreifer sind ebenfalls ausgeschlossen. Fremde Plugins, die zeitversetzt neue, als normale Angriffe ausgewiesene Treffer erzeugen, besitzen keine weiterverfolgbare Herkunft; solche Integrationen brauchen einen eigenen Herkunftsvertrag.
- Cooldown startet ausschließlich bei tatsächlich akzeptierter nativer Wirkung, auch wenn ein synchroner Effekt-Listener danach das Item ablegt. Abgelehnte, immune oder unverändert gebliebene Effekte verbrauchen keinen Cooldown. Verkürzte, tatsächlich angewendete Effekte zählen als Erfolg.
- Absolute Fristen liegen unter `nexoaddon:reactive_effect_cooldown/<ID-Hash>` im Spieler-PDC und überstehen Ausrüstungswechsel, Reconnect, Reload und Listenerersatz. Eine neue Fähigkeits-ID hat einen eigenen Cooldown. Beim Quit, Tod, Reload oder Disable werden ausstehende Anwendungen verworfen; Fristen bleiben erhalten. Wie andere Spieler-PDC-Daten werden sie mit den Spielerdaten gespeichert, ohne zusätzliche Crash-Durability-Zusage.

## Ziele, Schutz und Integrationsgrenzen

`CombatTargets` bündelt die Zielfilter; gezähmte Tiere sind immer ausgeschlossen. Tote, entfernte, unverwundbare und nicht mehr in derselben Welt befindliche Ziele sind ungültig. Auf Folia werden Ziele außerhalb der aktuellen Region verworfen, bevor deren veränderlicher Zustand gelesen oder ein Effekt angewendet wird; entfernte Projektilschützen können deshalb keine Reaktion erhalten.

`TargetEffectAccess` prüft Angriffsrechte auch für negative Effekte ohne Schadensereignis:

- PvP benötigt zusätzlich Welt-PvP und die Friendly-Fire-Regel der Ziel-Spieler-Scoreboardgruppe. Creative-/Spectator-Ziele sind ausgeschlossen.
- PlotSquared: native `BukkitEntityUtil.entityDamage`-Prüfung für das konkrete Ziel.
- WorldGuard: `PVP` an Träger- und Zielposition bei Spielerzielen; für andere lebende Ziele konservative `testBuild(..., DAMAGE_ANIMALS)`-Prüfung an beiden Positionen, mit nativem Bypass. Dadurch können reine Kampffreigaben ohne entsprechende Baurechte für Mobziele nicht ausreichen.
- MysticRifts: vorhandener Lauf-/Teilnehmervertrag (`getRunCache`, `getRift`, `hasPlayer`, `isBoss`) aus `MobPullAccess`. Rift-Bosse und fehlende Teilnahme werden immer abgewiesen. Bei fehlender Integration wird kein Rift-Bossstatus behauptet. Für MythicMobs existiert hier kein allgemeiner Bossvertrag; Namen, Metadaten und der Warden werden nicht pauschal zu Bossen erklärt. Solche Typen lassen sich explizit über `deny` ausschließen.
- Nicht unterstützte registrierte ProtectionLib-Anbieter, fehlende bekannte Adapter, deaktivierte Integrationen und Abfragefehler verweigern die Wirkung. Die Block-/Item-Abfragen dieser Anbieter belegen keine Entitätsrechte. Andere PvP-/Schutzplugins mit ausschließlich Schadens-Listenern können einen nicht schädigenden Trankeffekt nicht automatisch prüfen; dafür ist ein expliziter Adapter erforderlich. Es wird kein künstlicher Nullschaden erzeugt.

Die Anwendung läuft über die bestehende `PotionApplications`-Verwaltung und echte `EntityPotionEffectEvent`s. Native Effektimmunität und `effect_resistance` des Ziels bleiben wirksam, einschließlich verkürzter Dauer und abgebrochener Ersatzanwendung. Die positiven Aktionen von `charged_ability`/`low_health_trigger` bleiben auf vorteilhafte Effekte beschränkt; negative Effekte werden ausschließlich im gerichteten Pfad zusätzlich zugelassen. Bestehende Effekte werden gemäß Vanilla zusammengeführt, nicht pauschal entfernt oder überschrieben.

## Prüfung

JUnit: `ReactiveEffectTest`, `TargetEffectAccessTest` sowie Regressionstests für Schadensbestätigung und Effektresistenzen. Die optionale [`Prepare-PaperReactiveEffectProbe.ps1`](../../scripts/Prepare-PaperReactiveEffectProbe.ps1) baut eine isolierte Probe mit vorhandener akzeptierter EULA und einem explizit angegebenen Paper-JAR. Sie prüft echte native Schadens-, Projektil-, Absorptions-, Effekt- und Resistenzpfade mit synthetischen Spielern und manuellen Folgeticks; das Schutzresultat wird dort injiziert.

Auf dem Zielserver zusätzlich prüfen: echte Schildausrichtung/Blocken, Nexo-Itemreload und Job-/Set-Konfiguration, echte Client-Reconnects/Neustarts mit Spielerdatenspeicherung, PlotSquared-/WorldGuard-Regionsgrenzen und Bypässe, MysticRifts-Läufe sowie Folia-Regionswechsel und alle weiteren installierten Schutzplugins.

Ausgeführte Prüfungen und genaue Grenzen: [Prüfbericht vom 22.11.2026](../verification/reactive_effect-2026-11-22.md).
