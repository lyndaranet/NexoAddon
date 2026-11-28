# Plotzugriff für Item-Funktionen

Eigene und Trusted-Plots erlauben Item-Funktionen standardmäßig. Besucher ohne Zugriff dürfen auf fremden Plots keine zusätzlichen Blöcke verändern oder Ziele beeinflussen. Andere Schutzplugins, Entity-/PvP-Regeln und normale Bukkit-Events gelten zusätzlich.

## Gemeinsame Schutzabfragen

`ItemProtection` ersetzt die direkten `ProtectionLib.canBuild/canBreak/canInteract/canUse`-Aufrufe im Addon. Der mitgelieferte ProtectionLib-PlotSquared-Adapter prüft nur `!plot.isDenied(uuid)`; das ist für Besucher ohne Baurechte zu schwach.

Die neue Abfrage verwendet am tatsächlichen Ziel `area.getPlot(location)` und `plot.isAdded(uuid)` einschließlich Denied-Prüfung. Damit funktionieren Owner und Trusted (auch bei Offline-Owner), `trust *` und PlotSquared-Member nach dessen Online-Owner-Regel. Zusammengeführte Plots und interne Straßen werden aufgelöst. Normale Straßen und unbeanspruchte Plots sind gesperrt; bestehende PlotSquared-Adminrechte `plots.admin.build.*` bzw. `plots.admin.interact.*` gelten weiterhin. Außerhalb von Plotgebieten wird kein zusätzliches Plotrecht verlangt. Installiertes, aber deaktiviertes PlotSquared sowie fehlerhafte Abfragen verweigern die Aktion.

Das betrifft unter anderem Flächenabbau/VeinMiner/Timber, Ernten und Nachpflanzen, Wachstum und Dünger, Blocktransformationen, weitere Blockaktionen, die bereits vorhandenen Zielprüfungen von Fähigkeiten und Extra Jump. Weitere ProtectionLib-Provider werden weiterhin direkt abgefragt; Fehler erteilen keine Rechte.

Die spezialisierten Abfragen von `BlockStateAccess`, `MobPullAccess`, `TargetEffectAccess` und `ContainerAccess` behalten ihre jeweiligen zusätzlichen Block-, Entity-, PvP- und Containerregeln. Mob-Zug prüft bereits das gesamte bewegte Mobvolumen und erlaubt Owner/Trusted über die native PlotSquared-Abfrage.

## Item- und XP-Magnete

Siehe [Magnet](mechanics/magnet.md). `trusted_plots` ist standardmäßig `true`, bleibt aber pro Item abschaltbar. Fundort, Spielerstandort und durchquerte Blöcke müssen erlaubt sein. Straßen und unbeanspruchte Plots bleiben für Magnete ohne `plot_only` frei. Explizit vorhandenes `trusted_plots: false` muss für Trusted-Zugriff entfernt oder geändert werden.

## Prüfung

`ItemProtectionTest`, `MagnetPlotAccessTest`, `MagnetConfigTest`, `MagnetListenerProtectionTest` und die bestehenden Schutzadaptertests prüfen die Regeln ohne laufenden Server. Die echten PlotSquared-`isAdded`-Member-/Trusted-Regeln werden dabei mit kontrollierten Plotdaten ausgeführt; der echte Magnet-Zugdurchlauf wird für Items und XP-Orbs geprüft. Live-Serverchecks mit tatsächlicher Plugin-Konfiguration sind dadurch nicht ersetzt.
