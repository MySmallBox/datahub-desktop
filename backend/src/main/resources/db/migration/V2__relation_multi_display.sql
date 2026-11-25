-- 关联展示字段支持多选：display_field_id(单ID) -> display_field_ids(编码JSON数组)
ALTER TABLE sys_data_relation ADD COLUMN display_field_ids TEXT;

UPDATE sys_data_relation
SET display_field_ids = (SELECT '["' || field_code || '"]' FROM sys_data_field WHERE id = display_field_id);

ALTER TABLE sys_data_relation DROP COLUMN display_field_id;