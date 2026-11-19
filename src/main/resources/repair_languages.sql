-- Wie container_sort_languages.sql: manuell in Lyndaras Language-Datenbank importieren.
INSERT INTO `language_messages` (`language_key`, `message_key`, `message_value`) VALUES
('de', 'nexoaddon.repair.not_enough_xp', '<red>Du brauchst {0} Erfahrungspunkte.'),
('en', 'nexoaddon.repair.not_enough_xp', '<red>You need {0} experience points.'),
('de', 'nexoaddon.repair.empty', '<red>Keine Nutzungen mehr verfügbar.'),
('en', 'nexoaddon.repair.empty', '<red>No uses remaining.'),
('de', 'nexoaddon.repair.cooldown', '<red>Noch <bold>{0}s</bold> Cooldown!'),
('en', 'nexoaddon.repair.cooldown', '<red>Cooldown: <bold>{0}s</bold> remaining!')
ON DUPLICATE KEY UPDATE `message_value` = VALUES(`message_value`);
