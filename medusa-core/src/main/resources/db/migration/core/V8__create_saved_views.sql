-- Saved views of lists (decision 33): a name and the list's filters, sorting and columns as JSON.
-- A view belongs to one organization. It is personal, or shared with everyone in the organization.
-- The platform does not know what the settings mean: the page that saved them reads them back.
CREATE TABLE saved_views (
    id              uuid          PRIMARY KEY,
    organization_id uuid          NOT NULL REFERENCES organizations (id),
    list_key        varchar(100)  NOT NULL,
    owner_id        uuid          NOT NULL REFERENCES users (id),
    name            varchar(100)  NOT NULL,
    shared          boolean       NOT NULL,
    settings        jsonb         NOT NULL,
    created_at      timestamptz   NOT NULL,
    updated_at      timestamptz   NOT NULL,
    CONSTRAINT ck_saved_views_settings
        CHECK (jsonb_typeof(settings) = 'object' AND octet_length(settings::text) <= 8192)
);
-- Names are unique among a person's own views and among the shared views of a list.
CREATE UNIQUE INDEX uq_saved_views_personal
    ON saved_views (organization_id, list_key, owner_id, lower(name)) WHERE NOT shared;
CREATE UNIQUE INDEX uq_saved_views_shared
    ON saved_views (organization_id, list_key, lower(name)) WHERE shared;
