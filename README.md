# FlowForge · 多租户进销存与审批平台

FlowForge 帮助企业把采购审批、仓库收货和销售出库串在一起。采购员可以查看当前审批节点，仓管可以核对待收发数量，审计员可以从一笔库存变动追溯到原单、审批意见和操作人。

[三分钟演示视频](docs/FlowForge-M6.mp4) · [快速启动](#快速启动) · [系统架构](#系统架构) · [压测结果](#压测结果) · [持续集成](https://github.com/dingdonglixianji/FlowForge/actions/workflows/ci.yml)

![企业工作台，汇总审批待办、待收货、待出库和近七日库存变动](docs/dashboard.png)

## 一张采购单如何变成库存

演示中，企业 A 采购 20 台单价 600 元的设备。采购额达到 1 万元，系统在主管审批后追加财务审批。**审批通过时库存仍为 0**。仓管确认收货后，库存增加到 20 台。

销售出库 6 台后，余额为 **14 台**。用相同请求键重试出库，库存仍为 14 台，流水只有入库和出库两笔。切换到企业 B，同一 SKU 的余额为 1 台，访问 A 的单据返回 404。

| [配置金额分支](docs/workflow.png) | [核对审批快照](docs/approval.png) |
|:---:|:---:|
| ![按金额配置主管和财务节点](docs/workflow.png) | ![财务审批与本轮提交快照](docs/approval.png) |
| [从库存流水打开原单](docs/inventory.png) | [按操作筛选审计记录](docs/audit.png) |
| ![库存余额与出入库流水](docs/inventory.png) | ![审计记录与筛选条件](docs/audit.png) |

[分角色演示步骤](docs/DEVELOPMENT.md#三分钟演示) · [站内通知](docs/inbox.png) · [端到端测试脚本](frontend/demo.mjs)

## 系统架构

![浏览器通过 Nginx 访问 Vue 与 Spring Boot，业务模块和内嵌 Flowable 共用 MySQL](docs/architecture.svg)

后端采用模块化单体。Docker Compose 只向宿主机开放 Nginx 的回环端口，浏览器通过同一来源访问页面和 `/api`。Flowable 嵌入应用进程，与业务代码共用数据源和 Spring 事务管理器。

| 层次 | 技术选型 |
|---|---|
| Web | Vue 3、TypeScript、Pinia、Element Plus、Vite |
| 应用 | Java 21、Spring Boot 3.5、Spring Security、Flowable 7 |
| 数据 | MySQL 8.4、Flyway、MyBatis、JdbcTemplate |
| 交付与测试 | Docker Compose、Nginx、GitHub Actions、MockMvc、Playwright |

## 关键设计

| 业务风险 | 处理方式 |
|---|---|
| 切换企业后误提交旧表单 | [企业上下文与 RBAC](docs/decisions/002-identity.md)将会话绑定到当前企业。切换后旧表单的 `X-Context` 失效，返回 409。每次请求重新检查成员状态与权限。 |
| 审批规则变更影响在途订单 | [流程版本与事务](docs/decisions/004-workflow.md)将每轮提交绑定到已发布的流程定义并保留单据快照。引擎推进和业务写入在同一事务内完成，任一步失败则共同回滚。 |
| 多张销售单争抢最后一件库存 | [库存过账](backend/src/main/java/cn/flowforge/inventory/Posting.java)按商品 ID 顺序处理明细，用 `WHERE qty >= ?` 限制扣减。任意一行库存不足，整单回滚。 |
| 网络超时导致收发货重复执行 | [幂等处理](backend/src/main/java/cn/flowforge/orders/Idempotency.java)按企业、成员、操作和请求键识别重试。相同请求重放成功响应，复用键但变更参数返回 409。 |
| 通知与操作记录泄露 | [通知与审计](docs/decisions/006-workspace.md)按收件人限制通知访问，审计查询要求企业内授权，日志不保存请求体、Cookie 或口令。 |

**并发正确性**　在真实 MySQL 上，20 张销售单同时争抢 10 件库存，10 张成功、10 张库存不足，最终余额为 0，产生 10 笔出库流水。另一次测试并发提交 10 个同键收货请求，只产生 1 笔入库流水。[测试代码](backend/src/test/java/cn/flowforge/InventoryTest.java) · [复现步骤](docs/DEVELOPMENT.md#并发复现)

## 压测结果

在同一台 i7-13650HX 主机上运行应用、MySQL 和负载发生器。Playwright 通过回环 HTTP 直连后端，每组请求共用一个已登录会话。下表取自[同一轮复测](docs/reports/M6/sustained/summary.json)。

| 场景 | 并发数 | 请求数 | 请求/秒 | P95 | 错误数 |
|---|---:|---:|---:|---:|---:|
| 工作台持续读取 30 秒 | 16 | 29,426 | 980.68 | 20.15 ms | 0 |
| 同仓库、同 SKU 出库 | 16 | 320 | 238.08 | 72.22 ms | 0 |

每张销售单出库 6 台，库存从 1,920 台降至 0，320 条出库审计与单据逐一对应。以上结果仅反映本机短时负载，不能推算线上容量或独立用户数。

**七日库存查询优化**　先按上海时间过滤并按日汇总流水，再与七天日期表左连接，保留无流水的日期。在同一租户的 321 笔流水上，流水表扫描从 7 次降至 1 次。五轮交替执行的 SQL 耗时中位数从 **3.55 ms 降至 0.677 ms**。该指标来自 MySQL 执行计划，HTTP 端到端耗时见上表。

[完整报告与测量限制](docs/reports/M6/README.md) · [逐请求样本](docs/reports/M6/sustained/sustain.json) · [执行计划](docs/reports/M6/plan.txt) · [SQL 设计取舍](docs/decisions/007-performance.md)

## 快速启动

需要支持 Linux 容器和 `--wait` 的 Docker Compose，以及空闲的本机 8180 端口。在仓库根目录使用 PowerShell 运行。首次启动会构建镜像并初始化数据库。若已有 `.env`，请保留与现有数据卷匹配的两个数据库密码，变量名见 [.env.example](.env.example)。

```powershell
if (!(Test-Path .env)) {
  "DB_PASSWORD=$([guid]::NewGuid().ToString('N'))","MYSQL_ROOT_PASSWORD=$([guid]::NewGuid().ToString('N'))" | Set-Content .env -Encoding ascii
}
docker compose --env-file .env -f deploy/compose.yaml up --build --wait --wait-timeout 240
Invoke-RestMethod http://127.0.0.1:8180/api/v1/health
```

打开 [FlowForge](http://127.0.0.1:8180) 注册企业。

**可选演示数据**　默认启动不会创建演示账号。安装 Node.js 24 后，可在本地开发环境执行以下命令。每次运行都会新增一组企业、账号和草稿，登录信息保存在脚本打印的 `.local/demo-*.json` 中，请勿分享或提交。

```powershell
Push-Location frontend
npm.cmd ci
node demo.mjs --compose-dev
Pop-Location
```

停止服务并保留 MySQL 命名卷。

```powershell
docker compose --env-file .env -f deploy/compose.yaml down
```

此配置用于本地演示。部署到公网前需要配置 HTTPS、安全 Cookie 和独立的密钥管理。

## 代码与文档

| 路径 | 内容 |
|---|---|
| [backend](backend/src/main/java/cn/flowforge) | 企业身份、商品、订单、审批、库存和工作台 |
| [frontend](frontend/src) | Vue 页面、路由、会话与业务组件 |
| [deploy](deploy) | Compose 服务编排，配套 [Nginx 配置](frontend/nginx.conf) |
| [scripts](scripts) | 本地启动、并发回归、压测复算与容器重建检查 |
| [docs/decisions](docs/decisions) | 架构决策、事务边界与实现取舍 |
| [开发与验收指南](docs/DEVELOPMENT.md) | Windows 开发环境、接口示例、录屏、测试与部署复验 |
| [开发记录](docs/PROGRESS.md) | 阶段进度、失败用例与复验结果 |
