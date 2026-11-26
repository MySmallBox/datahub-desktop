-- 表级关联：一对一关系由源表持有外键，一对多关系由子表持有外键
CREATE TABLE sys_table_relation (
    id               TEXT PRIMARY KEY,
    source_table_id  TEXT NOT NULL REFERENCES sys_data_table(id),
    target_table_id  TEXT NOT NULL REFERENCES sys_data_table(id),
    relation_type    TEXT NOT NULL,
    owner_field_id   TEXT NOT NULL UNIQUE REFERENCES sys_data_field(id),
    display_config   TEXT NOT NULL DEFAULT '[]',
    child_config     TEXT NOT NULL DEFAULT '[]',
    managed_field    INTEGER NOT NULL DEFAULT 0,
    create_time      TEXT NOT NULL,
    update_time      TEXT NOT NULL,
    UNIQUE (source_table_id, target_table_id, relation_type),
    CHECK (relation_type IN ('ONE_TO_ONE', 'ONE_TO_MANY'))
);
CREATE INDEX idx_table_relation_source ON sys_table_relation(source_table_id);
CREATE INDEX idx_table_relation_target ON sys_table_relation(target_table_id);
