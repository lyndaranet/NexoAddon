Added
* Item Seal: Seal items that are applied by dragging them onto a target item in any inventory (left click or shift + left click, like a repair kit). Seal types are extensible; "break_guard" keeps a configurable amount of durability instead of letting the item break, "soulbound" returns the item after death and respawn. Charges, maximum charges, XP cost, target filters (materials, Nexo items, categories), lore line, sounds, messages and uses/worlds/requires are configurable per seal.
* Builder Wand: Right click on a block face places several blocks of the clicked kind from the inventory. Modes "surface", "line" and "row" can be switched by click, with block state copying, a particle preview only the holder can see, a time-limited undo, per-block or per-activation uses and an allow/deny list for source blocks.
* Random Place: A building dice that places a random block from a weighted palette (hotbar, one inventory row or a fixed list, Vanilla and Nexo blocks) next to the clicked face, with player-based orientation, random rotation, repeat avoidance and the placing sound of the block.
* Area Plant: Sowing glove and sapling bag. Right click on soil plants seeds or saplings from the inventory in a square, with radius, grid spacing, height tolerance, selectable seed source (offhand, first hotbar seed, mixed), optional tilling and a configurable plant table that also supports Nexo seeds. Can be combined with Area Harvest and Auto Replant on one item.
* Measure: Measuring wand with two configurable click points, live measures to the aimed block, action bar and chat summary (size, volume, area, distance, optional block count) and a particle frame visible only to the holder. It never changes the world.
* Placement service: Shared building block for multi-block placement with per-position protection and entity checks, a cancellable multi-place event, material debit only after a block is confirmed, creative handling and optional block logging.
* Language keys: German and English texts for all new mechanics, with per-item message overrides.
Changed
* Special Sponge and Area Harvest: The right-click conflict checks now also reject Builder Wand, Random Place and (for Special Sponge) Area Plant on the same item.
* Area Harvest and Auto Replant documentation: Added a cross reference to Area Plant.
* Durability: Dash, Glass Breaker, Grappling Hook, Spider Man and Wide Hoe now respect an item's own maximum durability and leave unbreakable or non-damageable items untouched.
* Builder Wand undo: Blocks that were modified after placing, such as completed double slabs, are no longer removed.
* Performance: Magnet and wall climbing skip needless inventory lookups, and block auras run on a single synchronous timer.
* Internal cleanup: Duplicate helper code merged, unused classes removed, imports and indentation unified.
Removed
* Unused code: Two classes and two methods without any caller.
