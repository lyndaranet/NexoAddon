# Vollständiger Abgleich der Item-Weltbindungen

## Prüfumfang

162 versionierte Nexo-YAML-Dateien außerhalb der CI-Workflows wurden streng auf YAML-Lesefehler und doppelte Schlüssel geprüft. Darunter liegen 107 Itemdateien mit 2.594 Definitionen. Zusätzlich wurden sämtliche Itembeschreibungen und verschachtelten Mechanics nach Welt-, Server-, Plot-, Wildnis-, Biom- und Tageszeitbedingungen durchsucht und mit der Auswertung im Addon abgeglichen.

12 Items haben eine ausdrückliche oder im Code feste Welt-/Plotbindung. Die Absicht jeder Bindung steht in `src/test/resources/item-world-bindings.yml`; der Bestandsintegrationstest liest die tatsächlichen Itemdateien aus dem Pack-Checkout und prüft die echten Loader. Eine neue oder entfernte Bindung ohne Anpassung des geprüften Bestands lässt den Test fehlschlagen.

## Zuordnungen nach Korrektur

| Item-ID | Mechanic | Freigabe / Einschränkung |
|---|---|---|
| `jubi_jade_magnet_talisman` | magnet | Nur `@farmwelt`, zusätzlich außerhalb von Plotgebieten |
| `bp_talisman_magnet` | magnet | Nur `citybuild` / `citybuild-dev`, eigenes/getrustetes Plot |
| `jubi_jade_spawner_pickaxe` | spawnerbreak | Nur `citybuild` / `citybuild-dev`, eigenes/getrustetes Plot, feste Plotgebietsprüfung |
| `jubi_jade_hammer` | bedrockbreak | Nur `citybuild` / `citybuild-dev`, eigenes/getrustetes Plot, feste Plotgebietsprüfung |
| `tauwetter_stab` | block_transform | Nur `citybuild` / `citybuild-dev`, eigenes/getrustetes Plot |
| `frost_stab` | block_transform | Nur `citybuild` / `citybuild-dev`, eigenes/getrustetes Plot |
| `duengerbeutel` | growth | In `@farmwelt` gesperrt; auf Citybuild eigenes/getrustetes Plot |
| `wachstumskugel` | growth | In `@farmwelt` gesperrt; auf Citybuild eigenes/getrustetes Plot |
| `erzpendel` | block_locator | Nur `@farmwelt` |
| `test_magnet_plot` | magnet | Nur `citybuild` / `citybuild-dev`, absichtlich ausschließlich Owner |
| `test_magnet_trusted` | magnet | Nur `citybuild` / `citybuild-dev`, Owner und Trusted |
| `test_inf_rakete_welt` | infinite | Welt `event` und beide Citybuild-Server gesperrt |

Keine dieser Definitionen enthält `worlds.allow_everywhere: true`. Der vorhandene Schalter `trusted_plots: false` am Owner-Testmagneten ist eine beabsichtigte Ausnahme zum Testen, keine unbeabsichtigte Sperre von Trusted.

## Gefundene und behobene Widersprüche

- Tauwetter- und Frost-Stab beschrieben eine Plotbindung, hatten aber keinen Weltfilter. Beide wurden Citybuild zugeordnet. Die Lore nennt nun eigene/getrustete Plots entsprechend der gewünschten allgemeinen Regel.
- Jade-Spawner-Spitzhacke und Jade-Hammer hatten nur die feste Plotgebietsprüfung im Code. Ihre Mechanics lesen jetzt auch den gemeinsamen Welt-/Serverfilter und prüfen die Citybuild-Aktivierung für Spieler und Ziel. Ungültige Filter sperren nur die betroffene Mechanic. Beim Bedrock-Timer und unmittelbar vor dem verzögerten Abbau werden Filter und Rechte erneut geprüft.
- Beide Plot-Testmagnete haben jetzt eine ausdrückliche Serverzuordnung. Die Owner-/Trusted-Testunterscheidung bleibt erhalten.
- Die Weltfilter-Testrakete sperrte nur den Weltordner `plots`, während die produktive Plotwelt `plotworld` heißt. Sie sperrt nun beide Citybuild-Instanzen unabhängig vom Weltordner. Die zusätzliche Sperre `event` bleibt ein exakter Weltname und wird nicht mit dem Server `winter-quest` gleichgesetzt.
- Die Testanleitung behauptete pauschal, alle Testitems liefen überall. Sie erklärt nun die tatsächlichen Ausnahmen und den automatischen Citybuild-Schutz.

## Andere Fundstellen

`sandcastle_crown` hat eine Biombedingung (`DESERT`, `BEACH`); `sanduhr_der_gezeiten` und `sonnenkristall` haben eine Tageszeitbedingung (`day`). Das sind bestehende Bedingungen der Passive-Effect-Mechanic, keine Welt-/Serverfreigaben. Sie passen zu den beschriebenen Effekten und bleiben erhalten.

Die vier `farmfruit_*` sind Zugangs-/Zeititems für die Customfarm und besitzen keine NexoAddon-Weltmechanic. `FarmweltSystem` erkennt diese IDs separat. Sie erhielten keine zusätzliche NexoAddon-Weltbindung. Plot-Gutscheine, UI-Symbole und atmosphärische Begriffe wie „Unterwelt“ oder „Weltenbrecher“ beschreiben ebenfalls keine auswertbare Ortsfreigabe. Dekorative Auren der eingeschränkten Werkzeuge und Ringe wurden nicht mit ihrer Nutzfunktion gleichgesetzt.

Die 19 bereits bekannten doppelten Item-IDs betreffen keine der 12 Welt-/Plotbindungen. Keine betroffene ID wird durch eine zweite Definition überschrieben.

## Abgleich mit Serverdateien

Die Weltordner der acht vorhandenen Serverinstallationen wurden ausschließlich lesend geprüft. Citybuild und Citybuild-Dev enthalten `plotworld`; Farm-, Lobby- und Eventserver verwenden jeweils `world`. Customfarm hat `hub` und `world`, zusätzlich existiert eine Sicherung von `customfarm`. Auf Rifts liegen sogar Ordner namens `plotworld` und `Plots`. Ein vorhandener Ordner beweist keine geladene Plotwelt und keine Citybuild-Identität. Die Freigabe verwendet deshalb weiter ausschließlich die explizite Kennung aus `NexoAddon/server.yml` und bei Plotaktionen die tatsächliche PlotSquared-Abfrage.

`@farmwelt` verbindet die bereits definierten Farmserverkennungen mit `world`, den Farmdimensionen und `customfarm`. `hub` und andere Server mit gleichnamiger `world` werden nicht freigegeben. Sicherungsordner sind keine Selektoren. Die Zuordnungen erfordern keine weiteren lokalen Server-Schalter.

## Reproduzierbare Prüfung

Prüfabschluss am 30.11.2026: `mvn -o -B package` erfolgreich, 1.141 Tests, keine Fehler und keine übersprungenen Tests. Die JAR wurde neu gebaut.

```text
mvn -o -B -Dnexo.items.root=<Pfad zum nexo-pack/items-Verzeichnis> test
```

Ohne Pfadangabe wird der benachbarte Checkout `../!nexo_files/items` verwendet. Fehlt dieser in CI, überspringt JUnit die beiden Dateibestandsprüfungen ausdrücklich; der unabhängige Test ungültiger Werkzeugfilter läuft weiterhin. Der lokale Prüflauf verwendet den echten Checkout.

Die Verhaltensmatrix umfasst 12 Items × 8 Serverkennungen × 8 Weltnamen × 6 Plotzustände = 4.608 Kombinationen. Geprüft werden Owner, Trusted, Besucher, Denied, Straße und unbeanspruchtes Plot. Das ist ein Test der echten Config-Loader mit Bukkit-/PlotSquared-Testdoubles, kein Live-Clienttest. Papers Block-/Soundregistries und die Blockklassifizierung werden dabei kontrolliert bereitgestellt; die Weltfilterparser, übernommenen Limits und Zugriffsentscheidungen bleiben echt.

Dieser Abgleich hat keine Serverdateien geschrieben und keinen Restart oder Reload ausgelöst.
