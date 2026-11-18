# Totem

> Fängt einen tödlichen Treffer ab, solange das Item im konfigurierten Slot liegt, und verbraucht dabei eine Nutzung – wie ein Totem der Unsterblichkeit, das aber mehrfach wirkt.

| | |
|---|---|
| **Config-Key** | `Mechanics.totem` |
| **Gilt für** | Item |
| **Listener-Klasse** | `TotemMechanic.TotemMechanicListener` |
| **Toggle/Sneak-Verhalten** | Kein Toggle – wirkt automatisch, solange das Item im `slot` liegt |

Nutzt den gemeinsamen Helper [`uses` und `worlds`](../_limits.md). Das Nutzungslimit ist hier der Kern: `uses.max` legt fest, wie oft das Totem wirkt. Ohne `uses` wirkt es unbegrenzt.

## Was macht sie?

Würde ein Schaden den Spieler töten (`EntityDamageEvent`, Endschaden nach Rüstung und Absorption `>=` aktuelle HP), wird das Ereignis abgebrochen. Der Spieler wird auf `heal_to` gesetzt (höchstens auf seine maximalen HP, mindestens 1), bekommt die `effects`, ist `invulnerable_ticks` lang gegen jeden weiteren Schaden geschützt, und es werden Partikel und Sound abgespielt. Danach sinkt `uses` um 1. Die verbleibenden Nutzungen stehen in der Lore (`{uses}`, `{max}`). Ist `uses` aufgebraucht, greift `on_empty` (`destroy`, `keep`, `consume`).

**Pro Tod nur ein Totem:** Es wird das erste verwendbare Totem ausgelöst (Reihenfolge: Haupthand, Nebenhand, übriges Inventar von Slot 0 an). Totems ohne Nutzungen (`keep`), in Cooldown oder in gesperrter Welt werden übersprungen. Der `cooldown` verhindert zusätzlich eine zweite Auslösung desselben Totem-Items kurz danach. Läuft er noch, schützt dieses Totem nicht und der Spieler kann sterben.

**Nicht abgefangen:** Schaden der Typen `VOID` und `KILL` (`/kill`, Void). Das entspricht dem Vanilla-Totem.

## Vorrang gegenüber dem Vanilla-Totem

Vanilla prüft sein Totem erst nach dem `EntityDamageEvent`, beim eigentlichen Sterben. Ein abgebrochener Schaden führt nie zum Tod, also kommt Vanilla gar nicht dran. Ohne weitere Maßnahme gewinnt unser Totem daher immer, und das Vanilla-Totem bleibt unverbraucht.

- `prefer_over_vanilla: true`: Unser Totem wirkt immer zuerst, ein Vanilla-Totem in einer Hand bleibt erhalten.
- `prefer_over_vanilla: false` (Standard): Hält der Spieler in Haupt- oder Nebenhand ein Vanilla-Totem, überspringt unsere Mechanic den Treffer und Vanilla verbraucht sein Totem. Das ist also nicht dem Zufall der Event-Reihenfolge überlassen, sondern eine bewusste Prüfung. Ohne Vanilla-Totem in der Hand wirkt unser Totem normal.

Als Vanilla-Totem zählt jedes `TOTEM_OF_UNDYING`, das kein Nexo-Item mit `totem`-Mechanic ist.

## Wann einsetzen?

- Premium-Item oder Event-Belohnung: 3 Mal vor dem Tod schützen
- Boss-Kämpfe mit Zweitleben-Item, das sich langsam verbraucht
- Totems nur für bestimmte Welten (`worlds.allow`)

## Konfiguration

| Key | Typ | Default | Beschreibung |
|---|---|---|---|
| `Mechanics.totem.slot` | `String` | `offhand` | `offhand`, `mainhand`, `any` (Haupt- oder Nebenhand) oder `inventory` (irgendwo im Inventar, ohne Rüstung). Ungültig: Mechanic lädt nicht |
| `Mechanics.totem.heal_to` | `double` | `1.0` | HP nach der Auslösung (halbe Herzen: `6` = 3 Herzen), mindestens 1, höchstens max. HP |
| `Mechanics.totem.invulnerable_ticks` | `int` | `0` | Ticks, in denen der Spieler nach der Auslösung keinen Schaden nimmt |
| `Mechanics.totem.cooldown` | `int`/`String` | `0` | Cooldown pro Spieler und Totem-Item zwischen zwei Auslösungen (`3`, `3s`, `1min`) |
| `Mechanics.totem.prefer_over_vanilla` | `boolean` | `false` | Siehe Abschnitt oben |
| `Mechanics.totem.effects` | `List<Map>` | `[]` | Effekte für den Spieler (`type`, `amplifier`, `duration` in Sekunden) |
| `Mechanics.totem.sound` | `String` | keiner | Sound bei Auslösung |
| `Mechanics.totem.particle` | `String` | keiner | Partikel bei Auslösung |
| `Mechanics.totem.uses.*` / `worlds.*` | | | Siehe [_limits.md](../_limits.md) |

**Felder pro `effects`-Eintrag:** `type` **(Pflicht)**, `amplifier` (Default `0`), `duration` (Default `1`, Sekunden).

## Beispiel

```yaml
phoenix_amulett:
  material: PAPER
  Mechanics:
    totem:
      slot: offhand
      heal_to: 6
      invulnerable_ticks: 40
      cooldown: 3
      prefer_over_vanilla: true
      effects:
        - type: REGENERATION
          amplifier: 1
          duration: 30
        - type: ABSORPTION
          amplifier: 1
          duration: 10
      sound: ITEM_TOTEM_USE
      particle: TOTEM_OF_UNDYING
      uses:
        max: 3
        on_empty: destroy
        lore: "<gray>Benutzungen: <white>{uses}/{max}"
      worlds:
        deny: []
```

## Hinweise

- **Lore von Anfang an:** Ein Task prüft jede Sekunde die Inventare (Slots 0–35 und Nebenhand) und schreibt auf Totem-Items ohne gespeicherten Stand die volle Nutzungszahl samt Lore-Zeile (`3/3`). Bei frisch gegebenen Items kann es bis zu eine Sekunde dauern. Es werden nur nie initialisierte Items angefasst. Items außerhalb von Spielerinventaren (Truhen, Boden) bekommen die Zeile erst beim Aufnehmen.
- **Nicht stapelbar machen:** Der Zustand liegt im Item. Ein Stack teilt sich die Nutzungen, und `destroy` entfernt den ganzen Stack. Das Item sollte `unstackable` sein.
- **Konflikte mit anderen Plugins, die den Tod abfangen** (z. B. Event-Welten, Arena-/Minigame-Plugins, Respawn- oder Graveyard-Plugins):
  - Die Mechanic hört auf `EntityDamageEvent` mit `HIGHEST` und ignoriert bereits abgebrochene Ereignisse. Bricht ein anderes Plugin den Schaden vorher ab, wird keine Nutzung verbraucht.
  - Hebt ein Plugin, das nach uns läuft, die Abbrechung wieder auf oder setzt den Spieler zurück, ist die Nutzung trotzdem weg.
  - Plugins, die erst im `PlayerDeathEvent` eingreifen, bekommen den Tod gar nicht mehr zu sehen, solange das Totem wirkt.
  - Vanilla-`EntityResurrectEvent` wird nicht ausgelöst, Plugins darauf (z. B. Statistiken) bemerken das Totem nicht.
  - Lösung für Welten mit eigener Todesbehandlung: `worlds.deny` bzw. `worlds.allow` setzen, damit das Totem dort gar nicht erst greift.
