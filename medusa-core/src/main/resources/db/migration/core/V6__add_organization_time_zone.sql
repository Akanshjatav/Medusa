-- The time zone an organization works in, as an IANA ID such as Asia/Kolkata. Business dates,
-- such as stock posting dates, are "today" in this zone. Existing organizations get UTC.
ALTER TABLE organizations ADD COLUMN time_zone varchar(64) NOT NULL DEFAULT 'UTC';
