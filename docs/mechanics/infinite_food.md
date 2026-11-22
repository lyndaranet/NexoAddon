# InfiniteFood (Legacy-Alias)

`Mechanics.infinite_food` lädt weiter über die gemeinsame [Infinite-Mechanic](infinite.md) als `application: consumable`. Der frühere separate Listener existiert nicht mehr.

`enabled: true` und `uses: -1` bleiben gültig. Positive `uses: N` bedeuten genau N Anwendungen mit anschließendem Entfernen; alte Restzähler werden übernommen. Neue Configs verwenden `Mechanics.infinite` und optional MechanicLimits.

Nahrung, Milch, Honig, Suppen und Trinktränke laufen nativ. Bei use_remainder und Menge über 1 wird die Anwendung ausdrücklich abgelehnt, damit keine zusätzlichen Behälter entstehen. Schema, Grenzen und Beispiele: [Infinite](infinite.md).
