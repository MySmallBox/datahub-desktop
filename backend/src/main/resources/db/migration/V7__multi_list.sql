CREATE TABLE sys_list_layout_new (
    id             TEXT PRIMARY KEY,
    table_id       TEXT NOT NULL REFERENCES sys_data_table(id),
    list_code      TEXT NOT NULL DEFAULT 'DEFAULT',
    list_name      TEXT NOT NULL DEFAULT '默认列表',
    page_size      INTEGER NOT NULL DEFAULT 20,
    default_sort   TEXT,
    keyword_fields TEXT,
    button_config  TEXT,
    create_time    TEXT NOT NULL,
    update_time    TEXT NOT NULL
);

INSERT INTO sys_list_layout_new
    (id, table_id, list_code, list_name, page_size, default_sort, keyword_fields, button_config, create_time, update_time)
SELECT id, table_id, 'DEFAULT', '默认列表', page_size, default_sort, keyword_fields, button_config, create_time, update_time
FROM sys_list_layout;

CREATE TABLE sys_list_layout_item_new (
    id                  TEXT PRIMARY KEY,
    layout_id           TEXT NOT NULL REFERENCES sys_list_layout_new(id),
    field_id            TEXT NOT NULL REFERENCES sys_data_field(id),
    sort_no             INTEGER NOT NULL DEFAULT 0,
    width               INTEGER,
    align               TEXT NOT NULL DEFAULT 'left',
    fixed               TEXT,
    sortable            INTEGER NOT NULL DEFAULT 1,
    visible             INTEGER NOT NULL DEFAULT 1,
    is_query            INTEGER NOT NULL DEFAULT 0,
    query_operator      TEXT,
    query_sort_no       INTEGER NOT NULL DEFAULT 0,
    query_width         INTEGER,
    default_query_value TEXT,
    display_field_code  TEXT,
    UNIQUE (layout_id, field_id)
);

INSERT INTO sys_list_layout_item_new
    (id, layout_id, field_id, sort_no, width, align, fixed, sortable, visible, is_query,
     query_operator, query_sort_no, query_width, default_query_value, display_field_code)
SELECT id, layout_id, field_id, sort_no, width, align, fixed, sortable, visible, is_query,
       query_operator, query_sort_no, query_width, default_query_value, display_field_code
FROM sys_list_layout_item;

DROP TABLE sys_list_layout_item;
DROP TABLE sys_list_layout;
ALTER TABLE sys_list_layout_new RENAME TO sys_list_layout;
ALTER TABLE sys_list_layout_item_new RENAME TO sys_list_layout_item;

CREATE UNIQUE INDEX uk_list_layout_table_list ON sys_list_layout(table_id, list_code);
CREATE INDEX idx_list_item_layout ON sys_list_layout_item(layout_id);

ALTER TABLE sys_table_button ADD COLUMN list_code TEXT NOT NULL DEFAULT 'DEFAULT';
CREATE INDEX idx_button_table_list ON sys_table_button(table_id, list_code);
