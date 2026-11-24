-- DataHub Desktop 系统元数据表初始化（依据 docs/DATABASE.md）

CREATE TABLE sys_data_table (
    id            TEXT PRIMARY KEY,
    table_name    TEXT NOT NULL,
    table_code    TEXT NOT NULL UNIQUE,
    physical_name TEXT NOT NULL UNIQUE,
    description   TEXT,
    status        INTEGER NOT NULL DEFAULT 1,
    create_time   TEXT NOT NULL,
    update_time   TEXT NOT NULL
);

CREATE TABLE sys_data_field (
    id            TEXT PRIMARY KEY,
    table_id      TEXT NOT NULL REFERENCES sys_data_table(id),
    field_name    TEXT NOT NULL,
    field_code    TEXT NOT NULL,
    description   TEXT,
    field_type    TEXT NOT NULL,
    is_required   INTEGER NOT NULL DEFAULT 0,
    is_unique     INTEGER NOT NULL DEFAULT 0,
    default_value TEXT,
    status        INTEGER NOT NULL DEFAULT 1,
    sort_no       INTEGER NOT NULL DEFAULT 0,
    is_system     INTEGER NOT NULL DEFAULT 0,
    config        TEXT,
    create_time   TEXT NOT NULL,
    update_time   TEXT NOT NULL,
    UNIQUE (table_id, field_code)
);
CREATE INDEX idx_field_table ON sys_data_field(table_id);

CREATE TABLE sys_data_relation (
    id               TEXT PRIMARY KEY,
    field_id         TEXT NOT NULL UNIQUE REFERENCES sys_data_field(id),
    target_table_id  TEXT NOT NULL REFERENCES sys_data_table(id),
    target_field_id  TEXT NOT NULL REFERENCES sys_data_field(id),
    display_field_id TEXT NOT NULL REFERENCES sys_data_field(id),
    list_field_ids   TEXT,
    search_field_ids TEXT,
    on_delete        TEXT NOT NULL DEFAULT 'RESTRICT',
    create_time      TEXT NOT NULL,
    update_time      TEXT NOT NULL
);

CREATE TABLE sys_data_index (
    id          TEXT PRIMARY KEY,
    table_id    TEXT NOT NULL REFERENCES sys_data_table(id),
    index_name  TEXT NOT NULL UNIQUE,
    field_codes TEXT NOT NULL,
    is_unique   INTEGER NOT NULL DEFAULT 0,
    create_time TEXT NOT NULL,
    update_time TEXT NOT NULL
);
CREATE INDEX idx_index_table ON sys_data_index(table_id);

CREATE TABLE sys_form_layout (
    id          TEXT PRIMARY KEY,
    table_id    TEXT NOT NULL UNIQUE REFERENCES sys_data_table(id),
    columns     INTEGER NOT NULL DEFAULT 2,
    create_time TEXT NOT NULL,
    update_time TEXT NOT NULL
);

CREATE TABLE sys_form_layout_item (
    id                 TEXT PRIMARY KEY,
    layout_id          TEXT NOT NULL REFERENCES sys_form_layout(id),
    field_id           TEXT NOT NULL REFERENCES sys_data_field(id),
    label              TEXT,
    span               INTEGER NOT NULL DEFAULT 1,
    sort_no            INTEGER NOT NULL DEFAULT 0,
    visible            INTEGER NOT NULL DEFAULT 1,
    readonly           INTEGER NOT NULL DEFAULT 0,
    required           INTEGER,
    disabled           INTEGER NOT NULL DEFAULT 0,
    placeholder        TEXT,
    default_value      TEXT,
    validation_message TEXT,
    scene_config       TEXT,
    linkage_config     TEXT,
    UNIQUE (layout_id, field_id)
);
CREATE INDEX idx_form_item_layout ON sys_form_layout_item(layout_id);

CREATE TABLE sys_list_layout (
    id             TEXT PRIMARY KEY,
    table_id       TEXT NOT NULL UNIQUE REFERENCES sys_data_table(id),
    page_size      INTEGER NOT NULL DEFAULT 20,
    default_sort   TEXT,
    keyword_fields TEXT,
    button_config  TEXT,
    create_time    TEXT NOT NULL,
    update_time    TEXT NOT NULL
);

CREATE TABLE sys_list_layout_item (
    id                  TEXT PRIMARY KEY,
    layout_id           TEXT NOT NULL REFERENCES sys_list_layout(id),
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
CREATE INDEX idx_list_item_layout ON sys_list_layout_item(layout_id);

CREATE TABLE sys_detail_layout (
    id          TEXT PRIMARY KEY,
    table_id    TEXT NOT NULL UNIQUE REFERENCES sys_data_table(id),
    config      TEXT NOT NULL,
    create_time TEXT NOT NULL,
    update_time TEXT NOT NULL
);

CREATE TABLE sys_data_dictionary (
    id          TEXT PRIMARY KEY,
    dict_name   TEXT NOT NULL,
    dict_code   TEXT NOT NULL UNIQUE,
    description TEXT,
    status      INTEGER NOT NULL DEFAULT 1,
    create_time TEXT NOT NULL,
    update_time TEXT NOT NULL
);

CREATE TABLE sys_data_dictionary_item (
    id            TEXT PRIMARY KEY,
    dictionary_id TEXT NOT NULL REFERENCES sys_data_dictionary(id),
    item_name     TEXT NOT NULL,
    item_code     TEXT NOT NULL,
    sort_no       INTEGER NOT NULL DEFAULT 0,
    status        INTEGER NOT NULL DEFAULT 1,
    description   TEXT,
    create_time   TEXT NOT NULL,
    update_time   TEXT NOT NULL,
    UNIQUE (dictionary_id, item_code)
);
CREATE INDEX idx_dict_item_dict ON sys_data_dictionary_item(dictionary_id);

CREATE TABLE sys_serial_rule (
    id           TEXT PRIMARY KEY,
    field_id     TEXT NOT NULL UNIQUE REFERENCES sys_data_field(id),
    prefix       TEXT NOT NULL DEFAULT '',
    date_format  TEXT NOT NULL DEFAULT 'yyyyMMdd',
    seq_digits   INTEGER NOT NULL DEFAULT 4,
    reset_rule   TEXT NOT NULL DEFAULT 'DAILY',
    allow_manual INTEGER NOT NULL DEFAULT 0,
    create_time  TEXT NOT NULL,
    update_time  TEXT NOT NULL
);

CREATE TABLE sys_serial_counter (
    id            TEXT PRIMARY KEY,
    rule_id       TEXT NOT NULL REFERENCES sys_serial_rule(id),
    period_key    TEXT NOT NULL,
    current_value INTEGER NOT NULL DEFAULT 0,
    update_time   TEXT NOT NULL,
    UNIQUE (rule_id, period_key)
);

CREATE TABLE sys_import_export_template (
    id            TEXT PRIMARY KEY,
    table_id      TEXT NOT NULL REFERENCES sys_data_table(id),
    template_name TEXT NOT NULL,
    template_type TEXT NOT NULL,
    config        TEXT NOT NULL,
    create_time   TEXT NOT NULL,
    update_time   TEXT NOT NULL
);

CREATE TABLE sys_view (
    id          TEXT PRIMARY KEY,
    view_name   TEXT NOT NULL,
    view_code   TEXT NOT NULL UNIQUE,
    description TEXT,
    sql_text    TEXT NOT NULL,
    status      INTEGER NOT NULL DEFAULT 1,
    create_time TEXT NOT NULL,
    update_time TEXT NOT NULL
);

CREATE TABLE sys_view_field (
    id          TEXT PRIMARY KEY,
    view_id     TEXT NOT NULL REFERENCES sys_view(id),
    field_name  TEXT NOT NULL,
    field_code  TEXT NOT NULL,
    description TEXT,
    field_type  TEXT NOT NULL DEFAULT 'TEXT',
    visible     INTEGER NOT NULL DEFAULT 1,
    filterable  INTEGER NOT NULL DEFAULT 1,
    sortable    INTEGER NOT NULL DEFAULT 1,
    sort_no     INTEGER NOT NULL DEFAULT 0,
    UNIQUE (view_id, field_code)
);
CREATE INDEX idx_view_field_view ON sys_view_field(view_id);

CREATE TABLE sys_view_write_mapping (
    id              TEXT PRIMARY KEY,
    view_id         TEXT NOT NULL UNIQUE REFERENCES sys_view(id),
    target_table_id TEXT NOT NULL REFERENCES sys_data_table(id),
    pk_field_code   TEXT NOT NULL,
    field_mapping   TEXT NOT NULL,
    allow_create    INTEGER NOT NULL DEFAULT 0,
    allow_delete    INTEGER NOT NULL DEFAULT 0,
    create_time     TEXT NOT NULL,
    update_time     TEXT NOT NULL
);

CREATE TABLE sys_menu (
    id          TEXT PRIMARY KEY,
    menu_name   TEXT NOT NULL,
    menu_code   TEXT NOT NULL UNIQUE,
    icon        TEXT,
    menu_type   TEXT NOT NULL,
    target_type TEXT,
    target_id   TEXT,
    parent_id   TEXT,
    sort_no     INTEGER NOT NULL DEFAULT 0,
    status      INTEGER NOT NULL DEFAULT 1,
    create_time TEXT NOT NULL,
    update_time TEXT NOT NULL
);

CREATE TABLE sys_report (
    id            TEXT PRIMARY KEY,
    report_name   TEXT NOT NULL,
    report_code   TEXT NOT NULL UNIQUE,
    description   TEXT,
    source_type   TEXT NOT NULL,
    source_id     TEXT NOT NULL,
    filter_config TEXT,
    group_config  TEXT,
    metric_config TEXT NOT NULL,
    sort_config   TEXT,
    chart_type    TEXT NOT NULL DEFAULT 'TABLE',
    chart_config  TEXT,
    status        INTEGER NOT NULL DEFAULT 1,
    create_time   TEXT NOT NULL,
    update_time   TEXT NOT NULL
);

CREATE TABLE sys_file (
    id           TEXT PRIMARY KEY,
    file_name    TEXT NOT NULL,
    mime_type    TEXT,
    extension    TEXT,
    file_size    INTEGER NOT NULL,
    storage_path TEXT NOT NULL,
    sha256       TEXT NOT NULL,
    upload_time  TEXT NOT NULL
);

CREATE TABLE sys_operation_log (
    id          TEXT PRIMARY KEY,
    oper_time   TEXT NOT NULL,
    oper_type   TEXT NOT NULL,
    target_type TEXT,
    target_code TEXT,
    target_id   TEXT,
    detail      TEXT,
    result      TEXT NOT NULL,
    message     TEXT,
    operator    TEXT NOT NULL DEFAULT 'local'
);
CREATE INDEX idx_log_time ON sys_operation_log(oper_time);
CREATE INDEX idx_log_target ON sys_operation_log(target_type, target_code);

CREATE TABLE sys_system_config (
    config_key   TEXT PRIMARY KEY,
    config_value TEXT,
    update_time  TEXT NOT NULL
);

INSERT INTO sys_system_config (config_key, config_value, update_time) VALUES
    ('app.name', 'DataHub Desktop', datetime('now', 'localtime')),
    ('page.size.default', '20', datetime('now', 'localtime')),
    ('date.display.format', 'yyyy-MM-dd', datetime('now', 'localtime')),
    ('datetime.display.format', 'yyyy-MM-dd HH:mm:ss', datetime('now', 'localtime')),
    ('language', 'zh-CN', datetime('now', 'localtime')),
    ('file.image.maxSizeMB', '10', datetime('now', 'localtime')),
    ('file.attachment.maxSizeMB', '50', datetime('now', 'localtime'));