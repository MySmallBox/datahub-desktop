-- 多表单支持 + 按钮管理表
-- 先重建 item 表去掉外键（否则父表重建受 FK 阻挡），再重建父表去掉 UNIQUE(table_id)

CREATE TABLE sys_form_layout_item_new (
    id                 TEXT PRIMARY KEY,
    layout_id          TEXT NOT NULL,
    field_id           TEXT NOT NULL,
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
INSERT INTO sys_form_layout_item_new SELECT * FROM sys_form_layout_item;
DROP TABLE sys_form_layout_item;
ALTER TABLE sys_form_layout_item_new RENAME TO sys_form_layout_item;
CREATE INDEX idx_form_item_layout ON sys_form_layout_item(layout_id);

CREATE TABLE sys_form_layout_new (
    id          TEXT PRIMARY KEY,
    table_id    TEXT NOT NULL,
    form_code   TEXT NOT NULL DEFAULT 'DEFAULT',
    form_name   TEXT NOT NULL DEFAULT '默认表单',
    columns     INTEGER NOT NULL DEFAULT 2,
    create_mode TEXT NOT NULL DEFAULT 'SINGLE',
    create_time TEXT NOT NULL,
    update_time TEXT NOT NULL
);
INSERT INTO sys_form_layout_new (id, table_id, form_code, form_name, columns, create_mode, create_time, update_time)
SELECT id, table_id, 'DEFAULT', '默认表单', columns, create_mode, create_time, update_time FROM sys_form_layout;
DROP TABLE sys_form_layout;
ALTER TABLE sys_form_layout_new RENAME TO sys_form_layout;
CREATE UNIQUE INDEX uk_form_layout_table_form ON sys_form_layout(table_id, form_code);

CREATE TABLE sys_table_button (
    id          TEXT PRIMARY KEY,
    table_id    TEXT NOT NULL,
    button_key  TEXT NOT NULL,
    label       TEXT NOT NULL,
    zone        TEXT NOT NULL,
    style       TEXT NOT NULL DEFAULT 'solid',
    color       TEXT NOT NULL DEFAULT 'default',
    sort_no     INTEGER NOT NULL DEFAULT 0,
    enable_when TEXT,
    action      TEXT,
    form_code   TEXT,
    create_time TEXT NOT NULL,
    update_time TEXT NOT NULL
);
CREATE INDEX idx_button_table ON sys_table_button(table_id);