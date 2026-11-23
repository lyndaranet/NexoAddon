# Projectile Reflect (`projectile_reflect`)

Das Spiegelschild pariert genau einen frontal anfliegenden Vanilla-Pfeil in einem kurzen Fenster und schickt ihn entlang seiner umgekehrten Flugrichtung zurück. Der Rückflug sucht kein Ziel und folgt weder dem Schützen noch dem Fadenkreuz.

Zielplattform ist **Paper** (Projektbasis 26.1.2). Der Listener verwendet Papers native Entitäten und den Hauptthread; diese Mechanik ist nicht für Folia freigegeben.

## Konfiguration

Vollständiges Nexo-Beispiel: [`PROJECTILE_REFLECT_CONFIG_EXAMPLE.yml`](../../src/main/resources/examples/PROJECTILE_REFLECT_CONFIG_EXAMPLE.yml).

```yaml
spiegelschild:
  itemname: "<aqua>Spiegelschild"
  material: SHIELD
  Mechanics:
    projectile_reflect:
      slot: offhand
      parry_window: 0.5
      reflections: 1
      angle: 60
      speed_multiplier: 1
      max_speed: 3
      projectiles: [ARROW, SPECTRAL_ARROW]
      cooldown: 5s
      targets:
        pvp: false
        exclude_bosses: true
```

| Feld | Standard / Bedeutung |
|---|---|
| `slot` | `offhand`; vorhandene Ausrüstungsslots einschließlich `any` und Rüstungsslots. Zusätzlich muss ein echtes Schild aktiv blocken. |
| `parry_window` | `0.5`; numerische Sekunden, 0,05–5. Beginn inklusive, Ende exklusive. |
| `reflections` | `1`; andere Werte werden in Version 1 abgewiesen. |
| `angle` | `60`; halber 3D-Frontkegel, 0–89,9°. Pfeilposition und umgekehrter Geschwindigkeitsvektor müssen darin liegen. |
| `speed_multiplier` | `1`; 0,01–10. Rückgeschwindigkeit = Minimum aus Eingangsgeschwindigkeit × Faktor und `max_speed`. |
| `max_speed` | `3`; 0,01–4 Blöcke/Tick. |
| `projectiles` | `[ARROW, SPECTRAL_ARROW]`; nichtleere Teilmenge, andere Typen sind Konfigurationsfehler. |
| `cooldown` | `5`; vorhandenes Sekunden-/Dauerformat, z. B. `5s`. Start ausschließlich nach erfolgreicher Reflexion. |
| `targets` | Gemeinsame `CombatTargets`: `pvp` standardmäßig aus, `exclude_bosses` an, optionale `allow`/`deny`-Listen. |
| `worlds`, `requires`, `conditions.sets`, `uses` | Vorhandene Welt-/Job-/Set-/Nutzungsregeln. Eine Nutzung wird nur bei erfolgreicher Reflexion abgezogen. |

Unbekannte Felder und ungültige Zahlen deaktivieren die Mechanik mit einer Warnung. Mehrere passende Ausrüstungsteile stapeln nicht: Die feste Reihenfolge Haupt-, Nebenhand, Kopf, Brust, Beine, Füße wählt eine Quelle. Ein gemeinsamer persistenter Spieler-Cooldown verhindert Umgehen durch Kopien, andere Item-IDs, Ablegen, Relog oder Reload.

## Blockbeginn und Fenster

Ein Rechtsklick öffnet kein Fenster. Erst der Übergang von `Player.isBlocking() == false` auf `true` nach der nativen Schildverzögerung öffnet es. Der Beobachter läuft jeden Tick und zusätzlich vor dem Pfeilkontakt. Die Zeitauflösung des beobachteten Beginns beträgt daher bis zu einen Servertick; die konfigurierte Laufzeit nutzt absolute Millisekunden. Clientlatenz verschiebt den vom Server wahrgenommenen Blockbeginn.

Dauerblocken öffnet oder verlängert kein Fenster, auch wenn währenddessen der Cooldown ausläuft. Nach einer erfolglosen Parade ist erneutes tatsächliches Blocken möglich; es entsteht kein Erfolgscooldown ohne Reflexion. Blockende, Quellen-/Schildwechsel, Ablegen, Inventaraktionen, Tod, Logout und Reload schließen das Fenster. Ausrüstungsbindung und Voraussetzungen werden während des Fensters und am Kontakt erneut geprüft. Reload gewährt einem bereits gehaltenen Schild kein neues Fenster.

## Projektilgrenze und Rückflug

Version 1 lässt nur normale und spektrale native Pfeile aus einem beobachteten `EntityShootBowEvent` mit Vanilla-Bogen/Armbrust und lebendem Schützen zu. Ein nachträglich abgesagter Abschuss wird verworfen. Tränke, Feuerbälle, Dreizacke, Schneebälle, getränkte Pfeile und andere Typen sind ausdrücklich ausgeschlossen. Unbekannt gespawnte Pfeile ohne beobachteten Abschuss, Custom-NMS-Unterklassen, Pfeile mit PDC, Scoreboard-Tags oder Custom-Itemdaten sowie Schüsse mit Custom-PDC am Bogen werden konservativ verworfen. Plugins dürfen Custom-Projektile nicht als vollständig unmarkierte Vanilla-Abschüsse tarnen: Ein solches Verhalten ist über Bukkit nicht unterscheidbar und kein unterstützter Integrationsvertrag.

Die Parade bricht den ursprünglichen `ProjectileHitEvent` ab und entfernt den Originalpfeil. Ein neuer Pfeil desselben Typs startet an dessen Position mit umgekehrter, begrenzter Geschwindigkeit. Alte Durchschuss-/Kollisionshistorien werden dadurch nicht übernommen. Erhalten bleiben Basisschaden, kritischer Zustand, Punch-Rückstoß, Durchschussstufe, Armbruststatus, Feuerdauer, Schwerkraft, Stummschaltung sowie Spektral-Leuchtdauer. Eine bereinigte Vanilla-Abschusswaffe trägt ausschließlich den Waffen-Grundtyp und Punch; Papers veraltete Rückstoß-/Armbrustsetter sind auf der Zielversion wirkungslos. Custom-PDC, Custom-Effekte und weitere Abschusswaffendaten werden nicht kopiert. Der resultierende native Schaden hängt weiterhin von Geschwindigkeit, kritischem Zufall, Rüstung und anderen zulässigen Schadensregeln ab; bei einer Geschwindigkeitsbegrenzung wird kein unveränderter Endschaden zugesichert.

Der Rückpfeil ist grundsätzlich `PickupStatus.DISALLOWED`, einschließlich Kreativspielern. Es gibt weder Inventargutschrift noch einen zusätzlichen Itemdrop. Original-UUID, ursprünglicher Schützen-UUID und Reflektor-UUID werden getrennt im PDC des Rückpfeils gespeichert. Der native Shooter und damit die spätere Schadensquelle ist der reflektierende Spieler. Die Markierung verhindert eine zweite Reflexion dauerhaft für dieses Projektil.

## Schutz und Lebenszyklus

Vor der Parade gelten die gemeinsamen Zielregeln und `TargetEffectAccess.mayAffect` gegenüber dem ursprünglichen Schützen. Diese Prüfung deckt Welt-PvP, Scoreboard-Freundbeschuss, Creative/Spectator, PlotSquared, WorldGuard und die vorhandene Rift-Autorisierung ab. Unbekannte registrierte Schutzanbieter und fehlerhafte Adapter werden verweigert. Unbekannte oder nicht lebende Schützen werden nicht reflektiert.

Beim späteren Kontakt werden die eingefrorenen Zielregeln und die aktuellen Schutz-/PvP-Rechte des Reflektors gegenüber dem tatsächlich getroffenen Ziel erneut geprüft. Zusätzlich laufen frühe und späte Schadensprüfungen. Eine verweigerte Kollision entfernt den Pfeil vor nativem Schaden, Feuer und Spektraleffekt. Normale Schutzplugin-Schadensereignisse bleiben wirksam. Tod, Logout oder Weltwechsel des Reflektors autorisieren keinen weiteren Rücktreffer.

Reflektierte Schadensereignisse sind als sekundär markiert: `hit_combo`, `charged_ability`, `reactive_effect`, `event_trigger.on_damage` und `low_health_trigger` lösen daraus keine zusätzlichen Aktionen aus. Reguläre Schutzmechaniken und die Kampferfassung für Erholungsunterbrechungen bleiben aktiv.

Aktive Rückpfeile werden nach Landung, Entfernung oder spätestens 30 Sekunden bereinigt; beim Chunk-Unload, Tod/Logout des Besitzers und Pluginende werden sie entfernt. Reload schließt Fenster und erhält sowohl Erfolgscooldowns als auch noch fliegende Pfeile samt Schutzprüfung. Beobachtete Abschüsse verfallen ebenfalls nach spätestens 30 Sekunden. Die V1 unterstützt deshalb keine länger fliegenden oder über Chunk-Unloads gespeicherten Rückpfeile.

Tests, Reproduktion und verbleibende echte Clienttests: [Prüfbericht](../verification/projectile_reflect-2026-11-22.md).
