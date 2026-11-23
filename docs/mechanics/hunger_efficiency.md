# Hunger Efficiency (`hunger_efficiency`)

Reduziert den **Erschöpfungszuwachs** einer Tätigkeit prozentual, solange ein passendes Ausrüstungsteil getragen wird. Nahrung und Sättigung werden weder aufgefüllt noch direkt verändert; direkter Nahrungsverlust durch andere Systeme (Hunger-Effekt-Plugins, `setFoodLevel`, Heilung, Befehle) bleibt unberührt. Für Paper auf der verwendeten Projektbasis 26.1.2.

## Funktionsweise

Die Mechanic hängt am Paper-Ereignis [`EntityExhaustionEvent`](https://jd.papermc.io/paper/26.1.2/org/bukkit/event/entity/EntityExhaustionEvent.html) (Priorität `HIGH`, `ignoreCancelled`). Für jedes Ereignis wird der **aktuelle** Wert `getExhaustion()` mit `1 − Reduktion/100` multipliziert und mit `setExhaustion` zurückgeschrieben.

- **Abgebrochene Ereignisse** werden übersprungen und nicht wiederbelebt.
- **Bereits geänderte Werte** (andere Plugins auf niedrigerer Priorität) werden skaliert, nicht überschrieben. Werte `≤ 0` oder nicht endliche Werte anderer Plugins bleiben unverändert. Plugins mit höherer Priorität (`HIGHEST`/`MONITOR`) sehen das reduzierte Ergebnis.
- **100 %** setzt nur den Wert dieses einen Ereignisses auf `0`; bereits angesammelte Erschöpfung, Nahrung und Sättigung bleiben, wie sie sind. **0 %** ändert nichts.
- **Mehrere Ausrüstungsteile** multiplizieren oder addieren sich nicht: Pro Ereignis gilt der höchste Prozentwert unter allen gültigen Quellen. Eine Quelle mit ungültiger Welt-/Job-/Set-Bedingung oder falschem Slot zählt nicht und verdrängt keine schwächere gültige Quelle.
- Ausrüstung und Bedingungen (Welt, Job, Set) werden **bei jedem Ereignis neu gelesen**. Es gibt keinen Cache und keine eigenen wiederkehrenden Tasks; An-/Ablegen, Setwechsel oder Weltwechsel wirken beim nächsten Ereignis.
- Ohne geladene `hunger_efficiency`-Konfiguration beendet der Listener jedes Ereignis nach einem einzelnen `volatile`-Lesezugriff.

## Konfiguration

| Schlüssel | Standard | Bedeutung |
|---|---|---|
| `slot` | `armor_feet` | `mainhand`, `offhand`, `any` (beide Hände), `armor_head`, `armor_chest`, `armor_legs`, `armor_feet` |
| `reduction` | `0` | Globale Reduktion in Prozent, 0–100 (`30`, `12.5` oder `30%`). Gilt für jede Ursache ohne eigenen Wert |
| `causes.<ursache>` | leer | Optionaler Wert je Ursache (0–100), ersetzt `reduction` für diese Ursache, auch mit `0` |
| `worlds.allow` / `worlds.deny` | leer | Gemeinsame Weltbedingungen; Ausschluss hat Vorrang |
| `requires` | fehlt | Gemeinsame Job-/Level-/Prestige-Voraussetzungen |
| `conditions.sets` | leer | Gemeinsame Ausrüstungssetbedingungen, siehe [wiederverwendbare Setbedingungen](passive_effect.md#wiederverwendbare-setbedingungen) |

Werte außerhalb 0–100, nicht endliche Zahlen, ungültige Prozenttexte, unbekannte Felder oder Ursachen, falsche Slots und ein nicht-Abschnitt bei `causes` deaktivieren die betroffene Mechanic mit einer Warnung (Item-ID, Pfad, Grund). Bestehende Items ohne `hunger_efficiency` sind nicht betroffen; es gibt keine neuen Pflichtfelder an anderen Mechanics.

## Ursachen und technische Grenzen

Die Ursachen sind exakt die Werte von Papers [`ExhaustionReason`](https://jd.papermc.io/paper/26.1.2/org/bukkit/event/entity/EntityExhaustionEvent.ExhaustionReason.html) (Schreibweise klein, z. B. `jump_sprint`):

| Ursache | Auslöser laut Paper/Vanilla |
|---|---|
| `sprint` | Sprinten, je zurückgelegtem Zentimeter |
| `jump_sprint` | Sprungabsprung **während Sprinten** |
| `jump` | Sprungabsprung ohne Sprinten |
| `swim` | Schwimmen, je Zentimeter |
| `walk_underwater` | Gehen unter Wasser, je Zentimeter |
| `walk_on_water` | Bewegung auf der Wasseroberfläche, je Zentimeter |
| `block_mined` | Blockabbau |
| `attack` | Angriff auf eine Entität |
| `damaged` | Erlittener Schaden |
| `hunger_effect` | Hunger-Statuseffekt |
| `regen` | Natürliche Regeneration |
| `enchantment_effect` | Verzauberungseffekt mit `apply_exhaustion` |
| `walk`, `crouch` | Feuern, tragen aber in Vanilla nichts zur Erschöpfung bei |
| `unknown` | Von Paper nicht zugeordnet (z. B. Fremd-Plugin ruft ohne Ursache) |

Grenzen:

- **Nur diese Ursachen werden unterschieden.** Es gibt keine Heuristik über Position, Geschwindigkeit, Fahrzeuge oder Blickrichtung. „Sprintspringen“ ist ausschließlich `jump_sprint`; die Strecke, die dabei gleichzeitig gesprintet wird, kommt weiterhin als `sprint` (beide Ursachen müssen für „Sprinten und Sprintspringen“ gesetzt werden).
- Die Ursache entscheidet die Engine, nicht die Mechanic. Plugins, die selbst `causeFoodExhaustion` mit `UNKNOWN` oder einer beliebigen Ursache aufrufen, werden entsprechend dieser Ursache behandelt.
- Paper unterscheidet nicht nach Werkzeug, Blocktyp, Gegner, Boot/Pferd oder anderen Details. Einen Filter „nur Erz abbauen“ oder „nur Kämpfe gegen Spieler“ gibt es deshalb nicht.
- `walk` und `crouch` können konfiguriert werden, bewirken aber in Vanilla nichts; nur Fremd-Plugins, die diese Werte setzen, wären betroffen.
- Nur `Player` werden berücksichtigt. Auf Spieler im Creative/Spectator fällt in Vanilla ohnehin keine Erschöpfung an; die Mechanic ändert daran nichts.
- Ein Item mit `slot: any` zählt für Haupt- und Nebenhand. Items in ungültigen Slots (z. B. Stiefel mit `slot: mainhand` im Fuß-Slot) sind wirkungslos.

## Beispiel: Wanderschuhe

30 % weniger Erschöpfung beim Sprinten und Sprintspringen, alles andere unverändert:

```yaml
wanderschuhe:
  itemname: "<green>Wanderschuhe"
  material: LEATHER_BOOTS
  Mechanics:
    hunger_efficiency:
      slot: armor_feet
      causes:
        sprint: 30%
        jump_sprint: 30%
```

Globale Variante mit Ausnahme (20 % überall, Angriffe unverändert): `reduction: 20` und `causes: { attack: 0 }`.

Kopierbare Datei: [`HUNGER_EFFICIENCY_CONFIG_EXAMPLE.yml`](../../src/main/resources/examples/HUNGER_EFFICIENCY_CONFIG_EXAMPLE.yml). Automatisierte Prüfungen und die verbleibende Client-Testliste stehen im [Prüfbericht](../verification/hunger_efficiency-2026-11-22.md).
