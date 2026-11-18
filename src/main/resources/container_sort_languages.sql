-- Lyndara Language, wie virtual-storage: manuell in die Language-Datenbank importieren.
INSERT INTO `language_messages` (`language_key`, `message_key`, `message_value`) VALUES
('de', 'nexoaddon.container_sort.success', '<green>Container sortiert.'),
('en', 'nexoaddon.container_sort.success', '<green>Container sorted.'),
('de', 'nexoaddon.container_sort.unchanged', '<gray>Der Container ist bereits sortiert.'),
('en', 'nexoaddon.container_sort.unchanged', '<gray>The container is already sorted.'),
('de', 'nexoaddon.container_sort.denied', '<red>Du darfst diesen Container nicht sortieren.'),
('en', 'nexoaddon.container_sort.denied', '<red>You cannot sort this container.'),
('de', 'nexoaddon.container_sort.changed', '<yellow>Der Container wurde verändert. Bitte erneut versuchen.'),
('en', 'nexoaddon.container_sort.changed', '<yellow>The container changed. Please try again.'),
('de', 'nexoaddon.container_sort.empty', '<red>Keine Nutzungen mehr verfügbar.'),
('en', 'nexoaddon.container_sort.empty', '<red>No uses remaining.'),
('de', 'nexoaddon.container_sort.cooldown', '<red>Noch <bold>{0}s</bold> Cooldown!'),
('en', 'nexoaddon.container_sort.cooldown', '<red>Cooldown: <bold>{0}s</bold> remaining!')
ON DUPLICATE KEY UPDATE `message_value` = VALUES(`message_value`);
