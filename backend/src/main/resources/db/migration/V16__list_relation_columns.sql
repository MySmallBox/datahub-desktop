ALTER TABLE sys_list_layout_item ADD COLUMN relation_id TEXT REFERENCES sys_table_relation(id);
CREATE INDEX idx_list_item_relation ON sys_list_layout_item(relation_id);
