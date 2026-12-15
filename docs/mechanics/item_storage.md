# Item Storage

> Ein Item, das beim Rechtsklick ein eigenes Inventar öffnet; der Inhalt wandert mit dem Item (z. B. Beutel, Erzbeutel).

| | |
|---|---|
| **Config-Key** | `Mechanics.item_storage` |
| **Gilt für** | Item |
| **Listener-Klasse** | `ItemStorageListener` (`items/storage/`), Service `ItemStorage` |
| **Toggle/Sneak-Verhalten** | `open_trigger: right_click` (Default) oder `shift_right_click` |

## Was macht sie?

Rechtsklick in der Haupthand öffnet eine Truhen-Ansicht mit `slots` Plätzen. Der Inhalt liegt im PersistentDataContainer des Items als Byte-Array (`ItemStack.serializeItemsAsBytes`, Key `nexoaddon:storage`, Formatversion `nexoaddon:storage_v` = 1). Das Format kennt ausschließlich `ItemStorageCodec`. Das Item wird automatisch einzigartig (`uniqueid`) und nie platziert, gegessen oder benutzt. Andere Mechanics (der [Magnet](magnet.md) mit `collect: storage`) legen über `ItemStorage.insert(player, stack)` Items hinein.

## Wann einsetzen?

- Beutel/Rucksack-Items mit eigenem Platz
- Spezialbeutel mit `filter` (z. B. nur Erze), gefüllt per Magnet
- Premium-Items mit begrenzten Öffnungen (`uses`)

## Konfiguration

| Key | Typ | Default | Beschreibung |
|---|---|---|---|
| `Mechanics.item_storage.slots` | `int` | `27` | Vielfaches von 9, 9–54 (Chest-Reihen; ein Wert wie 10 wird abgelehnt) |
| `...title` | MiniMessage | `<dark_gray>Speicher` | Titel der Ansicht |
| `...open_trigger` | `String` | `right_click` | `right_click` oder `shift_right_click` |
| `...filter` | Abschnitt | keiner | Wie [`drop_filter`](magnet.md): `mode: allowlist/denylist`, `items: [...]`; gilt beim Hineinlegen und für den Magneten |
| `...permission` | `String` | keine | Zusätzliche Permission |
| `...uses`, `worlds`, `requires` | – | unbeschränkt | [MechanicLimits](../_limits.md). `uses.on_empty` **muss `keep`** sein (sonst würde der Inhalt mit dem Item zerstört, die Mechanic lädt nicht). Eine Nutzung wird erst abgezogen, wenn die Ansicht wirklich geöffnet ist |

Texte (`nexoaddon.item_storage.*`) stehen in `languages.sql`.

## Beispiel

Vollständig: [`ITEM_STORAGE_CONFIG_EXAMPLE.yml`](../../src/main/resources/examples/ITEM_STORAGE_CONFIG_EXAMPLE.yml).

```yaml
test_erzbeutel:
  material: PAPER
  Components: { max_stack_size: 1 }
  Mechanics:
    item_storage:
      slots: 54
      open_trigger: shift_right_click
      filter: { mode: allowlist, items: [COAL, IRON_INGOT, DIAMOND] }
      uses: { max: 100, on_empty: keep }
```

## Hinweise & Besonderheiten

**Dupe-Schutz**
- Pro Item-UUID höchstens eine offene Ansicht; ein zweiter Öffner erhält „gerade geöffnet“.
- Solange eine Ansicht offen ist, kann **kein** Speicher-Item bewegt werden: gesperrt sind alle Klicktypen (Shift, Zahlentaste, Nebenhand-Tausch, Doppelklick, Drop, Drag) mit einem Speicher-Item als Ziel, Quelle, Cursor, Hotbar- oder Nebenhand-Item.
- Das Item wird beim Laden auf Stapelgröße 1 gesetzt (ein gemeinsamer Stack würde sich beim Teilen duplizieren). Existiert dieselbe UUID trotzdem zweimal (Kreativ-Klon, andere Plugins), werden **beide** Items nicht geöffnet und nicht befüllt.
- Keine Verschachtelung: Speicher-Items sowie Shulker/Bündel, die eines enthalten, werden nicht hineingelegt.
- Verlässt das Item den Slot (Wegwerfen, Tod, Wegnehmen durch andere Mechanics), schließt die Ansicht. Der Inhalt wird bei Schließen, Wegwerfen, Tod, Quit und `onDisable` ins Item zurückgeschrieben; beim Tod auch in die Drop-Kopie.
- Der Zustand im Speicher existiert nur zwischen einer Änderung und dem Zurückschreiben im nächsten Tick (höchstens ein PDC-Schreibvorgang je Tick und Spieler) und wird danach verworfen, sodass kein veralteter Stand ein verschobenes Item überschreibt. Kein Idle-Task.
- Nicht lesbarer Inhalt (unbekannte Version, beschädigt, mehr Slots als erlaubt) wird **nie überschrieben**; das Item öffnet nicht und der Spieler bekommt eine Meldung.
- Nur der Haupt-/Region-Thread des Spielers greift zu.

**Grenzen**
- Verkleinert man `slots` nachträglich, bleibt die Ansicht für bereits gespeicherte Items so groß wie nötig (nie Verlust).
- Der Inhalt ist Teil der Item-Daten und geht bei jeder Inventarsynchronisierung mit zum Client; ein voller Speicher mit vielen verzauberten Items kann je nach Inhalt einige 10 KB groß werden (54 verzauberte Schwerter ≈ 12,8 KB gemessen).
- Im Kreativmodus kann ein Spieler Items per Mittelklick klonen: das erzeugt eine Kopie mit gleicher UUID und Inhalt. Kreativ-Zugriff gilt als Admin-Recht.
- **Rechtsklick-Konflikte:** Der [Magnet](magnet.md) schaltet bei Rechtsklick um. Trägt dasselbe Item beides, geht das nur mit `open_trigger: shift_right_click`: Shift + Rechtsklick öffnet dann das Lager und lässt den Magneten unberührt, ein normaler Rechtsklick schaltet ihn um. Mit `open_trigger: right_click` kollidieren beide. Gleiches gilt für Timber, VeinMiner, BigMining (Rechtsklick-Aktionen auf Blöcke): `open_trigger: shift_right_click` vermeidet den Konflikt.
