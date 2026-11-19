-- Manuell wie container_sort_languages.sql in die Lyndara-Language-Datenbank importieren.
INSERT INTO `language_messages` (`language_key`, `message_key`, `message_value`) VALUES
('de', 'nexoaddon.mob_pull.denied', '<red>Dieses Wesen darfst du nicht heranziehen.'),
('en', 'nexoaddon.mob_pull.denied', '<red>You cannot pull this creature.'),
('de', 'nexoaddon.mob_pull.empty', '<red>Keine Nutzungen mehr verfügbar.'),
('en', 'nexoaddon.mob_pull.empty', '<red>No uses remaining.'),
('de', 'nexoaddon.mob_pull.cooldown', '<red>Noch <bold>{0}s</bold> Cooldown!'),
('en', 'nexoaddon.mob_pull.cooldown', '<red>Cooldown: <bold>{0}s</bold> remaining!')
ON DUPLICATE KEY UPDATE `message_value` = VALUES(`message_value`);
