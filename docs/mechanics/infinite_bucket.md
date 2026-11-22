# InfiniteBucket (Legacy-Alias)

`Mechanics.infinite_bucket` lädt weiter über die gemeinsame [Infinite-Mechanic](infinite.md) als `application: bucket`. Der frühere Listener mit manueller Flüssigkeitsplatzierung existiert nicht mehr.

Wasser, Lava und Pulverschnee verwenden ihre nativen Anwendungen, einschließlich Kesseln. `enabled` und `uses: -1` bleiben gültig; positive `uses: N` bedeuten genau N Anwendungen. Alte Restzähler werden übernommen. Größere Eimerstacks werden ausdrücklich abgelehnt; es entstehen keine zusätzlichen leeren Eimer.

Neue Configs verwenden `Mechanics.infinite`. Entity-Eimer bleiben ausgeschlossen. Schema, Schutzvertrag, Beispiele und Staging: [Infinite](infinite.md).
