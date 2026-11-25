-- 表单新增模式：SINGLE 单条表单 / BATCH 批量多行
ALTER TABLE sys_form_layout ADD COLUMN create_mode TEXT NOT NULL DEFAULT 'SINGLE';