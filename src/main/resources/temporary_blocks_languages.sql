INSERT INTO `language_messages` (`language_key`, `message_key`, `message_value`) VALUES
('de', 'nexoaddon.temporary_blocks.success', '<green>{0} temporäre Blöcke gesetzt.'),
('en', 'nexoaddon.temporary_blocks.success', '<green>Placed {0} temporary blocks.'),
('de', 'nexoaddon.temporary_blocks.empty', '<red>Keine Nutzungen mehr verfügbar.'),
('en', 'nexoaddon.temporary_blocks.empty', '<red>No uses remaining.'),
('de', 'nexoaddon.temporary_blocks.cooldown', '<red>Noch <bold>{0}s</bold> Cooldown!'),
('en', 'nexoaddon.temporary_blocks.cooldown', '<red>Cooldown: <bold>{0}s</bold> remaining!')
ON DUPLICATE KEY UPDATE `message_value` = VALUES(`message_value`);
