CREATE TABLE `photo_uploads` (
	`key` text PRIMARY KEY NOT NULL,
	`at` integer NOT NULL
);
--> statement-breakpoint
ALTER TABLE `receipts` ADD `photos` text;
--> statement-breakpoint
-- D93: name the photos each receipt already has (basename of each saved `.../page-N.jpg`) and
-- mark those receipts changed, so this phone sends the names and uploads its photos once.
UPDATE `receipts` SET
	`photos` = (
		SELECT json_group_array(`name`) FROM (
			SELECT replace(`value`, rtrim(`value`, replace(`value`, '/', '')), '') AS `name`
			FROM json_each(`receipts`.`image_paths`)
			WHERE `value` LIKE '%/page-%.jpg'
			ORDER BY `value`
		)
	),
	`updated_at` = `updated_at` + 1
WHERE `deleted_at` IS NULL
	AND json_valid(`image_paths`)
	AND EXISTS (SELECT 1 FROM json_each(`receipts`.`image_paths`) WHERE `value` LIKE '%/page-%.jpg');
--> statement-breakpoint
-- Re-send every receipt once; the server keeps only the ones that are newer (the ones above).
UPDATE `sync_state` SET `value` = '0' WHERE `key` = 'push_mark';
