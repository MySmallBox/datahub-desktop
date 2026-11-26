CREATE TABLE sys_detail_layout_new (
    id          TEXT PRIMARY KEY,
    table_id    TEXT NOT NULL REFERENCES sys_data_table(id),
    detail_code TEXT NOT NULL DEFAULT 'DEFAULT',
    detail_name TEXT NOT NULL DEFAULT '默认详情',
    config      TEXT NOT NULL,
    create_time TEXT NOT NULL,
    update_time TEXT NOT NULL
);

INSERT INTO sys_detail_layout_new
    (id, table_id, detail_code, detail_name, config, create_time, update_time)
SELECT id, table_id, 'DEFAULT', '默认详情', config, create_time, update_time
FROM sys_detail_layout;

DROP TABLE sys_detail_layout;
ALTER TABLE sys_detail_layout_new RENAME TO sys_detail_layout;

CREATE UNIQUE INDEX uk_detail_layout_table_detail ON sys_detail_layout(table_id, detail_code);
