-- Optional manual import into Lyndara Language, matching the other mechanic language resources.
INSERT INTO `language_messages` (`language_key`, `message_key`, `message_value`) VALUES
('de', 'nexoaddon.mob_capture.unavailable', '<red>Fangsystem derzeit nicht verfügbar.'),
('en', 'nexoaddon.mob_capture.unavailable', '<red>Mob capture is currently unavailable.'),
('de', 'nexoaddon.mob_capture.cooldown', '<red>Der Fangball hat noch Cooldown.'),
('en', 'nexoaddon.mob_capture.cooldown', '<red>This capture ball is on cooldown.'),
('de', 'nexoaddon.mob_capture.target', '<yellow>Klicke zum Freilassen auf die Oberseite eines freien, festen Blocks.'),
('en', 'nexoaddon.mob_capture.target', '<yellow>Right-click the top of a solid block with enough free space.'),
('de', 'nexoaddon.mob_capture.failed', '<red>Aktion nicht abgeschlossen. Ein gespeicherter Fang bleibt gesichert; ungeklärte Vorgänge sind gesperrt.'),
('en', 'nexoaddon.mob_capture.failed', '<red>Action incomplete. Stored captures remain safe; unresolved operations are blocked.'),
('de', 'nexoaddon.mob_capture.miss', '<yellow>Das Wesen ist entkommen.'),
('en', 'nexoaddon.mob_capture.miss', '<yellow>The creature escaped.'),
('de', 'nexoaddon.mob_capture.captured', '<green>Wesen sicher gefangen.'),
('en', 'nexoaddon.mob_capture.captured', '<green>Creature captured safely.'),
('de', 'nexoaddon.mob_capture.released', '<green>Wesen freigelassen. Eine Nutzung abgerechnet.'),
('en', 'nexoaddon.mob_capture.released', '<green>Creature released. One use charged.')
ON DUPLICATE KEY UPDATE `message_value` = VALUES(`message_value`);
