# DataHub Desktop 架构设计（ARCHITECTURE.md）

版本：V1.0 · 依据：`docs/PRD.md`（项目基准需求文档）
本文档与 `docs/DATABASE.md` 共同构成编码基准。需求变化时先更新 PRD，再同步本文档。

## 1. 总体架构

```
┌────────────────────────────────────────────────────────────┐
│ Electron 主进程（窗口 / 生命周期 / 后端进程管理 / 安装包）      │
│  ├─ 生成随机访问令牌，启动内置 JRE + 后端 jar                  │
│  ├─ 解析后端就绪信号（动态端口），注入前端                     │
│  └─ 退出时通知后端 graceful shutdown                          │
├────────────────────────────────────────────────────────────┤
│ Vue 3 前端（TypeScript + Element Plus + Vite + Pinia）        │
│  ├─ 配置后台：表/字段/索引/字典/布局/视图/报表/菜单/系统        │
│  └─ 展示前台：动态菜单 → 元数据驱动的列表/表单/详情/报表页      │
├────────────────────────────────────────────────────────────┤
│ Spring Boot 3.x 后端（Java 21，绑定 127.0.0.1，动态端口）      │
│  ├─ common     统一响应/错误码/异常/令牌过滤器                 │
│  ├─ metadata   表/字段/索引/关联/单号规则 元数据管理            │
│  ├─ engine     动态数据引擎（唯一业务数据出入口）               │
│  ├─ dictionary 数据字典                                       │
│  ├─ layout     表单/列表/详情布局                              │
│  ├─ menu       菜单                                           │
│  ├─ view       SQL 视图（JSqlParser 安全校验 + 只读执行）       │
│  ├─ report     统计报表引擎                                    │
│  ├─ excel      EasyExcel 导入导出                              │
│  ├─ file       文件管理                                       │
│  └─ system     设置/备份/恢复/操作日志/回收站                   │
├────────────────────────────────────────────────────────────┤
│ SQLite（WAL）：系统元数据表 + 动态业务物理表                    │
│ 本地文件系统：%LOCALAPPDATA%/DataHub（files/backup/logs/temp） │
└────────────────────────────────────────────────────────────┘
```

技术选型严格遵循 PRD 第 2 章，不引入替代品：

| 层 | 技术 | 版本基线 |
| --- | --- | --- |
| 桌面 | Electron + electron-builder | Electron 31.x / builder 24.x |
| 前端 | Vue 3 + TypeScript + Element Plus + Vite + Pinia + vue-router | Vue 3.4 / Vite 5 / EP 2.7 |
| 图表 | Apache ECharts | 5.x |
| 拖拽 | sortablejs + vuedraggable(next) | 4.x |
| 后端 | Java 21 + Spring Boot 3.x + Gradle | Boot 3.3.x / Gradle 8.11 |
| ORM | MyBatis-Plus（系统表）+ JdbcTemplate（动态引擎） | MP 3.5.x |
| 数据库 | SQLite（xerial sqlite-jdbc） | 3.46.x |
| 迁移 | Flyway（系统表）+ 自研 DDL 迁移服务（业务表） | Flyway 10.x |
| Excel | EasyExcel | 3.3.x |
| SQL 解析 | JSqlParser | 4.9 |
| 日志 | Logback | Boot 默认 |

说明：MyBatis-Plus 用于**结构固定的系统元数据表**；动态业务表的 SQL 由引擎按元数据生成，走 JdbcTemplate 参数绑定。两者不混用。

## 2. 目录结构（单仓库）

```
DataHubDesktop/
├── frontend/
│   ├── src/
│   │   ├── api/          # 按模块划分的接口封装
│   │   ├── components/   # 动态组件（见 §8）
│   │   ├── layouts/      # 主布局（前台/后台）
│   │   ├── router/
│   │   ├── stores/
│   │   ├── views/        # 配置后台页面 + 前台通用页面
│   │   └── utils/
│   ├── electron/         # 主进程 main.cjs / preload.cjs
│   ├── package.json
│   └── vite.config.ts
├── backend/
│   ├── src/main/java/com/datahub/...
│   ├── src/main/resources/
│   │   ├── application.yml
│   │   ├── db/migration/     # Flyway 系统表迁移
│   │   └── logback-spring.xml
│   ├── src/test/java/...
│   ├── build.gradle
│   └── settings.gradle
├── docs/                 # PRD / ARCHITECTURE / DATABASE / API / DEVELOPMENT
├── scripts/              # build.bat / package.bat / dev 脚本
└── README.md
```

## 3. 启动与关闭机制

### 3.1 启动（生产模式）

1. Electron 启动，确定用户数据目录 `%LOCALAPPDATA%/DataHub`（不存在则创建 database/files/images/files/attachments/backup/logs/temp）。
2. Electron 用 `crypto.randomBytes(32)` 生成访问令牌。
3. 启动内置 JRE：`<resources>/jre/bin/java -jar <resources>/backend/datahub-backend.jar --datahub.data-dir=<数据目录> --server.port=0 --server.address=127.0.0.1`，令牌经环境变量 `DATAHUB_TOKEN` 传入（不落命令行参数，避免进程列表泄露）。
4. 后端初始化 SQLite（WAL、busy_timeout），执行 Flyway 迁移，就绪后向 stdout 打印一行握手信号：`DATAHUB_READY port=<实际端口>`。
5. Electron 解析端口，创建窗口，preload 通过 `contextBridge` 暴露 `{ apiBase: 'http://127.0.0.1:<port>', token }`。
6. 前端所有请求携带 `X-Auth-Token` 头。

### 3.2 关闭

1. 窗口关闭 → Electron 调用 `POST /api/system/shutdown`（携带令牌）。
2. 后端释放连接池、执行 SQLite checkpoint、退出进程。
3. Electron 等待后端退出（超时 5 秒后强制结束子进程），然后退出。

### 3.3 异常处理

| 场景 | 处理 |
| --- | --- |
| 后端启动失败 / 30 秒未就绪 | 弹窗显示日志路径与错误摘要，提供重试 |
| 端口占用 | 动态端口（port=0）天然规避 |
| 后端运行中崩溃 | Electron 监听 exit，弹窗提示并尝试重启一次 |
| 异常退出残留 | SQLite WAL + 事务保证数据不损坏；启动时自动 recovery |
| 重复启动 | Electron 单实例锁（requestSingleInstanceLock） |

### 3.4 开发模式

- 后端：`gradle bootRun`（dev profile：固定端口 18080，令牌 `dev-token`，数据目录同生产）。
- 前端：`vite dev`，代理 `/api → 127.0.0.1:18080`，注入 dev 令牌。
- Electron dev：`electron .` 加载 Vite dev server，仍按 §3.1 流程 spawn 后端 jar（验证真实启动链路）。

## 4. 安全设计

1. **网络隔离**：后端只绑定 127.0.0.1；动态端口；所有 `/api/**` 必须携带与启动令牌一致的 `X-Auth-Token`（常量时间比较），否则 401。
2. **动态 SQL**：表名/字段名/排序字段一律经元数据白名单校验后拼接；值一律参数绑定。禁止把用户输入直接拼进 SQL。
3. **视图 SQL**：JSqlParser 解析，仅允许单条 SELECT；禁止 DDL/DML、多语句、`sqlite_master` 等系统表、ATTACH/PRAGMA；只读连接执行；超时 10 秒、预览上限 1000 行、导出上限 10 万行。
4. **文件**：存储名用 UUID 重写；扩展名白名单 + MIME 探测；大小上限（默认图片 10MB、附件 50MB，可配置）；路径规范化防穿越；删除前检查业务引用。
5. **结构变更**：DDL 迁移服务统一执行，先预检查后执行，失败回滚（§6）。
6. **前端不接触数据库文件**：一切数据操作走后端 API。

## 5. 接口规范

### 5.1 统一响应

```json
{ "success": true, "code": "200", "message": "操作成功", "data": {} }
```

分页 `data`：`{ "records": [], "total": 100, "page": 1, "size": 20 }`。

### 5.2 错误码

| code | 含义 | 典型场景 |
| --- | --- | --- |
| 200 | 成功 | |
| 400 | 参数/校验失败 | 必填、长度、数值、正则、枚举非法 |
| 401 | 令牌缺失/错误 | |
| 403 | 禁止操作 | 表禁用、SQL 视图越权、系统字段修改 |
| 404 | 对象不存在 | |
| 409 | 冲突 | 唯一性冲突、编码重复、RESTRICT 引用 |
| 500 | 内部错误 | |

业务校验失败时 `data` 可携带字段级错误明细：`[{ fieldCode, message }]`；导入失败携带行号明细。

### 5.3 路由约定（RESTful）

| 模块 | 前缀 |
| --- | --- |
| 数据表/字段/索引 | `/api/tables`、`/api/tables/{code}/fields`、`/api/tables/{code}/indexes` |
| 动态数据 | `/api/data/{tableCode}`（GET 查询 / POST 新增 / PUT `{id}` / DELETE `{id}` / POST `batch-delete`） |
| 字典 | `/api/dictionaries`、`/api/dictionaries/{code}/items` |
| 布局 | `/api/layouts/{tableCode}/form|list|detail` |
| 菜单 | `/api/menus`（tree） |
| 视图 | `/api/views`、`/api/views/{code}/execute|fields|data` |
| 报表 | `/api/reports`、`/api/reports/{code}/data` |
| Excel | `/api/excel/{tableCode}/templates`、`/api/excel/{tableCode}/template|import|export` |
| 文件 | `/api/files`（upload/download/{id}） |
| 系统 | `/api/system/config|backup|restore|logs|recycle-bin|shutdown|health` |

路径中的 `{code}` 为表/视图/报表编码，后端先查元数据再操作，编码本身不直接进 SQL。

### 5.4 前后端统一协议

- 字段类型编码：`TEXT TEXTAREA NUMBER SERIAL DATE DATETIME TIME ENUM RELATION IMAGE FILE`（与 PRD 4.6 一致）。
- 日期传输/存储：`yyyy-MM-dd`、`HH:mm:ss`、`yyyy-MM-dd HH:mm:ss`（TEXT）。
- 主键：UUID 字符串。逻辑删除：`is_deleted` 0/1。
- 分页参数：`page`（从 1 起）、`size`（默认 20，可选 20/50/100）。
- 查询条件：结构化 JSON（§7.2），禁止前端传 SQL 片段。

## 6. 动态数据引擎与结构迁移

### 6.1 引擎职责（唯一业务数据出入口）

读取元数据 → 白名单校验 → 类型/业务校验 → 生成参数绑定 SQL → 执行 → 关联回填 → 操作日志。

- 新增：系统字段自动填充（UUID、时间、`local` 用户）；SERIAL 字段经流水号服务生成；默认值应用；全量校验。
- 修改：同上，忽略不可改字段；唯一校验排除自身。
- 删除：逻辑删除；先按关联策略处理引用（RESTRICT/SET_NULL/CASCADE）。
- 查询：`is_deleted=0` 基础过滤 + 结构化条件 + 关键词 + 分页 + 多字段排序；关联字段回填显示值。
- 禁用表：禁止新增/修改/删除，查询仍允许。

### 6.2 校验顺序（后端最终校验）

必填 → 类型/格式 → 长度/精度/范围 → 正则 → 枚举合法性 → 关联存在性 → 唯一性（部分索引兜底）。

### 6.3 单号生成

`sys_serial_counter` 独立流水表，`UPDATE ... SET current_value = current_value + 1 WHERE rule_id=? AND period_key=?` 取回新值（无记录则 INSERT），全程在业务事务内。禁止 MAX+1。周期键按重置规则（日/月/年/不重置）计算。

### 6.4 DDL 迁移服务（业务表结构变更）

| 变更 | 策略 |
| --- | --- |
| 新增字段 | `ALTER TABLE ADD COLUMN`（带默认值） |
| 改名称/描述/排序 | 仅元数据 |
| 改编码 | `ALTER TABLE RENAME COLUMN` + 元数据同步 + 索引重建 |
| 改类型 | 预检查历史数据可转换性 → 新建表-拷贝-换名（12 步法简化） |
| 删除字段 | 预检查 → 重建表剔除列；旧表保留为 `data_x__bak_<ts>` 备份 |
| 改必填/唯一 | 预检查空值/重复数量，返回风险报告，确认后执行 |

预检查接口返回受影响行数与风险说明；执行失败整体回滚（重建法天然原子：事务内完成）。SQLite DDL 在事务内执行（除个别 PRAGMA）。

### 6.5 唯一性

唯一字段/唯一索引统一建**部分唯一索引**：`CREATE UNIQUE INDEX ... WHERE is_deleted = 0`。回收站恢复时重新校验唯一性。

## 7. 元数据驱动前端

### 7.1 页面生成流程

菜单点击 → 取关联对象（表/视图/报表）→ 拉元数据 + 布局 → 渲染查询区/表格/表单。无一张业务表拥有专属页面代码。

### 7.2 查询条件协议

```json
{
  "conditions": [
    { "fieldCode": "amount", "op": "GE", "value": 100 },
    { "fieldCode": "sale_date", "op": "BETWEEN", "value": ["2024-01-01", "2024-12-31"] }
  ],
  "keyword": "A公司",
  "sorts": [{ "fieldCode": "sale_date", "dir": "DESC" }],
  "page": 1, "size": 20
}
```

操作符：`EQ NE LIKE GT GE LT LE BETWEEN IN IS_NULL IS_NOT_NULL`。后端按字段类型限制可用操作符（如 TEXT 类不支持 GT/LT 之外的数值语义；DATE 支持全部比较）。`IN` 值为数组；`BETWEEN` 值为二元数组；空值操作符不带值。

### 7.3 布局协议

- 表单：`columns`（1-4）+ items（fieldCode、span、label、visible、readonly、required、disabled、placeholder、defaultValue、validationMessage、scene 覆盖）。
- 列表：列 items（width、align、fixed、sortable、visible、关联显示字段）+ 查询 items（operator、默认值、宽度、排序）+ 按钮配置 + 默认排序 + 关键词字段。
- 详情：JSON 配置（分组标题 + 字段列表 + 列数）。
- 未配置布局时按字段 sort_no 自动生成默认布局（表单 2 列、列表前 8 个启用字段）。

### 7.4 字段联动（V1）

1. RELATION 选择后按目标记录带出映射字段值（前端取目标记录，后端校验）。
2. 上级关联变化清空下级关联值（布局中配置 `clearOn` 依赖）。
3. 显隐规则：`visibleWhen: { fieldCode, op, value }` 简单条件。

## 8. 前端组件分层

| 组件 | 职责 |
| --- | --- |
| DynamicTable | 元数据驱动表格：查询区/分页/排序/批量/列控制/按钮 |
| DynamicForm | 元数据驱动表单：网格布局/校验/联动/场景规则 |
| DynamicField | 按字段类型分发渲染与校验 |
| RelationSelect | 关联远程搜索下拉（存 ID 显名称） |
| EnumSelect | 字典下拉（禁用项历史可显） |
| ImageUpload / FileUpload | 文件上传（类型/大小限制、预览） |
| FormDesigner / ListDesigner / ReportDesigner | 配置后台设计器 |
| DynamicChart | ECharts 封装（柱/折/饼/条形/卡片/表格） |

## 9. 统计报表引擎

- 输入：数据来源（表/视图）+ 筛选（§7.2 协议）+ 分组（字段 + 时间粒度 YEAR/QUARTER/MONTH/DAY）+ 指标（COUNT/SUM/AVG/MAX/MIN/DISTINCT_COUNT）+ 排序 + 图表类型。
- 实现：引擎生成参数绑定聚合 SQL（分组字段经白名单；时间粒度用 `substr`/`strftime` 表达式）；视图来源包装为子查询。
- 输出：`{ columns: [...], rows: [...], chart: { type, ... } }`，前端 DynamicChart 渲染。
- 数据模型预留交叉分析扩展（分组/指标均为数组）。

## 10. 文件与备份

- 文件存储：`files/images|attachments/<yyyyMM>/<uuid>.<ext>`；数据库存文件 ID（IMAGE/FILE 字段存 ID 数组 JSON）。
- 备份：SQLite Online Backup API（`org.sqlite.SQLiteDataSource` 连接 `backup` 命令或 JDBC `BackupManager`）生成一致性 db 副本 + 复制 files 目录 + 配置快照，打包为 zip 至 backup 目录，记录清单（时间/版本/大小/sha256）。
- 恢复：校验 zip 清单与 db 完整性（`PRAGMA integrity_check`）→ 自动备份当前数据 → 停写替换 → 完整性复检。
- 数据目录迁移：完整复制 + 校验 + 切换配置 + 旧目录保留。

## 11. 日志与可观测

- Logback：`logs/datahub.log`（滚动 10MB×10），控制台同步。
- 操作日志入 `sys_operation_log`（PRD 13.4 列举的全部操作类型），AOP/引擎埋点，含对象、类型、结果、摘要。
- 统一异常处理：业务异常 → 对应错误码；未知异常 → 500 + 日志堆栈，响应不泄露内部细节。

## 12. 测试策略

- 后端：JUnit 5 + Spring Boot Test，内存/临时 SQLite。核心必测：动态引擎 CRUD/校验/查询操作符、单号并发、关联删除策略、DDL 迁移回滚、视图 SQL 安全、导入策略、报表聚合、备份恢复。
- 前端：组件级关键逻辑（条件构造、类型分发）以 Vitest 覆盖；页面走浏览器端到端验证。
- 验收：按 PRD 第 19 章逐项跑通完整业务流程（scripts 与 docs/DEVELOPMENT.md 记录步骤）。

## 13. 第 21 章技术细节锁定表

| 问题 | 锁定规则 |
| --- | --- |
| 主键 | UUID（TEXT） |
| 物理表命名 | `data_` + 表编码小写 |
| 字段物理命名 | 字段编码（小写英文数字下划线，禁 SQL 关键字） |
| 日期/时间存储 | ISO 格式 TEXT |
| 单号生成 | 独立流水表 + 事务内 UPDATE 递增 |
| 删除方式 | 逻辑删除（is_deleted） |
| 唯一索引 | 部分唯一索引 WHERE is_deleted=0 |
| 关联存储 | 被关联记录 ID |
| 分页默认 | 20（20/50/100） |
| 导入批次 | 500 条 |
| 表单布局 | 列数模型（1-4 列）+ 字段占列数 span |
| SQL 视图 | 默认只读；可编辑视图走独立写入映射 |
| 数据库迁移 | 系统表 Flyway；业务表 DDL 迁移服务 |
| 用户数据目录 | %LOCALAPPDATA%/DataHub |
| 备份机制 | SQLite 一致性备份 + 文件 + 配置，zip 单元 |
| NUMBER 物理类型 | 小数位=0 → INTEGER，否则 REAL |
| IMAGE/FILE 存储 | TEXT，文件 ID 数组 JSON |
| 操作人 | 固定 `local` |