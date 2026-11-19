# mob_capture – Verifikation vom 19.11.2026

## Modul-Build

`mvn -o -B clean verify`, JDK 25.0.3, Compiler-Release 21:

```text
Tests run: 328, Failures: 0, Errors: 0, Skipped: 0
BUILD SUCCESS
Finished at: 2026-11-19T12:18:58+01:00
```

33 neue automatisierte Tests. SQL-Tests führen echte H2-Transaktionen im MySQL-Modus aus; Weltaktionen, Itemmetadaten und private Lyndara-API-Verträge werden darin simuliert. Keine dieser Simulationen wird als produktiver Netzwerk-/Plugin-Test gewertet.

Artefakt: `target/NexoAddon-1.17.0.jar`.

SHA-256: `D92724E28984CA668D3BC9D77ACFDA0207576F6048DF65F77BAD04363F76C461`.

## Zwei echte Paper-Prozesse

Separate lokale JVMs mit Paper `26.1.2-74-ver/26.1.2@e4e17fc`, echtem ModelEngine `R4.2.0`, H2-TCP und den produktiven `CaptureStore`, `CaptureService`, `CapturePayload` und `ModelEngineCapture`-Klassen. Keine Mock-Welten oder Mock-Entities in dieser Probe. Ports ausschließlich localhost: 29181/29182, Datenbank 19192. Ein lokal vorhandener Blueprint wurde als Prüfasset benutzt und wird nicht mit dem Repository verteilt.

Auszug aus den tatsächlichen Serverlogs:

```text
[12:15:21] PROBE source snapshot and removal confirmed
[12:15:25] PROBE native ModelEngine binding/scale/tint/shadow/base visibility restored
[12:15:25] PROBE backend=a won=true uuid=113f5ec9-4b1a-4643-b314-ff9a44e3d847
[12:15:26] PROBE backend=b won=false uuid=de575de0-806c-4f04-bad7-c4c1fbf6a4cd
[12:15:26] PROBE missing ModelEngine blueprint rejected before spawn
[12:15:27] PROBE actual spawn cancellation and interrupted release cleanup passed
[12:15:27] PROBE PASS two real Paper processes; one spawn; last use; PDC/NBT;
           spawn cancellation; interrupted release recovery; model=balloon-black
```

`a=true b=false`: genau ein Gewinner; terminaler Fangzustand `RELEASED`, Restnutzungen von 1 auf 0. Wiederholung desselben Requests auf beiden Prozessen bleibt ohne zweiten Spawn. Echte Sheep-NBT-Roundtrips prüfen Name, Gesundheit, Alter/Alterslock, Farbe, Ausrüstung und Entity-PDC. ItemStack-Bytes werden von Prozess A geschrieben und von B gelesen, einschließlich Fang-ID und Stackgröße 1. Ein echter `CreatureSpawnEvent` wird abgebrochen; der Fang bleibt nutzbar. Ein weiterer Vorgang wird nach tatsächlichem Spawn/Anbindung/Save vor dem terminalen SQL-Commit unterbrochen: Übernahme wird verweigert, anschließend wird die echte Entity mitsamt Modell entfernt und der Versuch nach Speicherung als fehlgeschlagen abgeschlossen.

Beide abschließenden Prüfserver fuhren über die `STOP`-Datei um 12:16:59/12:17:00 regulär herunter. Die letzte Änderung danach betrifft ausschließlich zusätzliche Profilvalidierung für Item-ID-Länge und Jobnamen; die erneut vollständig geprüften Journal-/Payload-/Service-/ME-Klassen sind unverändert.

Lokale vollständige Probenlogs: `C:\temp\nexo-mob-capture-probe-20261119-final\a\logs\latest.log` und entsprechender Pfad unter `b`. Buildlog: `logs/mob-capture-verify.log`. Reproduktion und genaue Abgrenzung stehen in [mob_capture.md](../mechanics/mob_capture.md).

## Offen im vollständigen Lyndara-Staging

Die isolierte Probe lädt **keine** Spieler, Nexo, DBM, HuskSync, PlotGUI, WorldGuard oder Rifts. Deren Quell-/API-Verträge wurden geprüft, aber echte Itemupdates, Handel, Proxy-Serverwechsel, Schutz-/Cap-Eventreihenfolge und MySQL-/DBM-Verbindungsverluste benötigen den vollständigen Verbund. Kein harter Stromausfall mit Dateisystemrollback wurde simuliert; Unterbrechungen erfolgen an kontrollierten Protokollgrenzen. Die Grenzen von `World.save()` und das manuelle Recovery-Verfahren sind ausdrücklich dokumentiert. Mythic-verwaltete aktive Lebenszyklen und Folia werden nicht als unterstützt ausgewiesen.
