# 开发与构建指南（DEVELOPMENT.md）

## 环境要求
- JDK 21（JAVA_HOME 指向即可，无需入 PATH）
- Gradle 8.11+
- Node 18+（npm 源建议 npmmirror）

## 开发模式
```bash
# 后端（固定端口 18080，dev 令牌）
cd backend
gradle bootRun            # 或 gradle bootJar 后 java -jar build/libs/datahub-backend.jar

# 前端（代理 /api → 127.0.0.1:18080）
cd frontend
npm install
npm run dev               # http://localhost:5173

# Electron 开发（真实启动链路：动态端口+令牌）
npm run dev:electron
```

## 测试
```bash
cd backend && gradle test
```
覆盖：启动/迁移/鉴权、动态引擎 CRUD/校验/查询/单号/关联/回收站、结构迁移与预检查、
Excel 两种导入策略、视图 SQL 安全/查询/写入映射、报表年度聚合（PRD 示例）、备份恢复 round-trip。

## 演示数据
```bash
node scripts/seed-demo.mjs          # 客户/合同/字典/菜单/示例数据
node scripts/seed-view-report.mjs   # 视图/报表/报表菜单
```

## 构建安装包
```bash
scripts\build.bat       # bootJar + jlink 精简 JRE + 前端 dist
scripts\package.bat     # build + electron-builder NSIS → frontend/release/Setup.exe
```
- 用户数据目录：%LOCALAPPDATA%/DataHub（database/files/backup/logs/temp），与安装目录分离。
- 安装包内置 jlink JRE，目标机器无需 Java/Node/数据库。

### Windows 非管理员打包补丁（重要）
electron-builder 解压 winCodeSign 时含 macOS 符号链接，非管理员 Windows 进程无
`SeCreateSymbolicLinkPrivilege` 会失败。本仓库用 7za 包装器在解压时排除 darwin 目录：
- 源码：`frontend/build-tools/7za-wrapper.cs`
- **每次 `npm install` 后**执行：`powershell -ExecutionPolicy Bypass -File scripts\fix-7za.ps1`
  （将 7zip-bin 的 7za.exe 重命名为 7za-real.exe 并编译包装器顶替）
- 该补丁仅改 node_modules，不改系统设置；如以管理员/开发者模式运行则无需补丁。

### 解包目录放 workspace 外（重要）
IDE（Qoder）索引进程会持有 workspace 内 `win-unpacked/resources/app.asar` 的文件句柄，
导致 electron-builder 重打包时 `EnsureEmptyDir` 删除失败。故 `scripts/package.bat` 使用
`-c.directories.output=%TEMP%\datahub-dist`（workspace 外），仅将最终 Setup.exe 拷回
`frontend/release/`。手动打包时 likewise 指定 workspace 外输出目录。

## 验收（PRD 第 19 章）
按 docs/PRD.md 验收表逐项操作：建表→字段→结构同步→新增/修改/查询/删除→关联→字典→
表单/列表设计→菜单→导入导出→年度统计→只读视图→文件上传下载→备份恢复→安装后桌面运行。