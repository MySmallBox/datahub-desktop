# DataHub Desktop · 轻量级低代码数据管理平台

让没有编程经验的用户，也能通过可视化配置，快速搭建属于自己的数据管理系统。

- 产品基准需求：[docs/PRD.md](docs/PRD.md)
- 架构设计：[docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)
- 数据库设计：[docs/DATABASE.md](docs/DATABASE.md)
- 接口文档：[docs/API.md](docs/API.md)
- 开发/构建/验收：[docs/DEVELOPMENT.md](docs/DEVELOPMENT.md)

## 技术栈
Electron + Vue 3 + TypeScript + Element Plus + Vite · Java 21 + Spring Boot 3 + Gradle ·
MyBatis-Plus + SQLite（WAL）· Flyway · EasyExcel · JSqlParser · ECharts

## 核心能力
- 动态数据管理：自定义数据表/字段/关联/索引，元数据驱动动态物理表与结构迁移
- 可视化页面设计：表单/列表设计器、动态菜单，前台页面零代码生成
- 数据统计分析：分组汇总、时间粒度、六种指标、ECharts 图表
- Excel 数据交换：模板/批量导入（两种策略）/导出/错误明细
- 系统管理：一致性备份恢复、操作日志、回收站、文件管理

## 快速开始
```bash
cd backend && gradle bootRun
cd frontend && npm install && npm run dev
```
详见 [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md)。