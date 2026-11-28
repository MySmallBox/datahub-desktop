CREATE TABLE sys_saved_filter (
    id           TEXT PRIMARY KEY,
    table_id     TEXT NOT NULL REFERENCES sys_data_table(id) ON DELETE CASCADE,
    list_code    TEXT NOT NULL DEFAULT 'DEFAULT',
    name         TEXT NOT NULL,
    request_json TEXT NOT NULL,
    create_time  TEXT NOT NULL,
    update_time  TEXT NOT NULL,
    UNIQUE(table_id, list_code, name)
);

CREATE INDEX idx_saved_filter_table_list ON sys_saved_filter(table_id, list_code);
