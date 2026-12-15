# Item-Kategorien

> Gemeinsames Register, das jedem Item eine Kategorie und einen Rang zuordnet; Grundlage für `container_sort` im Modus `category`.

| | |
|---|---|
| **Config-Key** | `plugins/NexoAddon/categories.yml` (kein Item-Key) |
| **Gilt für** | Item (Vanilla und Nexo) |
| **Klasse** | `ItemCategories` (`items/categories/`) |
| **Toggle/Sneak-Verhalten** | keins – wird bei jedem Laden der Item-Mechanics neu gelesen |

## Was macht sie?

Beim Laden der Mechanics liest `ItemConfigUtil` die Datei `categories.yml` (die Standarddatei wird beim ersten Start kopiert). `ItemCategories.rank(Material, nexoId)` liefert pro Item in O(1) den Rang seiner Kategorie; die Zuordnung wird beim Laden einmal aufgelöst, nicht pro Sortierung. Ein Nexo-Item wird **nur** über seine ID eingeordnet, nie über sein Trägermaterial.

## Wann einsetzen?

- Sortierstäbe mit sinnvoller Reihenfolge (Werkzeug, Waffen, Rüstung, Nahrung, …)
- Eigene Nexo-Serien (`nexo:ruby_*`) gemeinsam einordnen
- Künftig weitere Mechanics, die eine Reihenfolge brauchen

## Konfiguration

| Key | Typ | Default | Beschreibung |
|---|---|---|---|
| `categories.<id>.name` | `String` | die ID | Anzeigename |
| `categories.<id>.order` | `int` | Position × 10 | Sortierposition, kleiner zuerst |
| `categories.<id>.entries` | Liste | – | `DIAMOND` / `minecraft:diamond`, Muster `*_PICKAXE`, `tag:logs`, `nexo:ruby`, `nexo:ruby_*` |
| `categories.other` | – | letzte | Fängt alles Übrige; nur `name`/`order` erlaubt (`entries` ist ungültig) |

Vorrang: genauer Eintrag > Muster > Tag; sonst gewinnt die kleinere `order`, danach die Position in der Datei. Ein ungültiger Eintrag (unbekanntes Material/Tag/Nexo-ID, Muster ohne Treffer) verhindert **nur diese Kategorie**; die Konsole nennt den Pfad (`categories.<id>: entries[i]: ...`). Die mitgelieferte Datei wurde auf Paper 26.1.2 + Nexo 1.30 geladen, ohne Warnung.

## Beispiel

Siehe [`ITEM_CATEGORIES_CONFIG_EXAMPLE.yml`](../../src/main/resources/examples/ITEM_CATEGORIES_CONFIG_EXAMPLE.yml) und die mitgelieferte `categories.yml`.

```yaml
categories:
  edelsteine:
    order: 5
    entries: [DIAMOND, EMERALD, "nexo:ruby"]
```

## Hinweise & Besonderheiten

- Änderungen wirken nach Neustart/Reload der Items.
- Muster gegen Nexo-IDs werden gegen die beim Laden bekannten Nexo-Items aufgelöst; später hinzugefügte IDs brauchen einen Reload.
- Vanilla-Muster ignorieren Groß-/Kleinschreibung, Nexo-IDs nicht.
