# Air Supply (`air_supply`)

Vergrößert den **Luftvorrat** (maximale Atemluft in Ticks), solange ein passendes Ausrüstungsteil getragen wird. Die Mechanic ändert ausschließlich das Maximum: Sie füllt nie Luft auf, senkt nie den Verbrauch und verhindert nie Ersticken. Für Paper auf der verwendeten Projektbasis 26.1.2.

## Kapazität oder reduzierter Verbrauch?

Zwei unabhängige Stellschrauben, die sich multiplizieren:

| | Luftkapazität (`air_supply`) | Reduzierter Verbrauch (Verzauberung *Atmung*, Attribut `oxygen_bonus`) |
|---|---|---|
| Wirkung | Der Vorrat ist größer (Vanilla 300 → z. B. 600 Ticks) | Der Vorrat sinkt langsamer |
| Mechanik im Spiel | `getMaximumAir()` | Pro Tick Chance `1 − 1/(Bonus + 1)`, dass **kein** Luftverlust eintritt |
| Auffüllen | Wie Vanilla, +4/Tick, bis zum **neuen** Maximum (also länger) | Unverändert |
| Wirkung nach Luft = 0 | Keine | Keine |

Tauchzeit unter Wasser ≈ `(300 + Zusatzticks) × (1 + oxygen_bonus)` Ticks. Beispiel: Taucherhelm (+300) bei *Atmung III* (`oxygen_bonus` 3): `600 × 4 = 2400` Ticks = 120 s statt 15 s (nur Taucherhelm: 30 s, nur Atmung III: 60 s). Ein Verbrauchs-Bonus lässt sich über `passive_effect` mit `attribute: oxygen_bonus` konfigurieren; `air_supply` selbst berührt weder dieses Attribut noch die Verzauberung.

## Funktionsweise

- Gültig ist ein Item, wenn Slot, Welt-/Job-Bedingungen und Setbedingungen passen (dieselben Prüfungen wie `hunger_efficiency`, `EquipmentConditions`).
- **Mehrere Quellen addieren sich nicht:** Es gilt der größte `ticks`-Wert unter allen gültigen Quellen. Eine Quelle mit falschem Slot oder falscher Welt/Job/Set zählt nicht und verdrängt keine schwächere gültige. Bei Gleichstand ist das Ergebnis identisch.
- **Anlegen oder Wechseln unter Wasser erzeugt keine Luft.** Die verbleibende Luft wird beim Erhöhen des Maximums nie angefasst; die zusätzliche Kapazität füllt sich nur durch reguläres Luftholen (Auftauchen, Wasseratmung, Blasensäule, siehe unten).
- **Ablegen oder Verlust der Voraussetzungen:** Nur der eigene Anteil wird entfernt. Liegt die verbleibende Luft über dem neuen Maximum, wird sie auf dieses begrenzt. Luft darunter und bereits **negative** Werte (Erstickungsphase) bleiben unverändert, es wird nie auf 0 angehoben.
- **Quellenwechsel** (z. B. 300 → 500 → 300) wird immer als eine Neuberechnung ausgeführt, nie über „Aus und wieder an“.
- Obergrenze: Das Gesamtmaximum wird auf `32767` begrenzt, weil Minecraft die Luft als `short` speichert. Ein fremder Wert darüber bleibt unangetastet, dann gibt es keinen Bonus.
- Kein Schaden, kein Immunitätsflag: Unter Luft `-20` tritt das normale Ertrinken auf (in der nativen Probe geprüft).

### Aktualisierung ohne eigene Tasks

Es gibt **keinen** wiederkehrenden Task. Neu berechnet wird bei

- `EntityEquipmentChangedEvent` (Paper; derselbe Auslöser wie `passive_effect`, deckt Rüstung, beide Hände, Hotbar-Wechsel, Inventarklicks, Drops und Item-Bruch ab),
- Join, Weltwechsel, Quit, Tod, Item-Reload und Plugin-Disable,
- `EntityAirChangeEvent`, **nur** solange ein eigener Bonus besteht und höchstens einmal pro Sekunde: damit werden Job-/Level-Bedingungen, die sich ohne Ausrüstungsereignis ändern, spätestens im Wasser erneut geprüft. Dieser Weg senkt bei Verlust auch den gerade ausstehenden Luftwert auf das neue Maximum.

Ohne geladene `air_supply`-Konfiguration und ohne Restanteil beenden die Handler sofort; nur der Join prüft zusätzlich den Absturz-Marker am Spieler (siehe unten).

## Konfiguration

| Schlüssel | Standard | Bedeutung |
|---|---|---|
| `ticks` | **(Pflicht)** | Zusätzliche maximale Luft in Ticks, ganze Zahl `1`–`30000`. Die Luft sinkt in Vanilla um 1 pro Tick, `300` Ticks entsprechen also 15 Sekunden |
| `slot` | `armor_head` | `mainhand`, `offhand`, `any` (beide Hände), `armor_head`, `armor_chest`, `armor_legs`, `armor_feet` |
| `worlds.allow` / `worlds.deny` | leer | Gemeinsame Weltbedingungen; Ausschluss hat Vorrang |
| `requires` | fehlt | Gemeinsame Job-/Level-/Prestige-Voraussetzungen |
| `conditions.sets` | leer | Gemeinsame Ausrüstungssetbedingungen, siehe [wiederverwendbare Setbedingungen](passive_effect.md#wiederverwendbare-setbedingungen) |

Fehlendes `ticks`, Werte außerhalb `1`–`30000`, Dezimalzahlen, Texte, unbekannte Felder (auch `uses`), falsche Slots und ungültige Bedingungen deaktivieren die betroffene Mechanic mit einer Warnung (Item-ID, Pfad, Grund). Bestehende Items ohne `air_supply` sind nicht betroffen; es gibt keine neuen Pflichtfelder an anderen Mechanics.

## Zusammenspiel mit Vanilla (nativ auf Paper 26.1.2 geprüft)

| Fall | Verhalten |
|---|---|
| Verzauberung *Atmung* / Attribut `oxygen_bonus` | Verlängert die Zeit, ändert das Maximum nicht (siehe oben); beide wirken unabhängig voneinander |
| Wasseratmung (Trank, Conduit) | Vanilla füllt die Luft auch unter Wasser mit +4/Tick auf, also bis zum **erhöhten** Maximum. Das ist reguläres Luftholen, keine Mechanic-Wirkung; ohne das Item bis 300 |
| Blasensäule | Gilt in Vanilla als atembar, Auffüllung +4/Tick bis zum erhöhten Maximum |
| Ertrinken | Unverändert: ab Luft `-20` Schaden, danach Luft 0. Keine zusätzliche Immunität und kein Zeitpuffer unter 0 |
| Tod/Respawn | Eigener Anteil wird beim Tod entfernt; der neue Respawn-Spieler startet mit Vanilla-Werten (Maximum 300, Luft 300). Ein getragenes Item (Keep-Inventory) gibt beim ersten Tick die Kapazität zurück, ohne Luft zu füllen |

## Fremde Änderungen und Grenzen der Herkunftserkennung

Paper hat für das Luftmaximum **kein Ereignis und kein Attribut** und kennt keine Herkunft der Schreiber. Die Mechanic führt daher eine Buchführung über *ihren Anteil* und leitet den fremden Anteil immer aus dem **aktuellen** `getMaximumAir()` ab (`Basis = aktuell − eigener Anteil`). Es wird nie ein gemerkter Gesamtwert zurückgeschrieben.

Erkannt werden Änderungen **erst beim nächsten Auslöser** (Ausrüstung, Weltwechsel, Luftänderung im Wasser höchstens einmal pro Sekunde, Quit, Tod, Reload). Dabei gilt:

- **Fremde Erhöhung** (aktuell > zuletzt von uns geschrieben): bleibt vollständig fremd, auch nach Ablegen des Items.
- **Fremde Senkung** (aktuell < zuletzt von uns geschrieben): wird zuerst unserem Anteil angerechnet („das Fremd-Plugin hat unseren Bonus überschrieben, z. B. Reset auf 300“). Wir ziehen danach nie mehr ab, als nachweislich unser Anteil ist; das Maximum sinkt durch uns nie unter den fremd gesetzten Wert. Gilt das Item weiter, wird der Bonus bei der nächsten Neuberechnung wieder aufgesetzt.
- Nicht unterscheidbar sind absolute Fremdwerte, die zufällig genau dem zuletzt von uns geschriebenen Wert entsprechen, und gleichzeitige Erhöhung und Senkung zwischen zwei Auslösern. Ein Fremd-Plugin, das „aktuell − x“ rechnet, wird wie eine Senkung behandelt (ein Rest des Bonus kann dann nach dem Ablegen kurz zu viel bleiben, nie zu wenig). Ein Fremd-Plugin, das das Maximum jeden Tick durchsetzt, ist nicht mit uns kompatibel: wir greifen nur bei den genannten Auslösern ein.
- Fremde Werte über `32767` werden nicht verändert.

### Absturz und Persistenz

Paper speichert das Luftmaximum mit den Spielerdaten (`Bukkit.MaxAirSupply`). Beim sauberen Quit, Tod und Plugin-Disable wird unser Anteil deshalb vorher entfernt. Zusätzlich liegt am Spieler ein Marker (`nexoaddon:air_supply_grant`, `[Anteil, geschriebenes Maximum]`), der mit den Spielerdaten gespeichert wird. Nach Absturz oder Kill entfernt der nächste Join/Ausrüstungsvorgang den Anteil nur, wenn das gespeicherte Maximum **exakt** dem Marker entspricht (sonst wird nur der Marker verworfen). Dabei wird die Luft höchstens auf das neue Maximum begrenzt und nie aufgefüllt.

## Beispiel: Taucherhelm

300 zusätzliche Luftticks (+15 s) am Kopf-Slot, alles andere unverändert:

```yaml
taucherhelm:
  itemname: "<aqua>Taucherhelm"
  material: TURTLE_HELMET
  Mechanics:
    air_supply:
      slot: armor_head
      ticks: 300
```

Kopierbare Datei: [`AIR_SUPPLY_CONFIG_EXAMPLE.yml`](../../src/main/resources/examples/AIR_SUPPLY_CONFIG_EXAMPLE.yml). Automatisierte Prüfungen und die verbleibende Client-Testliste stehen im [Prüfbericht](../verification/air_supply-2026-11-23.md).
