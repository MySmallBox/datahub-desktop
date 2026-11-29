# DataHub Desktop 数据库设计（DATABASE.md）

版本：V1.0 · 依据：`docs/PRD.md` 第 14、21 章 · 配套：`docs/ARCHITECTURE.md`

## 1. 存储总则

- 单文件 SQLite：`%LOCALAPPDATA%/DataHub/database/datahub.db`。
- 连接初始化：`PRAGMA journal_mode=WAL; PRAGMA busy_timeout=5000; PRAGMA foreign_keys=ON;`。
- 写连接池上限 1（单用户桌面，避免 SQLITE_BUSY）；视图执行另开只读连接。
- 两类表：**系统元数据表**（`sys_*`，Flyway 管理）与**业务物理表**（`data_*`，DDL 迁移服务管理）。
- 所有表主键为 UUID TEXT；时间字段 TEXT ISO 格式；状态字段 INTEGER（1 启用 / 0 禁用）。
- 系统表不启用逻辑删除（配置类数据直接删除，受引用保护）；业务表逻辑删除。

## 2. 系统元数据表 DDL（Flyway V1）

```sql
-- 数据表定义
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

-- 字段定义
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
    config        TEXT,              -- 类型专属配置 JSON（见 §4）
    create_time   TEXT NOT NULL,
    update_time   TEXT NOT NULL,
    UNIQUE (table_id, field_code)
);
CREATE INDEX idx_field_table ON sys_data_field(table_id);

-- 关联定义（RELATION 字段的关联规则）
CREATE TABLE sys_data_relation (
    id               TEXT PRIMARY KEY,
    field_id         TEXT NOT NULL UNIQUE REFERENCES sys_data_field(id),
    target_table_id  TEXT NOT NULL REFERENCES sys_data_table(id),
    target_field_id  TEXT NOT NULL REFERENCES sys_data_field(id),  -- 必须唯一字段，默认 id
    display_field_id TEXT NOT NULL REFERENCES sys_data_field(id),  -- 下拉显示字段
    search_field_ids TEXT,           -- JSON 数组：搜索字段
    on_delete        TEXT NOT NULL DEFAULT 'RESTRICT',  -- RESTRICT / SET_NULL / CASCADE
    create_time      TEXT NOT NULL,
    update_time      TEXT NOT NULL
);

-- 索引定义
CREATE TABLE sys_data_index (
    id          TEXT PRIMARY KEY,
    table_id    TEXT NOT NULL REFERENCES sys_data_table(id),
    index_name  TEXT NOT NULL UNIQUE,   -- 物理索引名 idx_<table>_<n>
    field_codes TEXT NOT NULL,          -- JSON 数组，支持联合索引
    is_unique   INTEGER NOT NULL DEFAULT 0,
    create_time TEXT NOT NULL,
    update_time TEXT NOT NULL
);
CREATE INDEX idx_index_table ON sys_data_index(table_id);

-- 表单布局（每表一条；columns 1-4）
CREATE TABLE sys_form_layout (
    id          TEXT PRIMARY KEY,
    table_id    TEXT NOT NULL UNIQUE REFERENCES sys_data_table(id),
    columns     INTEGER NOT NULL DEFAULT 2,
    create_time TEXT NOT NULL,
    update_time TEXT NOT NULL
);

-- 表单字段布局项
CREATE TABLE sys_form_layout_item (
    id                 TEXT PRIMARY KEY,
    layout_id          TEXT NOT NULL REFERENCES sys_form_layout(id),
    field_id           TEXT NOT NULL REFERENCES sys_data_field(id),
    label              TEXT,
    span               INTEGER NOT NULL DEFAULT 1,
    sort_no            INTEGER NOT NULL DEFAULT 0,
    visible            INTEGER NOT NULL DEFAULT 1,
    readonly           INTEGER NOT NULL DEFAULT 0,
    required           INTEGER,            -- NULL=沿用字段必填
    disabled           INTEGER NOT NULL DEFAULT 0,
    placeholder        TEXT,
    default_value      TEXT,
    validation_message TEXT,
    scene_config       TEXT,               -- JSON：{create:{...},edit:{...}} 场景覆盖
    linkage_config     TEXT,               -- JSON：带出映射/清空依赖/显隐条件
    UNIQUE (layout_id, field_id)
);
CREATE INDEX idx_form_item_layout ON sys_form_layout_item(layout_id);

-- 列表布局（每表可配置多套，通过 list_code 区分）
CREATE TABLE sys_list_layout (
    id             TEXT PRIMARY KEY,
    table_id       TEXT NOT NULL REFERENCES sys_data_table(id),
    list_code      TEXT NOT NULL,
    list_name      TEXT NOT NULL,
    page_size      INTEGER NOT NULL DEFAULT 10,
    default_search_expanded INTEGER NOT NULL DEFAULT 0,
    search_columns INTEGER NOT NULL DEFAULT 2, -- 搜索栏展示列数：1-4
    keyword_search_enabled INTEGER NOT NULL DEFAULT 0,
    default_sort   TEXT,               -- JSON [{fieldCode,dir}]
    keyword_fields TEXT,               -- JSON 数组：关键词搜索字段
    create_time    TEXT NOT NULL,
    update_time    TEXT NOT NULL,
    UNIQUE (table_id, list_code)
);

-- 列表字段布局项（含查询区配置）
CREATE TABLE sys_list_layout_item (
    id                  TEXT PRIMARY KEY,
    layout_id           TEXT NOT NULL REFERENCES sys_list_layout(id),
    field_id            TEXT NOT NULL REFERENCES sys_data_field(id),
    sort_no             INTEGER NOT NULL DEFAULT 0,
    width               INTEGER,
    align               TEXT NOT NULL DEFAULT 'left',   -- left/center/right
    fixed               TEXT,                           -- left/right/NULL
    sortable            INTEGER NOT NULL DEFAULT 1,
    visible             INTEGER NOT NULL DEFAULT 1,
    is_query            INTEGER NOT NULL DEFAULT 0,
    query_operator      TEXT,                           -- 默认操作符
    query_sort_no       INTEGER NOT NULL DEFAULT 0,
    query_width         INTEGER,
    default_query_value TEXT,                           -- 默认查询值（字符串/JSON 数组/时间预设对象）
    relation_field_code TEXT,                           -- 关联搜索使用的被关联表字段
    UNIQUE (layout_id, field_id)
);
CREATE INDEX idx_list_item_layout ON sys_list_layout_item(layout_id);

-- 详情布局（每表可配置多套；JSON 为 structure/relations/relationLists 组件树配置）
-- 每个组件含 height: {mode: FULL|FIXED|AUTO, px?}；FIXED 的 px 范围为 1-10000
CREATE TABLE sys_detail_layout (
    id          TEXT PRIMARY KEY,
    table_id    TEXT NOT NULL REFERENCES sys_data_table(id),
    detail_code TEXT NOT NULL,
    detail_name TEXT NOT NULL,
    config      TEXT NOT NULL,
    create_time TEXT NOT NULL,
    update_time TEXT NOT NULL,
    UNIQUE (table_id, detail_code)
);

-- 数据字典
CREATE TABLE sys_data_dictionary (
    id          TEXT PRIMARY KEY,
    dict_name   TEXT NOT NULL,
    dict_code   TEXT NOT NULL UNIQUE,
    description TEXT,
    status      INTEGER NOT NULL DEFAULT 1,
    create_time TEXT NOT NULL,
    update_time TEXT NOT NULL
);

-- 字典明细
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

-- 单号规则（SERIAL 字段）
CREATE TABLE sys_serial_rule (
    id           TEXT PRIMARY KEY,
    field_id     TEXT NOT NULL UNIQUE REFERENCES sys_data_field(id),
    prefix       TEXT NOT NULL DEFAULT '',
    date_format  TEXT NOT NULL DEFAULT 'yyyyMMdd',  -- yyyyMMdd/yyyyMM/yyyy/空
    seq_digits   INTEGER NOT NULL DEFAULT 4,
    reset_rule   TEXT NOT NULL DEFAULT 'DAILY',     -- DAILY/MONTHLY/YEARLY/NEVER
    allow_manual INTEGER NOT NULL DEFAULT 0,
    create_time  TEXT NOT NULL,
    update_time  TEXT NOT NULL
);

-- 单号流水（并发安全：事务内 UPDATE 递增）
CREATE TABLE sys_serial_counter (
    id            TEXT PRIMARY KEY,
    rule_id       TEXT NOT NULL REFERENCES sys_serial_rule(id),
    period_key    TEXT NOT NULL,
    current_value INTEGER NOT NULL DEFAULT 0,
    update_time   TEXT NOT NULL,
    UNIQUE (rule_id, period_key)
);

-- 导入导出模板（V11 增加模板编码、默认标记与约束）
CREATE TABLE sys_import_export_template (
    id            TEXT PRIMARY KEY,
    table_id      TEXT NOT NULL REFERENCES sys_data_table(id),
    template_name TEXT NOT NULL,
    template_type TEXT NOT NULL,          -- IMPORT/EXPORT
    template_code TEXT NOT NULL DEFAULT 'DEFAULT',
    is_default    INTEGER NOT NULL DEFAULT 0,
    config        TEXT NOT NULL,          -- JSON：字段顺序与自定义表头
    create_time   TEXT NOT NULL,
    update_time   TEXT NOT NULL
);
CREATE UNIQUE INDEX uk_excel_template_code
    ON sys_import_export_template(table_id, template_type, template_code);
CREATE UNIQUE INDEX uk_excel_template_default
    ON sys_import_export_template(table_id, template_type) WHERE is_default = 1;
CREATE INDEX idx_excel_template_table_type
    ON sys_import_export_template(table_id, template_type);

-- config 示例：{"fields":[{"fieldCode":"code","header":"编号"},{"fieldCode":"name","header":"名称"}]}
-- fields 为空数组时，默认模板自动跟随当前可用字段；导入模板排除单号字段。

-- SQL 视图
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

-- 视图字段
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

-- 视图写入映射（特殊可编辑视图）
CREATE TABLE sys_view_write_mapping (
    id              TEXT PRIMARY KEY,
    view_id         TEXT NOT NULL UNIQUE REFERENCES sys_view(id),
    target_table_id TEXT NOT NULL REFERENCES sys_data_table(id),
    pk_field_code   TEXT NOT NULL,        -- 视图中映射目标表 id 的字段
    field_mapping   TEXT NOT NULL,        -- JSON [{viewFieldCode,targetFieldCode,writable}]
    allow_create    INTEGER NOT NULL DEFAULT 0,
    allow_delete    INTEGER NOT NULL DEFAULT 0,
    create_time     TEXT NOT NULL,
    update_time     TEXT NOT NULL
);

-- 菜单
CREATE TABLE sys_menu (
    id          TEXT PRIMARY KEY,
    menu_name   TEXT NOT NULL,
    menu_code   TEXT NOT NULL UNIQUE,
    icon        TEXT,
    menu_type   TEXT NOT NULL,            -- DIR/DATA/REPORT
    target_type TEXT,                     -- TABLE/VIEW/REPORT
    target_id   TEXT,
    parent_id   TEXT,                     -- NULL=根
    sort_no     INTEGER NOT NULL DEFAULT 0,
    status      INTEGER NOT NULL DEFAULT 1,
    create_time TEXT NOT NULL,
    update_time TEXT NOT NULL
);

-- 统计报表
CREATE TABLE sys_report (
    id            TEXT PRIMARY KEY,
    report_name   TEXT NOT NULL,
    report_code   TEXT NOT NULL UNIQUE,
    description   TEXT,
    source_type   TEXT NOT NULL,          -- TABLE/VIEW
    source_id     TEXT NOT NULL,
    filter_config TEXT,                   -- JSON：§7.2 条件协议
    group_config  TEXT,                   -- JSON [{fieldCode,granularity}]
    metric_config TEXT NOT NULL,          -- JSON [{fieldCode,agg,alias}]
    sort_config   TEXT,                   -- JSON [{fieldCode,dir}]
    chart_type    TEXT NOT NULL DEFAULT 'TABLE',  -- BAR/LINE/PIE/HBAR/CARD/TABLE
    chart_config  TEXT,
    status        INTEGER NOT NULL DEFAULT 1,
    create_time   TEXT NOT NULL,
    update_time   TEXT NOT NULL
);

-- 文件信息
CREATE TABLE sys_file (
    id           TEXT PRIMARY KEY,
    file_name    TEXT NOT NULL,
    mime_type    TEXT,
    extension    TEXT,
    file_size    INTEGER NOT NULL,
    storage_path TEXT NOT NULL,           -- 相对 files 目录
    sha256       TEXT NOT NULL,
    upload_time  TEXT NOT NULL
);

-- 操作日志
CREATE TABLE sys_operation_log (
    id          TEXT PRIMARY KEY,
    oper_time   TEXT NOT NULL,
    oper_type   TEXT NOT NULL,            -- DATA_CREATE/DATA_UPDATE/DATA_DELETE/DATA_IMPORT/DATA_EXPORT/TABLE_ALTER/FORM_ALTER/LIST_ALTER/DICT_ALTER/MENU_ALTER/VIEW_ALTER/REPORT_ALTER/BACKUP/RESTORE
    target_type TEXT,                     -- TABLE/VIEW/REPORT/DICT/MENU/SYSTEM
    target_code TEXT,
    target_id   TEXT,
    detail      TEXT,
    result      TEXT NOT NULL,            -- SUCCESS/FAIL
    message     TEXT,
    operator    TEXT NOT NULL DEFAULT 'local'
);
CREATE INDEX idx_log_time ON sys_operation_log(oper_time);
CREATE INDEX idx_log_target ON sys_operation_log(target_type, target_code);

-- 系统配置
CREATE TABLE sys_system_config (
    config_key   TEXT PRIMARY KEY,
    config_value TEXT,
    update_time  TEXT NOT NULL
);
```

初始化配置（V1 同批插入）：软件名称、默认分页 20、日期显示格式、备份目录、文件大小上限等。

## 3. 业务物理表生成规则

### 3.1 命名

- 表编码：`^[A-Z][A-Z0-9_]{1,30}$`，全局唯一，禁 SQL 关键字。
- 物理表名：`data_` + 编码小写（CUSTOMER → `data_customer`）。
- 字段编码：`^[a-z][a-z0-9_]{0,30}$`，表内唯一，禁 SQL 关键字（保留字清单见附录 A）。
- 索引物理名：`idx_<物理表名>_<序号>`；唯一索引 `uk_<物理表名>_<序号>`。

### 3.2 系统默认字段（建表自动创建，is_system=1，不可删改）

| 字段 | 类型 | 约束 |
| --- | --- | --- |
| id | TEXT | PRIMARY KEY（UUID） |
| create_time | TEXT | NOT NULL |
| update_time | TEXT | NOT NULL |
| create_by | TEXT | |
| update_by | TEXT | |
| is_deleted | INTEGER | NOT NULL DEFAULT 0 |

### 3.3 类型映射

| 字段类型 | SQLite 列类型 | 说明 |
| --- | --- | --- |
| TEXT / TEXTAREA / SERIAL / DATE / DATETIME / TIME / ENUM / RELATION | TEXT | 日期时间 ISO 字符串 |
| NUMBER | INTEGER（小数位=0）/ REAL（小数位>0） | 后端严格校验 |
| IMAGE / FILE | TEXT | 文件 ID 数组 JSON |

### 3.4 建表示例（引擎生成，非手写）

```sql
CREATE TABLE data_customer (
    id TEXT PRIMARY KEY,
    customer_code TEXT,
    customer_name TEXT NOT NULL,
    phone TEXT,
    create_time TEXT NOT NULL,
    update_time TEXT NOT NULL,
    create_by TEXT,
    update_by TEXT,
    is_deleted INTEGER NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX uk_data_customer_1 ON data_customer(customer_code) WHERE is_deleted = 0;
CREATE INDEX idx_data_customer_2 ON data_customer(customer_name);
```

NOT NULL 仅对必填字段生成；唯一性一律走部分唯一索引（不用列级 UNIQUE，避免逻辑删除冲突）。

### 3.5 结构迁移

- ADD COLUMN：新增字段直接追加（默认值写入列定义）。
- RENAME COLUMN：改编码时执行，同步重建相关索引。
- 类型变更/删字段：事务内「新建临时表 → 拷贝转换数据 → 删旧表 → 重命名」；删字段旧结构保留备份表 `data_x__bak_<时间戳>`（含数据，定期清理策略 V1 不实现）。
- 必填/唯一变更：先预检查（空值数/重复组数），用户确认后执行；唯一变更重建部分索引。
- 所有 DDL 与元数据更新在同一事务，失败整体回滚。

## 4. 字段 config JSON 协议

```jsonc
// TEXT
{ "maxLength": 255, "regex": "", "regexMessage": "" }
// TEXTAREA
{ "maxLength": 2000, "allowLineBreak": true }
// NUMBER
{ "decimal": false, "scale": 0, "allowNegative": true, "min": null, "max": null }
// SERIAL（规则存 sys_serial_rule，此处仅冗余展示）
{ "prefix": "ORD", "dateFormat": "yyyyMMdd", "seqDigits": 4, "resetRule": "DAILY", "allowManual": false }
// DATE / DATETIME / TIME：无额外配置（格式固定）
// ENUM
{ "dictCode": "YESNO", "allowClear": true }
// RELATION（规则存 sys_data_relation，此处冗余目标编码便于前端）
{ "targetTableCode": "CUSTOMER" }
// IMAGE
{ "maxSizeMB": 10, "maxCount": 5, "accept": ["jpg","jpeg","png","webp"] }
// FILE
{ "maxSizeMB": 50, "maxCount": 5, "accept": [] }   // accept 空=不限制（仍禁可执行类型）
```

## 5. 关键查询模式

- 列表基础过滤：`WHERE is_deleted = 0` + 结构化条件（参数绑定）+ 关键词 `OR LIKE`。
- 关联回填：查询后按 RELATION 字段批量 `SELECT id, display FROM data_target WHERE id IN (...)` 组装显示值（避免 N+1）。
- 删除策略：RESTRICT 先 `SELECT COUNT(*) FROM 引用表 WHERE 关联字段=? AND is_deleted=0`；SET_NULL 批量置空；CASCADE 批量逻辑删除（递归一层，V1 不处理多级环）。
- 报表聚合：`SELECT <分组表达式>, <聚合函数> FROM data_x WHERE ... GROUP BY ... ORDER BY ...`；时间粒度表达式：年 `substr(col,1,4)`、月 `substr(col,1,7)`、日 `substr(col,1,10)`、季度 `CAST(((CAST(substr(col,6,2) AS INTEGER)-1)/3+1) AS TEXT)`。
- 视图执行：`SELECT * FROM ( <用户SELECT> ) LIMIT ?`，只读连接 + 超时。

## 附录 A：SQLite 保留字（字段/表编码禁用，节选全量清单实现于后端常量）

ABORT ACTION ADD AFTER ALL ALTER ANALYZE AND AS ASC ATTACH AUTOINCREMENT BEFORE BEGIN BETWEEN BY CASCADE CASE CAST CHECK COLLATE COLUMN COMMIT CONFLICT CONSTRAINT CREATE CROSS CURRENT_DATE CURRENT_TIME CURRENT_TIMESTAMP DATABASE DEFAULT DEFERRABLE DEFERRED DELETE DESC DETACH DISTINCT DROP EACH ELSE END ESCAPE EXCEPT EXCLUSIVE EXISTS EXPLAIN FAIL FOR FOREIGN FROM FULL GLOB GROUP HAVING IF IGNORE IMMEDIATE IN INDEX INDEXED INITIALLY INNER INSERT INSTEAD INTERSECT INTO IS ISNULL JOIN KEY LEFT LIKE LIMIT MATCH NATURAL NOT NOTNULL NULL OF OFFSET ON OR ORDER OUTER PLAN PRAGMA PRIMARY QUERY RAISE RECURSIVE REFERENCES REGEXP REINDEX RELEASE RENAME REPLACE RESTRICT RIGHT ROLLBACK ROW SAVEPOINT SELECT SET TABLE TEMP TEMPORARY THEN TO TRANSACTION TRIGGER UNION UNIQUE UPDATE USING VACUUM VALUES VIEW VIRTUAL WHEN WHERE WITH WITHOUT