ALTER TABLE `receipts` ADD `transfer_fee` integer;--> statement-breakpoint
ALTER TABLE `receipts` ADD `received_amount` integer;--> statement-breakpoint
ALTER TABLE `receipts` ADD `received_currency` text;--> statement-breakpoint
ALTER TABLE `receipts` ADD `valid_from` text;--> statement-breakpoint
ALTER TABLE `receipts` ADD `valid_until` text;