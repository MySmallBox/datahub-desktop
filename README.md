# DataHub Desktop · 轻量级低代码数据管理平台

DataHub Desktop 是一款面向中小型企业的 Windows 单机低代码数据管理软件。用户无需编写代码，通过可视化配置即可创建数据表、字段、关联、表单、列表、详情、菜单和统计报表。

项目采用动态物理表存储业务数据：系统元数据与业务数据均保存在本地 SQLite 中，不依赖独立数据库服务。当前处于开发阶段，数据库结构与配置规则可能调整，升级前请通过系统管理功能备份数据。

## 界面截图

### 数据详情与关联子表

![员工数据详情与业绩子表](docs/images/data-detail.png)

基础数据、关联子表、行内操作和分页在同一个详情抽屉中展示。

### 可视化详情设计

![可视化详情设计](docs/images/detail-designer.png)

通过布局容器、基础数据、关联列表和多标签栏组织详情结构，并在画布中实时预览。

### Excel 导入导出模板

![Excel 导入导出模板设计](docs/images/excel-template-designer.png)

每个数据表可配置多套模板，支持默认模板、字段拖拽排序和自定义 Excel 表头。

### 统计报表

![统计报表](docs/images/report-page.png)

分组汇总、时间粒度、指标计算与 ECharts 图表联动展示，并提供明细数据表。

## 主要功能

- **数据表管理**：自定义表名、字段、类型、必填、唯一值、默认值、索引、单号规则和字段关联。
- **表关联**：支持一对一、一对多和多对一关系，可指定主表唯一必填字段与子表关联字段，不限于主键。
- **可视化设计**：
  - 表单设计：拖拽字段、配置列数与字段属性。
  - 列表设计：配置搜索项、列、排序、按钮和分页；每个表可保存多套列表设计。
  - 详情设计：通过布局容器、基础数据、关联列表和多标签栏自由组织详情页。
  - 关联列表：可单独选择列表设计，并配置表头按钮、行按钮及创建时的父表数据自动带出。
- **展示前台**：根据菜单和元数据动态生成列表、表单、详情、视图及报表页面，支持历史菜单标签页。
- **数据管理**：动态 CRUD、组合查询、分页排序、数据校验、回收站与关联删除保护。
- **数据字典**：统一维护枚举与字典数据。
- **SQL 视图**：SQL 安全校验、只读查询及受控写入映射。
- **统计报表**：分组汇总、时间粒度、指标计算和 ECharts 图表展示。
- **Excel 交换**：每表可配置多套导入/导出模板、默认模板、字段顺序和自定义表头，支持批量导入、错误明细和按模板导出。
- **文件管理**：图片、附件上传下载与预览，图片支持缩略图和放大查看。
- **系统管理**：一致性备份恢复、操作日志、中文操作类型筛选、系统设置和文件管理。

普通列表默认每页 10 条，支持 10、20、50、100 条；表格区域滚动，分页条固定在可视区域底部。

## 技术栈

| 层级 | 技术 |
| --- | --- |
| 桌面容器 | Electron 31、electron-builder 24、NSIS |
| 前端 | Vue 3、TypeScript、Element Plus、Vite 5、Pinia、Vue Router |
| 拖拽与图表 | SortableJS、vuedraggable、Apache ECharts |
| 后端 | Java 21、Spring Boot 3.3、Gradle |
| 数据访问 | MyBatis-Plus（系统元数据）、JdbcTemplate（动态业务表） |
| 数据库 | SQLite（WAL）、Flyway |
| Excel 与 SQL | EasyExcel、JSqlParser |
| 日志 | Logback |

## 目录结构

```text
DataHubDesktop/
├── backend/
│   ├── src/main/java/com/datahub/   # 后端业务代码
│   ├── src/main/resources/          # 配置与 Flyway 迁移
│   ├── src/test/java/               # 后端测试
│   └── build.gradle
├── frontend/
│   ├── src/                         # Vue 前端
│   ├── electron/                    # Electron 主进程与 preload
│   ├── build-tools/                 # 图标与 Windows 打包补丁工具
│   ├── package.json
│   └── vite.config.ts
├── docs/                            # 产品、架构、数据库、接口和开发文档
├── scripts/                         # 演示数据、构建和打包脚本
└── README.md
```

## 环境要求

开发环境：

- Windows 10 / Windows 11
- JDK 21，并正确设置 `JAVA_HOME`
- Gradle 8.11+
- Node.js 18+ 与 npm

安装包内置精简 JRE，目标电脑无需安装 Java、Node.js 或数据库。

## 开发启动

以下命令均在项目根目录执行。

### 方式一：浏览器开发（后端 + 前端）

终端一，启动后端：

```powershell
.\backend\gradlew.bat -p backend bootRun
```

终端二，启动前端：

```powershell
cd frontend
npm install
npm run dev
```

浏览器访问 `http://localhost:5173`。

默认配置：

- 后端地址：`http://127.0.0.1:18080`
- 前端开发服务器：`http://localhost:5173`
- 开发访问令牌：`dev-token`
- 用户数据目录：`%LOCALAPPDATA%\DataHub`

前端开发环境中的 `/api` 请求会代理到 `127.0.0.1:18080`。如果修改了后端端口或令牌，需要同步调整 Vite 代理及前端 `VITE_TOKEN` 配置。

### 方式二：Electron 开发

先构建后端 jar，再启动 Electron：

```powershell
.\backend\gradlew.bat -p backend bootJar
cd frontend
npm install
npm run dev:electron
```

Electron 开发模式会生成随机访问令牌，使用动态端口启动后端，并自动加载 Vite 前端页面。不要同时使用同一数据目录启动多套后端。

### 环境变量

| 变量 | 默认值 | 用途 |
| --- | --- | --- |
| `DATAHUB_DATA_DIR` | `%LOCALAPPDATA%\DataHub` | SQLite、文件、备份和日志目录 |
| `DATAHUB_PORT` | `18080` | 后端端口；Electron 使用动态端口 |
| `DATAHUB_TOKEN` | `dev-token` | 后端访问令牌；Electron 会生成随机令牌 |
| `VITE_TOKEN` | `dev-token` | 浏览器开发模式下前端携带的令牌 |

接口鉴权请求头为 `X-Auth-Token`。

## 测试与构建验证

后端测试：

```powershell
.\backend\gradlew.bat -p backend test
```

完整后端构建：

```powershell
.\backend\gradlew.bat -p backend build
```

前端类型检查、测试和生产构建：

```powershell
cd frontend
npm run typecheck
npm test
npm run build
```

后端测试覆盖启动与迁移、动态表 CRUD、字段校验、查询分页、单号、关联、回收站、结构迁移、Excel 导入导出、SQL 视图、报表聚合和备份恢复等流程。

## 演示数据

后端启动后，在项目根目录执行：

```powershell
node scripts/seed-demo.mjs
node scripts/seed-view-report.mjs
```

- `seed-demo.mjs`：创建客户、合同、字典、菜单和示例业务数据。
- `seed-view-report.mjs`：创建视图、报表及对应菜单。

演示脚本会写入当前数据目录，请确认后端连接的是预期数据库。

## 制作 Windows EXE 安装包

### 一键打包

在项目根目录执行：

```powershell
.\scripts\package.bat
```

脚本会依次完成后端 jar 构建、jlink 精简 JRE、前端生产构建和 electron-builder NSIS 打包。

最终安装包：

```text
frontend\release\DataHub Desktop Setup 1.0.0.exe
```

仅构建后端、JRE 和前端产物：

```powershell
.\scripts\build.bat
```

### Windows 打包注意事项

1. **批处理换行**

   `.bat` / `.cmd` 必须使用 CRLF 换行。仓库通过 `.gitattributes` 强制 Windows 换行，请勿将构建脚本转换为 LF，否则 PowerShell 调用时可能出现命令解析错误。

2. **非管理员模式的 7zip 补丁**

   如果 electron-builder 在解压 `winCodeSign` 时因 Windows 符号链接权限失败，请执行：

   ```powershell
   powershell -ExecutionPolicy Bypass -File scripts\fix-7za.ps1
   ```

   该补丁只修改 `node_modules` 中的 7zip 工具。每次重新执行 `npm install` 后，如再次遇到相同问题，需要重新执行补丁。

3. **解包目录放在工作区外**

   为避免 IDE 索引进程占用 `app.asar` 导致重打包失败，`package.bat` 使用 `%TEMP%\datahub-dist` 作为临时打包目录，再将最终 Setup.exe 复制到 `frontend\release\`。

4. **构建前检查**

   确认 `JAVA_HOME` 指向 JDK 21，`gradle`、`node`、`npm` 命令可用，并已执行前端 `npm install`。

## 数据与日志位置

默认用户数据目录：

```text
%LOCALAPPDATA%\DataHub\
├── database\       # SQLite 数据库
├── files\          # 上传文件
│   ├── images\     # 图片
│   └── attachments\ # 附件
├── backup\         # 系统备份
├── logs\           # 后端与 Electron 日志
└── temp\           # 临时文件
```

用户数据与安装目录分离，卸载或更新软件不会自动删除该目录。清理数据前请先备份。

## 项目文档

- [产品需求文档 PRD](docs/PRD.md)：产品定位、功能需求和验收标准。
- [架构设计](docs/ARCHITECTURE.md)：总体架构、模块划分、启动机制和核心设计。
- [数据库设计](docs/DATABASE.md)：系统表、动态业务表和字段设计。
- [接口文档](docs/API.md)：后端接口说明。
- [开发与构建指南](docs/DEVELOPMENT.md)：开发、测试、打包和验收流程。
