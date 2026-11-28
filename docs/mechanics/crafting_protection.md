# Crafting Protection

> Verhindert, dass Nexo-Items versehentlich als gewöhnliche Vanilla-Zutat verbraucht werden, etwa ein Feuerstab auf Basis von `BLAZE_ROD` für Lohenstaub.

| | |
|---|---|
| **Config-Key** | `Mechanics.crafting_protection` |
| **Gilt für** | Nexo-Items im 2×2-Spielerinventar, an der Werkbank und im automatischen Crafter |
| **Listener-Klasse** | `CraftingProtectionListener` |
| **Verhalten** | Automatisch; Vorschau wird entfernt und die tatsächliche Herstellung abgebrochen, ohne Zutaten zu verändern |

## Standard und Konfiguration

Standardmäßig sind **alle Nexo-Items geschützt**, auch ohne zusätzliche Mechanic. Bestehende Addon-Konfigurationen ohne diese neuen Keys verwenden dieselben sicheren Defaults.

In `NexoAddon/config.yml`:

```yaml
crafting_protection:
  enabled: true
  protect_all_nexo_items: true
```

| Key | Default | Bedeutung |
|---|---|---|
| `crafting_protection.enabled` | `true` | Gesamten Addon-Schutz ein-/ausschalten |
| `crafting_protection.protect_all_nexo_items` | `true` | Alle Nexo-Items ohne explizite Item-Einstellung schützen; bei `false` werden nur ausdrücklich aktivierte Items geschützt |
| `Mechanics.crafting_protection.enabled` | `true`, wenn der Mechanic-Abschnitt existiert | Item-Einstellung hat Vorrang vor `protect_all_nexo_items`; `false` deaktiviert nur den zusätzlichen Addon-Schutz dieses Items |

Für Schutz nur bei ausgewählten Items global `protect_all_nexo_items: false` setzen und den jeweiligen Items diese Mechanic hinzufügen:

```yaml
fire_wand:
  material: BLAZE_ROD
  itemname: "<gold>Feuerstab"
  Mechanics:
    crafting_protection:
      enabled: true
```

Ein leerer Abschnitt `crafting_protection: {}` genügt ebenfalls. Unbekannte Felder, falsche Typen oder ein ungültiger Abschnitt werden mit dem Itemnamen protokolliert; das Item bleibt vorsichtshalber geschützt. Config- und Item-Reloads werden über die vorhandenen Addon-/Nexo-Reloadpfade berücksichtigt.

## Gewollte Nexo-Rezepte

Ein geschütztes Item ist weiterhin als **ausdrücklich verlangte Nexo-Zutat** eines geformten oder ungeformten Rezepts erlaubt. Im Nexo-Rezept die konkrete Item-ID verwenden:

```yaml
ingredients:
  A:
    nexo_item: fire_wand
    amount: 1
```

Ein reines `minecraft_type: BLAZE_ROD` verlangt nur das Trägermaterial und darf den geschützten Feuerstab nicht verbrauchen. Ein Nexo-Rezeptname oder ein Nexo-Ergebnis allein erteilt dafür keine Freigabe. Für jede geschützte Zutat muss ein eigener passender `ExactChoice`-Eintrag existieren. Die vollständige Zutaten-Metadatenprüfung des Rezepts gilt weiter: Eine andere Nexo-ID oder ein veränderter Stack, den das Rezept nicht mehr akzeptiert, wird nicht freigegeben.

Geformte Rezepte werden mit tatsächlichen Positionen, Verschiebung und horizontaler Spiegelung geprüft. Ungeformte Rezepte ordnen Zutaten einzeln zu; eine einzige ausdrücklich erlaubte Nexo-Zutat kann nicht zusätzliche geschützte Items in gewöhnlichen Material-Slots freigeben.

## Schutzumfang und Zusammenspiel

Die Vorschau und das Entnehmen des Ergebnisses prüfen das aktuelle Craftingfeld getrennt. Dadurch werden auch normale Klicks, Shift-Crafting, Zahlentasten und Herstellung über das Rezeptbuch am tatsächlichen Verbrauchspunkt geschützt. Automatische Crafter prüfen ihre neun Eingabeslots vor der Herstellung. Die Mechanic verändert keine Zutaten, gibt nichts nachträglich zurück und stellt kein von Nexo oder einem anderen Plugin abgelehntes Ergebnis wieder her.

Spezialrezepte ohne ausdrückliche Nexo-Zutat, etwa die Reparatur zweier Werkzeuge oder Färben im Craftingfeld, sind für geschützte Items ebenfalls gesperrt. Amboss, Schmiedetisch, Öfen/Brennstoffe, Handel und plugininterne Verarbeitungen sind eigene Abläufe und werden durch diese Crafting-Mechanic nicht geändert.

Nexo hat zusätzlich seinen eigenen Schutz (`Recipes.default_allow_in_vanilla_recipes`, in euren Nexo-Settings bereits `false`). Beide Einschränkungen gelten: Ein Addon-Opt-out hebt keine Sperre von Nexo auf. Normale Vanilla-Zutaten werden durch den Addon-Schutz unverändert behandelt.

## Prüfung

`CraftingProtectionRulesTest`, `CraftingProtectionListenerTest` und `CraftingProtectionConfigTest` prüfen unter anderem Lohenstab/Lohenstaub, passende und falsche Nexo-IDs, Slotzuordnung, mehrfach benötigte Zutaten, verschobene/gespiegelte Rezepte, Vorschau/Entnahme, automatische Crafter, Config-Overrides und Fehlerfälle. Bukkit-Items und Inventare sind Testdoubles, die `RecipeChoice`-Regeln werden ausgeführt. Ein Live-Servertest mit Client und installiertem Nexo ist separat.

Kopierbares Beispiel: [CRAFTING_PROTECTION_CONFIG_EXAMPLE.yml](../../src/main/resources/examples/CRAFTING_PROTECTION_CONFIG_EXAMPLE.yml).
