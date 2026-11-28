ALTER TABLE sys_import_export_template ADD COLUMN template_code TEXT NOT NULL DEFAULT 'DEFAULT';
ALTER TABLE sys_import_export_template ADD COLUMN is_default INTEGER NOT NULL DEFAULT 0;

CREATE UNIQUE INDEX uk_excel_template_code
    ON sys_import_export_template(table_id, template_type, template_code);
CREATE UNIQUE INDEX uk_excel_template_default
    ON sys_import_export_template(table_id, template_type) WHERE is_default = 1;
CREATE INDEX idx_excel_template_table_type
    ON sys_import_export_template(table_id, template_type);
