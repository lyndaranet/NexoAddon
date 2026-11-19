-- Manuell wie container_sort_languages.sql in die Lyndara-Language-Datenbank importieren.
INSERT INTO `language_messages` (`language_key`, `message_key`, `message_value`) VALUES
('de', 'nexoaddon.block_state.success', '<green>Blockzustand geändert.'),
('en', 'nexoaddon.block_state.success', '<green>Block state changed.'),
('de', 'nexoaddon.block_state.denied', '<red>Du darfst diesen Blockzustand nicht ändern.'),
('en', 'nexoaddon.block_state.denied', '<red>You cannot change this block state.'),
('de', 'nexoaddon.block_state.changed', '<yellow>Der Block oder das Item wurde verändert. Bitte erneut versuchen.'),
('en', 'nexoaddon.block_state.changed', '<yellow>The block or item changed. Please try again.'),
('de', 'nexoaddon.block_state.empty', '<red>Keine Nutzungen mehr verfügbar.'),
('en', 'nexoaddon.block_state.empty', '<red>No uses remaining.'),
('de', 'nexoaddon.block_state.cooldown', '<red>Noch <bold>{0}s</bold> Cooldown!'),
('en', 'nexoaddon.block_state.cooldown', '<red>Cooldown: <bold>{0}s</bold> remaining!')
ON DUPLICATE KEY UPDATE `message_value` = VALUES(`message_value`);
