# Weltfilter für Item-Mechanics

Weltfilter und Plotrechte gelten gemeinsam. Auf `server_name: citybuild` (auch `citybuild-*`, etwa `citybuild-dev`) dürfen Mechanics standardmäßig nur auf eigenen oder getrusteten Plots aktiv werden. Dafür braucht weder ein Ring noch ein Helm oder ein anderes Item eigene Plot-Schalter. Magnete verwenden dieselbe Regel wie `MechanicLimits` bei Ausrüstung, Wachstum, Blocksuche und weiteren Mechanics.

```yaml
# plugins/NexoAddon/server.yml – einmal pro Server
server_name: citybuild

# Im Abschnitt der jeweiligen Item-Mechanic:
worlds:
  allow: [citybuild, citybuild-dev]
```

Das reicht für die Freigabe auf den genannten Serverinstanzen und die automatische Owner-/Trusted-Prüfung. Besucher, reine Members, Denied-Spieler, Straßen, unbeanspruchte Plots und Bereiche außerhalb eines Plots sind dort gesperrt. Fehlt PlotSquared auf einer so benannten Citybuild-Instanz, wird ebenfalls keine Freigabe erteilt. Es gibt keinen zusätzlichen Pflichtschalter in `server.yml` und keine Sonderbehandlung bestimmter Item-IDs.

Eine ausdrücklich gewünschte Ausnahme wird ausschließlich an der betreffenden Mechanic gesetzt:

```yaml
worlds:
  allow: [citybuild, citybuild-dev]
  allow_everywhere: true
```

`allow_everywhere` ist standardmäßig `false`. `true` hebt die zusätzliche Plot-Aktivierungsregel auf, lässt aber Server-/Welt-Allowlists und Denylists unverändert gelten. Bei Magneten gilt die Ausnahme für Spieler, Drops/XP und die Zugstrecke. Vorhandene engere Magnetoptionen (`plot_only`, `wilderness_only`) gelten weiterhin; für die normale Citybuild-Regel sind sie nicht nötig. Andere Schutzplugins, Bau-/Containerrechte und abgebrochene Serverevents bleiben für tatsächliche Änderungen maßgeblich.

```yaml
Mechanics:
  magnet:
    worlds:
      allow: ['@farmwelt']
      deny: []
```

## Weltnamen und servergebundene Gruppen

Normale Einträge sind exakte Weltordnernamen ohne Beachtung der Groß-/Kleinschreibung. Die reservierten Einträge `citybuild` und `citybuild-*` vergleichen stattdessen die ausdrücklich gesetzte Serverkennung, jeweils exakt: `citybuild` umfasst nicht automatisch `citybuild-dev`. Ein Name `farmwelt` trifft keine Welt namens `world`. Ein Name `world` trifft diese Welt auch auf einer Lobby oder einem Eventserver. Wildcards werden nicht angenommen.

Jede Serverinstanz erhält in ihrer eigenen **`plugins/NexoAddon/server.yml`** eine ausdrücklich gesetzte Kennung. Beispiel für den Farmserver:

```yaml
server_name: farming
```

Die Datei wird bei Bedarf mit leerem Namen angelegt. Sie bleibt lokal und wird nicht mit gemeinsamen Item- oder Addon-Einstellungen synchronisiert. `server_name` wird ausschließlich aus `server.yml` gelesen; ein gleichnamiger Eintrag in `config.yml` wird ignoriert.

Die gemeinsamen Gruppen stehen weiterhin in **`plugins/NexoAddon/config.yml`**:

```yaml
world_groups:
  farmwelt:
    servers: [farming, farming-dev, customfarmwelt-dev]
    worlds: [world, world_nether, world_the_end, customfarm]
  plotwelt:
    servers: [citybuild, citybuild-dev]
    worlds: [plotworld, plots]
```

Ein Eintrag mit `@` verweist auf eine solche optionale Gruppe. **Serverkennung und Weltname müssen beide passen.** `'@farmwelt'` erlaubt `world` bei `server_name: farming`, sperrt dieselbe Welt aber bei `server_name: lobby`, `rifts` oder `winter-quest`. `hub` auf dem Customfarm-Server bleibt ausgeschlossen. `'@plotwelt'` begrenzt zusätzlich auf die gelisteten Weltordner; für eine reine Citybuild-Serverfreigabe reicht der direkte Eintrag oben. Die automatische Owner-/Trusted-Regel bleibt in beiden Fällen gleich.

Gruppen erfordern nicht leere `servers`- und `worlds`-Listen. Kennungen und Namen werden ohne Beachtung der Groß-/Kleinschreibung verglichen. `server_name` erlaubt 1–64 Zeichen aus Buchstaben, Ziffern, Punkt, Unterstrich und Bindestrich und beginnt mit einem Buchstaben oder einer Ziffer. Referenzen wie `'@farmwelt'` in YAML in Anführungszeichen setzen. Eine Gruppe enthält echte Weltnamen, keine verschachtelten Gruppen.

## Kennung pro Server

| Installation | `server_name` |
|---|---|
| game-01: citybuild | `citybuild` |
| game-01: lobby | `lobby` |
| game-01: rifts | `rifts` |
| game-02: farming | `farming` |
| game-02: customfarmwelt-dev | `customfarmwelt-dev` |
| game-02: winter-quest | `winter-quest` |
| lyndara: latest/citybuild | `citybuild-dev` |
| lyndara: latest/farming | `farming-dev` |

Diese Werte werden lokal in `server.yml` eingetragen, nicht aus Verzeichnissen, Hostnamen, Proxy-/Netzwerkdaten oder installierten Plugins abgeleitet. Weitere Server müssen eine eigene Kennung erhalten und bei Bedarf ausdrücklich in eine Gruppe aufgenommen werden. Eine `server.yml` mit `server_name: farming` darf deshalb nicht auf eine Lobby kopiert werden. Die allgemeine `config.yml` kann dieselben Gruppen auf allen Servern enthalten.

## Priorität und Fehlerfälle

`deny` hat Vorrang vor `allow`. Leere Item-Filterlisten sind uneingeschränkt. Unbekannte oder fehlerhafte Gruppen erteilen keine Freigabe. Fehlt `server.yml`, ist `server_name` leer/ungültig oder die YAML-Datei nicht lesbar, werden Gruppen sowohl in Allowlists als auch in Denylists vorsichtshalber gesperrt. Dadurch kann eine fehlende Serverkonfiguration auch keinen Farmwelt-Denyfilter ausschalten. Beim Start und Addon-Config-Reload wird die Datei neu eingelesen und die Kennung protokolliert oder auf den Fehler hingewiesen. Eine zuvor geladene Kennung bleibt bei einem fehlerhaften Reload nicht aktiv. Der ausgelieferte Default ist absichtlich leer; ältere Server brauchen einen ausdrücklichen Eintrag.

`worlds` muss ein Abschnitt mit `allow`-/`deny`-Listen aus nicht leeren Strings und optional einem echten Boolean `allow_everywhere` sein. Tippfehler und falsche Typen werden nicht als leere, damit unbeschränkte Liste interpretiert. Der Magnet wird bei solchen Fehlern nicht geladen; der gemeinsame `MechanicLimits`-Filter sperrt die betroffene Mechanic und protokolliert den Fehler.

## Korrekturen im Nexo-Bestand

- Jade-Talisman: `worlds.allow: ['@farmwelt']` und `wilderness_only: true`.
- Glutpakt-Talisman: `worlds.allow: [citybuild, citybuild-dev]`; Owner-/Trusted-Prüfung automatisch, keine eigenen Plot-Schalter.
- Düngerbeutel und Wachstumskugel: `worlds.deny: ['@farmwelt']`.
- Erzpendel: `worlds.allow: ['@farmwelt']`.
- Nordlicht-Amulett: keine zusätzliche Weltbeschränkung beworben oder konfiguriert; dessen XP-Magnet bleibt weltweit unter Beachtung des Plotzugriffs nutzbar. Auch hier gilt auf Citybuild standardmäßig nur eigenes/getrustetes Plot.
- Jade-Spawner-Spitzhacke und Jade-Hammer: `worlds.allow: [citybuild, citybuild-dev]`, zusätzlich zur festen Plotgebietsbindung im Code. Beide Mechanics werten jetzt denselben Welt-/Serverfilter aus; Spieler und Ziel benötigen den Citybuild-Plotzugriff.
- Tauwetter- und Frost-Stab: `worlds.allow: [citybuild, citybuild-dev]`. Die Beschreibung nennt eigene/getrustete Plots und stimmt damit mit der gemeinsamen Regel überein.
- Plot-Testmagnete: ausdrücklich Citybuild zugeordnet, die Owner-only-/Trusted-Unterscheidung bleibt absichtlich zum Testen bestehen. Die Weltfilter-Testrakete sperrt `event` sowie `citybuild` und `citybuild-dev`.

BedrockBreak und SpawnerBreak erkennen ein PlotSquared-Gebiet jetzt über dessen tatsächliche Abfrage an der Blockposition, unabhängig von einem festen Namen `Plots`. Die Änderungsrechte bleiben zusätzlich erforderlich.

Der vollständige Bestandsabgleich mit Prüfumfang und Zuordnungstabelle steht in [Item-Weltbindungen](verification/item-world-bindings-2026-11-29.md). Der optionale Integrationstest `ItemWorldBindingsAuditTest` liest die echten Item-YAMLs aus dem benachbarten Checkout. Bei abweichendem Pfad mit `-Dnexo.items.root=<Pfad zum items-Verzeichnis>` ausführen. Ohne Checkout werden nur diese beiden Bestandsprüfungen übersprungen; der Test ungültiger Werkzeugfilter bleibt aktiv.

## Prüfung und Grenzen

`ServerSettingsTest`, `WorldFilterTest`, `CitybuildActivationTest` und `MagnetWorldRegressionTest` prüfen die echte Dateiverarbeitung, fehlerhafte Reloads, ausdrückliche Serverkennungen, gleiche Weltnamen auf verschiedenen Servern, Farmdimensionen, Hub-/Event-/Plotwelten, Owner/Trusted/fremde Plots/Straßen, beide Ringreihenfolgen im Inventar, Weltwechsel, Item-/XP-Magnete und fehlerhafte Filter. Auch die allgemeinen Defaults ohne Plot-Schalter, Ausnahmen mit weiterhin wirksamen Weltfiltern, Helm-/Boots-Loader und fremde Zwischenplots werden geprüft. Plugin-/Hostnamen-Erkennung und ein Identitäts-Fallback auf `config.yml` werden nicht verwendet. Die Ring-Configs werden über den echten Magnet-Loader geladen; Bukkit-/PlotSquared-Abfragen sind Testdoubles. Ein Live-Clienttest mit der neu gebauten Version ist separat.
