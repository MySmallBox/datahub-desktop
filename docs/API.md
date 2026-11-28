# DataHub Desktop 接口文档（API.md）

统一响应：`{ success, code, message, data }`；分页 data：`{ records, total, page, size }`。
鉴权：所有 `/api/**`（除 `/api/system/health`）需 `X-Auth-Token` 头；GET 请求可用查询参数 `X-Auth-Token`（浏览器预览/下载）。
错误码：200 成功 / 400 校验 / 401 令牌 / 403 禁止 / 404 不存在 / 409 冲突 / 500 内部。

## 数据表与字段
| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | /api/tables | 表列表 |
| POST | /api/tables | 建表（含初始字段，自动建物理表） |
| GET | /api/tables/{code} | 详情（表+字段+关联+单号+索引+数据量） |
| PUT | /api/tables/{code} | 改名称/描述/状态 |
| DELETE | /api/tables/{code}?confirm= | 删除（先返回影响报告，confirm=true 执行） |
| GET/POST | /api/tables/{code}/fields | 字段列表/新增 |
| PUT | /api/tables/{code}/fields/{fc} | 修改（结构变更先返回 needConfirm 风险报告） |
| DELETE | /api/tables/{code}/fields/{fc}?confirm= | 删除字段（保留备份表） |
| GET/POST/DELETE | /api/tables/{code}/indexes[/{id}] | 索引管理 |

## 动态数据
| 方法 | 路径 | 说明 |
| --- | --- | --- |
| POST | /api/data/{code}/query | 结构化查询（conditions/keyword/sorts/page/size） |
| GET | /api/data/{code} | 简单查询 |
| GET/POST | /api/data/{code}[/{id}] | 详情/新增 |
| PUT/DELETE | /api/data/{code}/{id} | 修改/逻辑删除 |
| POST | /api/data/{code}/batch-delete | 批量删除 |
| GET | /api/data/{code}/recycle | 回收站 |
| POST | /api/data/{code}/recycle/{id}/restore | 恢复（重校验唯一/关联） |
| DELETE | /api/data/{code}/recycle/{id} | 永久删除 |
| GET | /api/data/{code}/relation-options/{fc} | 关联下拉搜索 |

查询条件操作符：EQ NE LIKE GT GE LT LE BETWEEN IN IS_NULL IS_NOT_NULL（按字段类型限制）。

## 字典 / 布局 / 菜单
- /api/dictionaries[/{code}]，/api/dictionaries/{code}/items[/{id}]，PUT /api/dictionaries/{code}/items-sort
- /api/layouts/{code}/form|list|detail（GET/PUT）
- /api/menus/tree?enabledOnly=，POST /api/menus，PUT/DELETE /api/menus/{id}，PUT /api/menus/sort

## 视图
- /api/views[/{code}]（GET/POST/PUT/DELETE）
- POST /api/views/execute {sql,limit}（安全校验+只读执行+耗时）
- POST /api/views/{code}/detect-fields；PUT /api/views/{code}/fields
- POST /api/views/{code}/query（筛选/排序/分页）
- PUT /api/views/{code}/mapping（写入映射）
- PUT/POST/DELETE /api/views/{code}/data[/{pk}]（映射写入）

## 报表
- /api/reports[/{code}]（GET/POST/PUT/DELETE）
- GET /api/reports/{code}/data → {columns, rows, chartType}

## Excel / 文件
- GET `/api/excel/{code}/templates`：导入/导出模板列表，自动确保两类默认模板存在。
- GET `/api/excel/{code}/templates/{type}/{templateCode}`：模板详情，`type` 为 `IMPORT|EXPORT`。
- POST `/api/excel/{code}/templates/{type}` `{templateCode,templateName,sourceTemplateCode}`：从来源模板克隆新模板。
- PUT `/api/excel/{code}/templates/{type}/{templateCode}` `{templateName,fields:[{fieldCode,header}]}`：保存字段顺序和自定义表头。
- PUT `/api/excel/{code}/templates/{type}/{templateCode}/default`：设为当前类型默认模板。
- DELETE `/api/excel/{code}/templates/{type}/{templateCode}`：删除非默认模板；`DEFAULT` 和当前默认模板不可删除。
- GET `/api/excel/{code}/template?templateCode=`：下载导入模板，省略模板编码时使用默认导入模板。
- POST `/api/excel/{code}/export` `{scope,templateCode,query}`：按导出模板生成 Excel，不再接收 `fieldCodes`。
- POST `/api/excel/{code}/import?strategy=ALL|PARTIAL&templateCode=`（multipart）→ `{total,success,failed,errors,failedRows,headers}`；按模板表头映射，省略模板编码时使用默认导入模板。
- POST `/api/excel/error-file` `{headers,rows}`
- POST `/api/files/upload?kind=image|attachment`；GET `/api/files[/{id}/info|download|preview]`；DELETE `/api/files/{id}`

## 系统
- GET/PUT /api/system/config
- GET /api/system/backups；POST /api/system/backup；POST /api/system/restore（multipart zip）
- GET /api/system/logs?operType=&targetCode=&page=&size=
- GET /api/system/health；POST /api/system/shutdown