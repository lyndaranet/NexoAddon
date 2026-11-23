# LifeSteal (`lifesteal`)

Lebensraub heilt den Besitzer einer Nexo-Waffe aus tatsächlich und eindeutig zugeordnetem Gesundheitsverlust des getroffenen Ziels. Zielplattform ist Paper; auf Folia wird diese überarbeitete Mechanik mit Warnung deaktiviert.

## Unverändertes Altverhalten und YAML-Kompatibilität

**Bestehende Itemdateien benötigen keine Änderungen und werden nicht umgeschrieben.** Der Mechanic-Key bleibt `Mechanics.lifesteal`. Aktivierung weiterhin über das vorhandene Feld `percentage`; ein Abschnitt ohne dieses Feld aktiviert beim Itemloader keine Mechanik.

| Bisheriges Feld | Unveränderte Bedeutung |
|---|---|
| `percentage` | Prozent, `10.0` bedeutet 10 %. Loader-Fallback 10.0; auch Werte über 100 bleiben Prozente. |
| `min_heal` | Lebenspunkte, Standard 0.0; nur positive Werte aktivieren die Mindestheilung. |
| `max_heal` | Lebenspunkte, Standard 0.0; nur positive Werte aktivieren eine Obergrenze. 0 und negative Werte bleiben ohne Obergrenze. |
| `affect_undead` | Standard `false`; unveränderte historische Liste: Zombie, Zombie Villager, Husk, Drowned, Skeleton, Stray, Wither Skeleton, Phantom, Wither, Zoglin und Zombified Piglin. |

Die bisherige `ConfigurationSection.getDouble`-/`getBoolean`-Interpretation der vier Felder bleibt bestehen. Beispielsweise ist eine zitierte Zahl kein neuer alternativer Zahlentyp; das Verhalten entspricht weiterhin dem bisherigen Bukkit-Loader. Die historische Untotenliste wird nicht nebenbei erweitert.

Ohne neue Optionen zählt ausschließlich die Haupthand bei regulären Nahkampf- und Sweep-Treffern. Projektile bleiben aus, Chance ist 100 %, Cooldown ist 0. Es werden keine zusätzlichen PvP-, Haustier-, Boss-, Typ-, Slot- oder Setbeschränkungen eingeschaltet. Regulär erlaubtes PvP und Treffer gegen Haustiere bleiben ohne expliziten Filter möglich; bestehende Schutzrechte und abgesagte Schadensereignisse bleiben maßgeblich.

Die alten Beispielitems in [`LIFESTEAL_CONFIG_EXAMPLE.yml`](../../src/main/resources/examples/LIFESTEAL_CONFIG_EXAMPLE.yml) bleiben bytegenau unverändert. Eine Kopie dient als Regressionstest. Auch der bisherige Java-Konstruktor mit vier Werten und der öffentliche verschachtelte Listenername bleiben verwendbar; der Pluginstart registriert genau einen verwalteten Listener.

## Gezielte Fehlerkorrekturen

- Grundlage ist bestätigter Gesundheitsverlust statt vorhergesagtem `getFinalDamage()` allein. Absorption und Overkill liefern keine zusätzliche Heilbasis. Bei null Verlust entsteht keine Heilung, auch nicht mit `min_heal > 0`.
- Jeder beobachtete Verlustabschnitt wird genau einem abgeschlossenen Schadensereignis zugeordnet und zusätzlich auf dessen finalen Schaden begrenzt. Mehrere Treffer, fremde Treffer und Heilung zwischen Treffern teilen sich keinen bereits verbrauchten Verlust. Verschachtelte Ereignisse werden an Beginn und Ende der Dispatch-Phasen beobachtet. Nicht eindeutig beobachtbare Anteile werden konservativ verworfen.
- Die Berechnung lautet bei positivem zugeordnetem Verlust `L`: zuerst `L * percentage / 100`, danach bei positivem `min_heal` mindestens `min(min_heal, L)`, anschließend bei positivem `max_heal` höchstens `max_heal`. Die Prozentheilung selbst wird nicht pauschal auf `L` begrenzt, damit historische Prozentsätze über 100 funktionieren. Nicht positive oder nicht endliche Ergebnisse heilen nicht und senken auch keine Gesundheit.
- Heilung erfolgt nach Schadensbestätigung, gewöhnlich im folgenden Servertick. Auch tödliche Treffer zählen mit ihrem tatsächlichen Restleben. Ein beim Treffer berechtigtes Item wird festgehalten; späterer Waffenwechsel oder natürlicher Waffenbruch lenkt die bereits verdiente Nahkampfheilung nicht auf ein Ersatzitem um und löscht sie auch nicht. Reload, Tod oder Logout des Besitzers verwerfen offene Ansprüche.
- `RecoveryHealing` erzeugt ein reguläres `EntityRegainHealthEvent` mit Grund `CUSTOM`. Abbruch, Nullbetrag, Erhöhung und Verringerung werden respektiert; die aktuelle Maximalgesundheit wird nach den Callbacks erneut gelesen. Eine konfigurierte positive `max_heal` begrenzt auch vom Heilungslistener erhöhte Beträge. Ohne diese Grenze können andere Plugins die Heilung erhöhen. Fremde Heilung innerhalb eines Callbacks zählt nicht als eigener Heilungserfolg.
- Bereits abgesagte/letztlich wirkungslose Treffer und volle Gesundheit gewähren keine Heilung. Ein Ereignis wird nur einmal verarbeitet; bei mehreren passenden Quellen gewinnt die feste Reihenfolge Haupt-, Nebenhand, Kopf, Brust, Beine, Füße. Keine Stapelung und keine zweite Chance durch weitere Kopien.
- `TriggerEvents`-Zusatzschaden und markierte reflektierte Projektile lösen keinen Lebensraub aus. Die Heilungsdispatches laufen selbst mit dieser Herkunftskennzeichnung; synchron daraus ausgelöster Zusatzschaden bildet keine neue Lebensraubkette. Direkter Selbstschaden und andere Schadensursachen wie Thorns sind keine regulären Nahkampftreffer.

Diese Korrekturen können bisherige Heilung verringern, etwa beim Töten eines fast toten Ziels oder bei vollständig absorbierten Treffern mit Mindestheilung. Es gibt keine automatische Migration; alte Prozent- und Grenzwerte bleiben erhalten. Plugins, die Heilung blockieren, können sie nun regulär unterbinden.

## Optionale Erweiterungen

| Neues Feld | Kompatibler Standard / Wirkung bei expliziter Konfiguration |
|---|---|
| `chance` | `1.0`; Wahrscheinlichkeit von 0 bis 1, eine Prüfung je berechtigtem Treffer. |
| `cooldown` | `0`; bestehendes Dauerformat, z. B. `2s`, intern ganze Sekunden. Start nur nach tatsächlich von Lifesteal gewährter positiver Heilung. |
| `melee` | `true`; schaltet Nahkampf einschließlich Sweep aus/an. |
| `projectiles` | `false`; nur mit `true` zählt ein beobachteter Abschuss. |
| `slot` | `mainhand`; vorhandene Ausrüstungsslots und `any` für beide Hände. |
| `conditions.sets` | Keine Bedingungen; gemeinsame Setprüfung nur bei expliziten Einträgen. |
| `worlds`, `requires` | Keine Einschränkung; vorhandene Welt-/Jobprüfungen bei expliziter Konfiguration. |
| `targets.pvp` | `true`; nur `false` schließt Spieler zusätzlich aus. |
| `targets.exclude_pets` | `false`; `true` schließt gezähmte `Tameable`-Tiere aus. |
| `targets.exclude_bosses` | `false`; `true` schließt Wither und Ender Dragon zusätzlich aus. |
| `targets.allow`, `targets.deny` | Leere Typfilter; bei Einträgen gelten die gemeinsamen Typregeln, deny hat Vorrang. |

Auch ein nur teilweise angegebener `targets`-Abschnitt behält für alle ausgelassenen Felder diese kompatiblen Lifesteal-Defaults. Die strengeren Standardwerte anderer Mechaniken werden nicht übernommen. Unbekannte alte Zusatzfelder werden weiterhin ignoriert; neue Optionen werden bei ihrer Konfiguration auf gültige Werte geprüft.

Ein positiver Cooldown ist ein gemeinsamer persistenter Spieler-Cooldown für Lifesteal. Er überlebt Ausrüstungswechsel, andere Item-IDs, Reconnect und Reload. Die Sperre wird am Treffer und vor Heilung geprüft; ein Treffer innerhalb des Cooldowns kann nicht bis zu dessen Ablauf in der Warteschlange warten. Mehrere Treffer im selben Tick werden vor der Heilung global nach Ereignisabschluss sortiert: Erst eine tatsächlich gewährte Heilung sperrt weitere Treffer. Ein abgebrochenes Heilungsereignis oder ein Fehlwurf startet keine Sperre.

Projektile benötigen `EntityShootBowEvent` oder Papers `PlayerLaunchProjectileEvent` mit dem tatsächlich benutzten Item. Das auslösende Item wird beim Abschuss an seine physische Quelle gebunden und muss bis zum Einschlag berechtigt bleiben; ein anderes Exemplar derselben Nexo-ID erbt die Zuordnung nicht. Nach dem berechtigten Treffer ist das bestätigte Heilungsrecht wie beim Nahkampf festgehalten. Ein nachträglich abgesagter Abschuss, geänderter Shooter, unbekannte Herkunft oder Reflexionsmarkierung wird verworfen. Quellen werden tickweise geprüft; Abschusszustände enden nach Entfernung, Quellenverlust, Logout/Reload oder spätestens 60 Sekunden. Rüstungsquellen können optional Nahkampftreffer gewähren, ersetzen aber nicht das tatsächlich benutzte Projektil-Abschussitem.

Zusätzlich zum finalen Schadensereignis wird der vorhandene `TargetEffectAccess`-Schutzadapter verwendet. Erlaubte Treffer auf ein noch lebendes Ziel werden vor Heilung erneut geprüft; ein bereits bestätigter tödlicher Treffer wird nicht durch eine neue Lebendigkeitsprüfung entwertet. Die tatsächlichen PlotSquared-/WorldGuard-/Rift-Verträge und unbekannte Schutzanbieter folgen dem gemeinsamen Adapter. Lifesteal erteilt selbst keine Angriffsrechte.

## Beispiel: 10 %, höchstens zwei Lebenspunkte, zwei Sekunden

Neue Datei: [`LIFESTEAL_COOLDOWN_CONFIG_EXAMPLE.yml`](../../src/main/resources/examples/LIFESTEAL_COOLDOWN_CONFIG_EXAMPLE.yml). Die Zielbeschränkungen sind dort bewusst ausdrücklich gesetzt.

```yaml
blutklinge:
  material: DIAMOND_SWORD
  Mechanics:
    lifesteal:
      percentage: 10.0
      min_heal: 0.0
      max_heal: 2.0
      affect_undead: false
      cooldown: 2s
```

Ohne explizite Zieloptionen hat dieses kurze Beispiel dieselben Ziele wie bisher. Optional z. B. `targets: {pvp: false, exclude_pets: true}` hinzufügen.

Testergebnisse, Reproduktion und offene Integrationstests: [Prüfbericht](../verification/lifesteal-2026-11-22.md).
