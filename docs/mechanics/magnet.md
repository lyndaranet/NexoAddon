# Magnet

> Zieht lose herumliegende Items automatisch zum Spieler, solange sich ein Magnet-Item irgendwo im Inventar befindet.

| | |
|---|---|
| **Config-Key** | `Mechanics.magnet` |
| **Gilt für** | Item (beliebiger Inventarplatz – ein aktiver Magnet pro Spieler) |
| **Listener-Klasse** | `Magnet.MagnetListener` |
| **Toggle/Sneak-Verhalten** | Rechtsklick (Luft oder Block) mit dem Item in der Hand schaltet AN/AUS um; Status wird im Item (PersistentDataContainer) und in der Lore gespeichert. Ausnahme: Shift + Rechtsklick auf einem Item, das zusätzlich `item_storage` mit `open_trigger: shift_right_click` trägt, schaltet nicht um (das Lager öffnet sich) |

## Was macht sie?

Ein serverweiter Task läuft alle 2 Ticks über alle Onlinespieler und sucht in deren gesamtem Inventar nach dem ersten Item mit aktivierter Magnet-Mechanic. Ist einer aktiv, werden alle fallengelassenen Item-Entities im `radius` per gesetzter Velocity zum Spieler gezogen (ab einer Mindestdistanz von 0.5 Blöcken), optional begleitet von Partikeln pro gezogenem Item und einem Sound. Rechtsklick mit dem Item in der Hand schaltet den Aktiv-Status um und aktualisiert die passende Lore-Zeile (`active_lore`/`inactive_lore`). Optional lässt sich der Magnet über PlotSquared auf eigene/vertraute Plots beschränken oder umgekehrt nur außerhalb von Plots erlauben.

## Wann einsetzen?

- Sammel-Amulette/Ringe im Shop, die das Aufsammeln von Drops beschleunigen
- AFK-Farm-Items
- Serverbalance über `plot_only`/`wilderness_only`, um den Effekt auf bestimmte Bereiche zu begrenzen

## Konfiguration

> Schon ein leerer `Mechanics.magnet:`-Block aktiviert die Mechanic mit allen Defaults – es gibt keinen einzelnen Pflicht-Key.

| Key | Typ | Default | Beschreibung |
|---|---|---|---|
| `Mechanics.magnet.enabled` | `bool` | `true` | Schaltet die Mechanic für dieses Item grundsätzlich ein/aus |
| `Mechanics.magnet.radius` | `int` | `5` | Radius in Blöcken, in dem Items angezogen werden |
| `Mechanics.magnet.pull_speed` | `double` | `0.3` | Zuggeschwindigkeit, alle 2 Ticks angewendet |
| `Mechanics.magnet.particle.type` | `String` | `""` (deaktiviert) | Partikel-Typ, der an jedem gezogenen Item erscheint |
| `Mechanics.magnet.particle.amount` | `int` | `3` | Partikelanzahl pro Item pro Durchlauf |
| `Mechanics.magnet.sound.type` | `String` | `""` (deaktiviert) | Sound, der abgespielt wird, sobald mindestens ein Item gezogen wurde |
| `Mechanics.magnet.sound.volume` | `float` | `0.3` | Lautstärke |
| `Mechanics.magnet.sound.pitch` | `float` | `1.5` | Tonhöhe |
| `Mechanics.magnet.active_lore` | `String` | `"<green>Magnet: AN"` | Lore-Zeile im aktiven Zustand (MiniMessage) |
| `Mechanics.magnet.inactive_lore` | `String` | `"<red>Magnet: AUS"` | Lore-Zeile im inaktiven Zustand (MiniMessage) |
| `Mechanics.magnet.plot_only` | `bool` | `false` | Spieler und Drops müssen auf eigenen oder erlaubten Trusted-Plots liegen |
| `Mechanics.magnet.trusted_plots` | `bool` | `true` | Zusätzlich Plots zulassen, auf denen der Spieler Trusted ist, auch ohne `plot_only`; `false` beschränkt beanspruchte Plots auf den Owner |
| `Mechanics.magnet.wilderness_only` | `bool` | `false` | Magnet wirkt nur außerhalb von PlotSquared-Gebieten; Straßen und unbeanspruchte Plots sind ebenfalls gesperrt |
| `Mechanics.magnet.worlds.allow` | `String[]` | `[]` | Erlaubte Weltnamen oder explizite Gruppen wie `'@farmwelt'`; leer bedeutet keine Allowlist |
| `Mechanics.magnet.worlds.deny` | `String[]` | `[]` | Gesperrte Weltnamen oder Gruppen; Deny hat Vorrang |
| `Mechanics.magnet.collect` | `String` | `pull` | `pull`: Items fliegen heran, Vanilla nimmt auf (bisheriges Verhalten). `direct`: sofort ins Inventar. `storage`: in das erste passende [`item_storage`](item_storage.md)-Item. Ungültiger Wert lädt den Magneten nicht |
| `Mechanics.magnet.worlds.allow_everywhere` | `bool` | `false` | Ausdrückliche Ausnahme vom Owner-/Trusted-Schutz; Server-/Weltfilter bleiben wirksam |


## Drop-Filter (`drop_filter`, optional)

| Key | Beschreibung |
|---|---|
| `mode` | `allowlist` (nur gelistete Items) oder `denylist` (alle außer den gelisteten) |
| `items` | Liste aus Vanilla-Materialien (`STONE`, `mc:STONE`, `minecraft:stone`) und exakten Nexo-IDs (`nexo:<id>`) |

- Ohne `drop_filter` bleibt das Verhalten unverändert. Leere Allowlist lässt nichts durch, leere Denylist alles.
- Vanilla-Einträge prüfen den Materialtyp von Nicht-Nexo-Items (Name/Lore egal). Nexo-Items werden nur über ihre ID zugeordnet – ihr Trägermaterial zählt nicht (`PAPER` trifft kein Nexo-Item auf Papier-Basis).
- Nexo-Items müssen als `nexo:<id>` geschrieben werden; ein fehlerhafter Filter (fehlender/ungültiger `mode`, `items` keine Liste, unbekanntes Item) wird mit Item-ID, Config-Pfad und Grund geloggt und die **ganze Mechanic wird nicht geladen**.
- Magnet: Abgewiesene Items werden weder angezogen noch lösen sie Partikel/Sound aus; sie bleiben am Boden (normales Aufsammeln beim Drüberlaufen bleibt möglich).

## Beispiel

```yaml
magnet_ring:
  lore:
    - "<green>⚡ Magnet: <bold>AN</bold>"
  Mechanics:
    magnet:
      enabled: true
      radius: 8
      pull_speed: 0.4
      active_lore: "<green>⚡ Magnet: <bold>AN</bold>"
      inactive_lore: "<red>⚡ Magnet: <bold>AUS</bold>"
      particle:
        type: "END_ROD"
        amount: 2
      sound:
        type: "BLOCK_AMETHYST_BLOCK_HIT"
        volume: 0.2
        pitch: 2.0
      plot_only: false
      trusted_plots: true
      wilderness_only: false
      drop_filter:            # optional
        mode: allowlist
        items:
          - DIAMOND
          - nexo:ruby
```

## Hinweise & Besonderheiten

- Pro Spieler wird nur der erste eingeschaltete Magnet berücksichtigt, der in der aktuellen Welt und am aktuellen Standort erlaubt ist. Ein gesperrter Jade-Ring blockiert beispielsweise keinen erlaubten Glutpakt-Ring dahinter im Inventar. Mehrere Magnete stapeln sich nicht.
- Der Task läuft alle 2 Ticks über alle Onlinespieler; ein sehr großer `radius` auf vielen gleichzeitig aktiven Magneten kann Performance kosten.
- Ohne PlotSquared wirkt `plot_only` nie (kein Plot gefunden); `wilderness_only` wirkt dann überall. Ein installiertes, aber deaktiviertes oder fehlerhaftes PlotSquared sperrt den Magneten.
- Der Toggle-Status wird direkt im Item (PersistentDataContainer) gespeichert, gilt also pro Item-Stack, nicht global pro Spieler.
- **Plot-Schutz für Spieler, Drop und Zugstrecke:** Unabhängig von `plot_only` müssen Spielerposition, Item-/Orb-Position und jeder auf der direkten Zugstrecke durchquerte Block erlaubt sein. Auf beanspruchten Plots gelten Owner oder Trusted (standardmäßig `trusted_plots: true`, einschließlich PlotSquareds `trust *`). Ein Besucher ohne Zugriff oder ein Denied-Spieler darf dort nichts anziehen; auch von außen werden keine fremden Drops angezogen. Zusammengeführte Plots samt internen Straßen werden als ein Plot aufgelöst. Bei `server_name: citybuild` oder `citybuild-*` sind automatisch auch Straßen, unbeanspruchte Plots und Bereiche ohne Plot gesperrt; es ist kein `plot_only` nötig. Auf anderen Servern bleiben diese Bereiche ohne `plot_only` frei. Fehler verweigern den Zug.
- **Ausnahme:** `worlds.allow_everywhere: true` lässt den Magneten auch auf fremden Plots und Straßen wirken. `worlds.allow`/`deny`, explizite Bereichsoptionen, Drop-Owner und Pickup-Verzögerung gelten weiterhin.
- Bereits explizit gesetztes `trusted_plots: false` bleibt wirksam. Für Trusted-Zugriff diesen Wert auf `true` setzen oder entfernen.
- Weltfilter und Plotfilter gelten gemeinsam. Besitzer-/Trusted-Rechte schalten keine gesperrte Welt frei. Fehlerhafte Weltfilter, ungültige Plot-Booleans oder gleichzeitig aktiviertes `plot_only` und `wilderness_only` laden den Magneten nicht. Weltwechsel werden bei jedem Durchlauf neu geprüft.
- Items mit fremdem Item-Owner (Paper `Item#getOwner`) oder unendlicher Pickup-Verzögerung werden nicht angezogen.
- Bei `collect: pull` setzt der Magnet nur die Velocity; die Aufnahme macht Vanilla (bzw. PlotSquareds `drop-protection`-Flag). Mit `direct`/`storage` siehe Abschnitt „Aufnahme (`collect`)“.

## Erfahrung (XP-Orbs) und reiner XP-Magnet

| Key | Typ | Default | Beschreibung |
|---|---|---|---|
| `Mechanics.magnet.items` | `bool` | `true` | Item-Drops anziehen |
| `Mechanics.magnet.experience` | `bool` | `false` | Erfahrungskugeln (`ExperienceOrb`) im `radius` mit derselben `pull_speed` anziehen |

- Mindestens eines von beiden muss `true` sein; sonst (oder bei Nicht-Boolean-Werten) wird die Mechanic mit Warnung nicht geladen. Reiner XP-Magnet: `items: false`, `experience: true`.
- XP-Orbs haben keinen Besitzer und keine Pickup-Verzögerung, `drop_filter` gilt nur für Items. Radius, Partikel, Sound, `plot_only`, `trusted_plots`, `wilderness_only` und die Plot-Prüfung an der Position der Kugel gelten für Items und Orbs gleich. Orbs ohne Erfahrungswert oder ungültige Orbs werden übersprungen.
- Wie bei Items setzt der Magnet nur die Velocity; die Aufnahme (inklusive Mending) macht Vanilla. Bestehende Items laufen unverändert (`items: true`, `experience: false`).

```yaml
nordlicht_amulett:
  Mechanics:
    magnet:
      radius: 8
      pull_speed: 0.4
      items: true
      experience: true

xp_magnet:
  Mechanics:
    magnet:
      radius: 10
      items: false
      experience: true
```

Vollständige Beispiele: [MAGNET_CONFIG_EXAMPLE.yml](../../src/main/resources/examples/MAGNET_CONFIG_EXAMPLE.yml) (`nordlicht_amulett`, `xp_magnet`).

## Jade und Glutpakt

Die Gruppe `'@farmwelt'` prüft den lokalen `server_name` aus **`NexoAddon/server.yml`** und den Weltordnernamen gemeinsam. So ist `world` bei `server_name: farming` für Jade erlaubt, bei `server_name: lobby` dagegen gesperrt. Glutpakt gibt direkt die Server `citybuild` und `citybuild-dev` frei und erhält die allgemeine Owner-/Trusted-Regel automatisch. Es braucht keine eigenen Plot-Schalter. Ohne gültige lokale Serverkennung bleiben diese Serverfreigaben gesperrt. Installierte Plugins und ein Eintrag in der allgemeinen `config.yml` bestimmen keine Serverkennung. Details: [Weltfilter](../world_filters.md).

```yaml
# jubi_jade_magnet_talisman.Mechanics.magnet
wilderness_only: true
worlds:
  allow: ['@farmwelt']

# bp_talisman_magnet.Mechanics.magnet
worlds:
  allow: [citybuild, citybuild-dev]
```

Eine reine Lore-Beschreibung begrenzt keine Mechanic. Diese Einschränkungen müssen in den Item-Configs stehen.

Automatisiert geprüft: Config-Default und explizite Einschränkung, Owner/Trusted/`trust *`, Besucher/Denied, fremder Fundort/Spielerstandort/Zwischenplot, zusammengeführte Plotauflösung und fehlendes/deaktiviertes/fehlerhaftes PlotSquared. Die Tests simulieren Bukkit-/PlotSquared-Abfragen; ein Live-Serverlauf mit dem installierten Schutzstack bleibt separat.

## Aufnahme (`collect`)

- `direct` und `storage` gelten **nur für Items**, XP-Orbs werden weiter gezogen. Es bleibt bei dem einen Magneten pro Spieler und dem einen vorhandenen 2-Tick-Task.
- Vor der Aufnahme gelten unverändert: Drop-Filter, Plot-/Weltregeln, Item-Besitzer. **Items in ihrer Pickup-Verzögerung** werden nicht direkt genommen, sondern wie bei `pull` herangezogen. Bei jeder Aufnahme wird `EntityPickupItemEvent` ausgelöst; ein Abbruch durch ein anderes Plugin lässt das Item liegen.
- `direct`: `inventory.addItem`; was nicht passt, bleibt mit verringerter Menge am Boden (kein Zug).
- `storage`: Die passenden Speicher-Items werden pro Durchlauf einmal gesucht (Menge 1, Welt/Permission/Filter des Speichers erlauben es). Der Rest, der nicht passt, wird normal herangezogen. Speicher-Items selbst (und Behälter mit Speicher-Items) werden nie eingelegt.
- **Rechtsklick-Konflikt:** Der Magnet schaltet bei jedem Rechtsklick mit dem Item in der Hand um, außer bei Shift + Rechtsklick auf einem Item mit `item_storage` und `open_trigger: shift_right_click` (dort öffnet sich nur das Lager). Dasselbe Item sollte deshalb nicht `item_storage` mit `open_trigger: right_click` tragen; Beispiel mit beiden Mechanics: `bubbels_schleim` in `!nexo_files/items/community/`.
- Beispiele: [MAGNET_CONFIG_EXAMPLE.yml](../../src/main/resources/examples/MAGNET_CONFIG_EXAMPLE.yml) (`direkt_magnet`, `speicher_magnet`).
