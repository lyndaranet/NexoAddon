# Job Boost

> Erhöht XP, Job-Geld und/oder die Perk-Chance des Lyndara-JobSystems, solange das Item im konfigurierten Slot liegt (z. B. Erdspalter-Schaufel für den Gräber).

| | |
|---|---|
| **Config-Key** | `Mechanics.job_boost` |
| **Gilt für** | Item |
| **Listener-Klasse** | kein Bukkit-Listener: `JobBoostMechanic` hängt über `JobSystemHook` an `JobRewardEvent` und `JobPerkRollEvent` des JobSystems |
| **Toggle/Sneak-Verhalten** | Immer aktiv, solange das Item im `slot` liegt |

## Was macht sie?

Vor jeder Job-Belohnung feuert das JobSystem das `JobRewardEvent`, vor jedem Wurf des Start-Perks das `JobPerkRollEvent`. NexoAddon prüft die Items des Spielers (Haupthand, Nebenhand, Rüstung), sammelt alle passenden `job_boost`-Items und multipliziert die Faktoren des Events. Ein Item passt, wenn Slot, Job, Welt, Mindestlevel, `action_filter` und `block_filter` stimmen. Mehrere Items werden nach `stack_mode` zusammengerechnet (siehe unten), das JobSystem begrenzt das Ergebnis zusätzlich.

## Wann einsetzen?

- Werkzeug-Stufen für einen Beruf (Erdspalter-Schaufel 1 bis 3 mit steigenden Faktoren)
- Accessoire in der Nebenhand oder im Rüstungsslot, das einen Beruf stärkt
- Boost nur für bestimmte Blöcke oder Aktionen, z. B. nur Erde, Sand und Kies
- Boost, der erst ab einem Berufslevel oder Prestige wirkt (`min_level`, `min_prestige`)

## Konfiguration

| Key | Typ | Default | Beschreibung |
|---|---|---|---|
| `Mechanics.job_boost.slot` | `String` | `mainhand` | Wo das Item liegen muss: `mainhand`, `offhand`, `armor_head`, `armor_chest`, `armor_legs`, `armor_feet` oder `any` (irgendein Ausrüstungsslot, nicht das ganze Inventar). Ungültig: Mechanic lädt nicht (Warnung) |
| `Mechanics.job_boost.job` | `String` oder `List<String>` | `any` | Job-ID des JobSystems oder `any`. Erlaubt sind der Enum-Name (`DIGGER`, `FURNITURE_MAKER`) und der deutsche Anzeigename ohne Umlaute (`graeber`, `moebelmacher`), Groß-/Kleinschreibung egal. Ohne einen gültigen Job lädt die Mechanic nicht |
| `Mechanics.job_boost.xp_multiplier` | `double` | `1.0` | Faktor auf Aktions-XP (`1.5` = +50 %). Mindestens `1.0` |
| `Mechanics.job_boost.money_multiplier` | `double` | `1.0` | Faktor auf Aktions-Coins (`1.15` = +15 %). Mindestens `1.0` |
| `Mechanics.job_boost.perk_chance_multiplier` | `double` | `1.0` | Faktor auf die Chance des Start-Perks des Jobs (z. B. Extra-Erzdrop). Mindestens `1.0`. Sind alle drei Faktoren `1.0`, lädt die Mechanic nicht (Warnung) |
| `Mechanics.job_boost.min_level` | `int` | `1` | Boost wirkt erst ab diesem Level im geboosteten Job (bei genau `min_prestige`; höheres Prestige erfüllt jedes Level) |
| `Mechanics.job_boost.min_prestige` | `int` | `0` | Boost wirkt erst ab diesem Prestige im geboosteten Job |
| `Mechanics.job_boost.block_filter` | `List<String>` | leer | Boost nur beim Abbau dieser Blöcke; Vanilla-Material oder Nexo-ID. Leer = jeder Block und jede Aktion. Ist die Liste gesetzt, aber ohne gültigen Eintrag, lädt die Mechanic nicht. Perk-Würfe haben keinen Block: mit `block_filter` wirkt `perk_chance_multiplier` nicht |
| `Mechanics.job_boost.action_filter` | `List<String>` | leer | Boost nur für diese Aktions-Keys des JobSystems (z. B. `BREAK_DIRT`, `BREAK_SAND`). Leer = alle |
| `Mechanics.job_boost.stack_mode` | `String` | `highest` | `highest` oder `sum`, siehe Stacking. Ungültig: Mechanic lädt nicht (Warnung) |
| `Mechanics.job_boost.cap` | `double` | `2.0` | Obergrenze des Gesamtfaktors im Modus `sum` (mindestens `1.0`) |
| `Mechanics.job_boost.worlds.*` | – | – | Weltbeschränkung, siehe [_limits.md](../_limits.md) |
| `Mechanics.job_boost.requires.*` | – | – | Zusätzliche feste Job-Voraussetzung, siehe [_limits.md](../_limits.md). Für „Level im geboosteten Job“ besser `min_level` |

> Nur die Keys, die der Loader tatsächlich liest (`ItemConfigUtil.java`, `loadJobBoostMechanic`). `uses` wird von dieser Mechanic nicht ausgewertet.

## Stacking

Gerechnet wird pro Spieler und je Faktor (XP, Geld und Perk-Chance getrennt):

- **`highest`:** Alle Items mit diesem Modus konkurrieren, nur der höchste Faktor zählt.
- **`sum`:** Die Boni (`Faktor - 1`) aller Items mit diesem Modus werden addiert und auf den niedrigsten `cap` der beteiligten Items begrenzt. Beispiel: 1.5 + 1.4 ergibt `1 + 0.5 + 0.4 = 1.9`.
- Gibt es beide Gruppen, zählt der höhere der beiden Werte, nie beide zusammen.
- Dasselbe Nexo-Item in zwei Slots (z. B. Haupt- und Nebenhand) zählt nur einmal.

## Beispiel

Die drei Stufen sind vorerst getrennte Items mit steigenden Faktoren:

```yaml
erdspalter_schaufel_1:
  material: IRON_SHOVEL
  Mechanics:
    job_boost:
      slot: mainhand
      job: graeber
      xp_multiplier: 1.75
      money_multiplier: 1.15
      block_filter: [DIRT, GRASS_BLOCK, SAND, GRAVEL]
      stack_mode: highest

erdspalter_schaufel_2:
  material: DIAMOND_SHOVEL
  Mechanics:
    job_boost:
      slot: mainhand
      job: graeber
      xp_multiplier: 2.0
      money_multiplier: 1.25
      min_level: 10
      block_filter: [DIRT, GRASS_BLOCK, SAND, GRAVEL]
      stack_mode: highest
```

Accessoire für alle Jobs, addierend, nur in der Farmwelt, mit Perk-Bonus:

```yaml
glueckskleeblatt:
  material: PAPER
  Mechanics:
    job_boost:
      slot: offhand
      job: any
      xp_multiplier: 1.2
      perk_chance_multiplier: 1.5
      stack_mode: sum
      cap: 1.5
      worlds:
        allow: [farmwelt]
```

## Abhängigkeit vom JobSystem

- **Soft-Dependency:** NexoAddon läuft auch ohne JobSystem. Dann steht beim Start `JobSystem not found - job mechanics ... stay inactive.`, die Items bleiben normale Items und tun nichts. In `paper-plugin.yml` ist `JobSystem` als optionale Dependency (`load: BEFORE`) eingetragen.
- **Keine Compile-Abhängigkeit:** Das JobSystem ist privat. NexoAddon liest die Klassen aus `net.lyndara.jobsystem.api` per Reflection (`JobSystemHook`). Ist das JobSystem zu alt und hat die API nicht, bleibt die Mechanic inaktiv und es steht eine Warnung im Log.
- **Was das JobSystem liefert:** Das `JobRewardEvent` feuert auf dem Main-Thread vor jeder Belohnung einer echten Spieler-Aktion (Abbau, Kill, Fang, Craft, ...) mit Spieler, Job, Aktions-Key, Aktionstyp, Ziel, Block und Basiswerten. Über `multiplyXp(double)` und `multiplyMoney(double)` skalieren Fremd-Plugins die Belohnung. Das `JobPerkRollEvent` skaliert die Chance des Start-Perks. Die Level-Abfrage (`min_level`) läuft über die `JobsApi`.
- **Was das JobSystem erzwingt:** Faktoren werden auf `0 .. rewardEventMaxMultiplier` begrenzt (DB-Setting, Default `5.0`; `1.0` schaltet alle Boosts ab, Änderung per `/jobadmin setting set rewardEventMaxMultiplier <wert>`), die Perk-Chance nie über 100 %. Ungültige Werte (NaN, negativ) zählen als `1.0`. Wirft ein Listener eine Exception, bekommt der Spieler die normale Belohnung.
- **Was nicht geboostet wird:** Tagesauftrags-Belohnungen, Level-Up-Coins, Perk-Boni und Admin-Befehle (kein `JobRewardEvent`).
- **Spielerdaten nicht geladen:** Direkt nach dem Join, bevor das JobSystem die Daten geladen hat, ist `min_level`/`min_prestige` nicht erfüllt. Ohne diese Keys gilt der Boost sofort, es gibt dann aber auch noch keine Belohnung.

## Hinweise & Besonderheiten

- **Geld-Faktor:** Er wirkt auf die Aktions-Coins vor Prestige-Multiplikator und Nachfrage-Faktor. Auszahlung bleibt die stündliche Sammelauszahlung des JobSystems.
- **Tägliche Coin-Budgets:** Ein Boost verbraucht nicht mehr vom Budget (z. B. beim Taucher), er erhöht nur die Coins pro gezählter Aktion.
- **Anti-Abuse des JobSystems gilt weiter:** AFK, vom Spieler platzierte Blöcke, Spielmodus. Der Boost kann keine Belohnung erzeugen, die es ohne ihn nicht gäbe.
- **`block_filter` und Mapping:** Es gilt der echte abgebaute Block (`GRASS_BLOCK` im Filter trifft Grasblöcke, obwohl das JobSystem sie als Ziel `DIRT` zählt). Nexo-Custom-Blöcke werden nur über ihre Nexo-ID erkannt. Das JobSystem zahlt für Nexo-Blöcke nur, wenn es für sie Zeilen `BREAK_NEXO_<ID>` in `job_xp_config` gibt (siehe `seeds/nexo_block_examples.sql` im JobSystem).
- **Area Mining, Timber, VeinMiner:** Ihre Zusatzblöcke feuern kein `BlockBreakEvent`, zählen im JobSystem nicht und werden deshalb auch nicht geboostet. Nur der abgebaute Hauptblock zählt.
- **Mehrere Plugins:** Wirken mehrere Plugins auf das Event, multiplizieren sich ihre Faktoren, danach greift die Obergrenze des JobSystems.
- **Job-Namen:** Eine unbekannte Job-ID wird beim Laden gemeldet, wenn das JobSystem zu diesem Zeitpunkt aktiv ist.
