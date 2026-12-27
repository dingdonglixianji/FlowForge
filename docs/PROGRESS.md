# 实施记录

## M0 环境和基础设施

空目录初始化 Git。Node 24.22.1，npm 11.19.1。系统未配置 Java、Maven、Docker、MySQL 命令。使用项目本地 Corretto 21、IDEA Maven 及 Wrapper。backend 提供健康接口、V1 迁移与 RollbackTest，frontend 提供中文状态组件，deploy 和 scripts 分别支持 Compose 和 Windows 独立实例，.github/workflows/ci.yml 使用真实 MySQL 服务。

npm run build 通过。初次测试数据库未就绪，补齐 MySQL 安装包后需复验。
MySQL 8.4.10 校验后启动，JDK 21 下 mvn test 通过 1/1，空库迁移、任务租户过滤与业务联合回滚均成功。

M0 浏览器验收通过。Chrome 经 Vite 代理读到后端及数据库正常。Windows 正在运行的 jar 阻止重新打包，改用 .local 下的运行副本。Docker 未安装，Compose 与 GitHub 托管 CI 尚未实跑。

## M1 身份、组织、商品

- backend/src 下 V2、identity、catalog、Security、Problems 完成注册登录、企业切换、角色授权、成员启停、商品查询维护和版本冲突检测。frontend/src 下 App、Records、session 完成中文工作台，frontend/smoke.mjs 覆盖真实浏览器操作。
- 首轮 IsolationTest 预期 404 实得 403。测试外层事务让上一请求对最后一名管理员的变更在断言时仍然可见。去掉测试级事务，改用独立测试库和随机邮箱，按请求提交和回滚。该测试会在测试库保留记录。
- 在 backend 按 README 设置测试环境后执行 mvnw.cmd -s ../.local/settings.xml -B test，2 个测试方法通过，失败 0、跳过 0。覆盖 CSRF、401、成员与角色跨企业访问、最后管理员、同 SKU、商品详情和更新隔离、旧上下文、只读权限、版本冲突及引擎事务。Flyway 在测试库反复启动成功。
- 前端 npm run build 通过。首轮浏览器用文本匹配误命中隐藏抽屉标题，改为查找可访问按钮。npm test 在 Chrome 通过，包含角色创建、停用刷新、登录切换。按需注册 Element Plus 后构建 JS 453.35 kB，gzip 161.58 kB。OpenAPI JSON 返回 200。
- 约束见 docs/decisions。下一阶段 M2 实现仓库、供应商和客户、采购草稿行、服务端金额计算及停用商品校验。M3 接入实际审批引擎。

## M2 仓库、往来单位与采购草稿

- V3__purchasing.sql 新增 warehouses、partners、purchase_orders、purchase_items 及角色授权。Accounts 同步新企业初始权限。catalog/Directory 提供资料维护，procurement/Purchases 实现草稿、金额复算、快照及并发版本校验。开发库已从 V2 升到 V3，未清空数据。
- frontend/src 增加 Directory、Picker、Purchases，更新 App、main、Records。按需查询启用资料，采购选择器只在展开和搜索时加载数据，减少编辑多行时的请求。截图见 [采购单](purchase.png)。
- 在 backend 按 README 设置 flowforge_test 后执行 mvnw.cmd -s ../.local/settings.xml -B package。3 个 JUnit 测试方法全部通过，无失败、错误或跳过。IsolationTest 新增采购场景，覆盖角色与本人范围、跨企业单头和明细引用、停用三类资料、重复商品、金额溢出、伪造总额、版本冲突、名称快照和失败后原单保留。Flowable 回滚及 M1 隔离回归通过。
- frontend 执行 npm.cmd run build 与 npm.cmd test。Chrome 首轮选择第二行商品时匹配到关闭中的旧下拉框，改用当前控件的 aria-controls 定位，并修正末尾断言引用的列表变量。重跑 smoke.mjs 和 purchasing.mjs 均通过。验证客户编辑、多行保存、刷新后读取、40.28 元改为 40.48 元，以及停用商品不可新选、旧单保存被拒绝。
- 已通过 5173 代理检查健康接口，后端和数据库均正常。OpenAPI 可访问，资料接口中的 resource 取 warehouses 或 partners。暂未执行 Docker 和托管 CI。M3 将实现规则发布、审批分支、提交及历史版本。

## M3 Flowable 采购审批

### 交付与边界

- backend 的 Engine 与 workflow 包接入 Flowable 7.1.0。V4__approval.sql 增加流程版本、审批轮次、任务索引、审批动作、站内通知、审计日志。提交、处理和撤回与引擎共享本地事务。配置限定一个金额阈值和两条角色串行路径，见 [架构决策 004](decisions/004-workflow.md)。
- frontend/src 的 Workflows、Tasks、Timeline、approval.ts、Purchases、App 和路由提供设计、路径试算、发布、待办、已办、我发起的、单据操作及历史快照。frontend/approval.mjs 使用三组独立账号。截图见 [设计器](workflow.png) 与 [审批详情](approval.png)。

### 测试记录

- 在 backend 使用 README 的 flowforge_test 环境执行 mvnw.cmd -s ../.local/settings.xml -B package。最终 4 个测试方法通过，失败、错误、跳过均为 0。IsolationTest.approval 验证 9,999.99 与 10,000.00 分支、最大阈值精度、发布后旧版本在途、同名跨企业流程、本人兼主管无权自审、越权、拒绝必填、撤回重提与三轮快照。
- 两名主管并发处理同一任务，结果为一次 200、一次 409。停用下一级唯一财务成员后主管审批返回 409，原待办保留，未增加审批动作。恢复成员后同一任务成功继续。RollbackTest 使用运行时引擎验证流程与业务行联合回滚。
- frontend 执行 npm.cmd run build 通过。独立测试服务 8081 和 5174 上 npm.cmd test 的 M1、M2、M3 三条 Chrome 流程通过。三账号 12,000 元订单经历撤回、财务拒绝、修订、重提和批准。最终数据库元数据配置调整后复跑了后端测试与本机启动检查。

### 问题修复与下一步

- 首轮配置类名与引擎 Bean 重名导致启动失败，将实例改名 processEngine。演示库从 V3 升级到 V4 后，早期配置在同一 MySQL 实例检测到了测试库的 ACT 表，误走升级分支并报缺少 ACT_GE_PROPERTY。显式设置当前 JDBC catalog 和 nullDatabaseMeansCurrent 后，演示库独立完成首次建表，未清库。
- 本阶段批准后状态为 APPROVED，不写库存。通知及审计在事务中落库，查询页在 M5 实现。Docker Compose 和托管 CI 未在本机执行。M4 将实现收货、销售与出库、库存余额和流水及幂等并发测试。

## M4 收发货、库存与并发验证

### 实现

- Flyway V5 迁移新增销售单头和明细、库存余额、库存流水和幂等表，原有企业内置角色补齐权限。演示库已从 V4 升级至 V5，保留原业务数据。
- 后端 orders/Orders 共用草稿校验和快照，sales/Sales 处理销售资料，inventory/Posting 负责收货、出库、取消与销售提交，StockQueries 提供库存及来源查询。Idempotency 将 M4 写请求登记和结果与业务变更放在同一事务。
- 前端 Purchases.vue 共用采购和销售表单，Inventory.vue 支持商品和仓库筛选、流水明细与来源单跳转。更新角色授权、导航和请求头。参见 [库存设计](decisions/005-inventory.md) 与 [实测截图](inventory.png)。

### 测试与修复

- 在 JDK 21、MySQL 8.4.10 独立测试库 flowforge_test 执行 Maven Wrapper package。7 个测试方法全部通过，失败、错误和跳过均为 0。执行 `.\scripts\test-inventory.ps1` 单独复验 InventoryTest，3 个测试方法通过。[测试日志摘录](reports/M4.txt)。
- MockMvc 线程屏障并发 10 次同键收货，全部返回相同结果，库存增加 10，只有一笔流水。同键变更版本、换键再次过账均收到 409。初始 10 件，20 张销售单并发各扣一件，10 张出库、10 张库存不足，余额 0，出库流水、审计和成功幂等记录各 10 条。
- 两行销售单第二项无库存，第一项保持 5 件，单据保持 READY，出库流水、审计和幂等记录均未写入。补货后原键重试成功，第一项余 2 件。另验销售草稿归属、停用资料、终态不可改、取消、跨企业 404 及越权 403。
- 新增状态筛选后，Chrome 脚本曾同时匹配隐藏选项和列表标签。限定表格范围后，frontend 运行 npm.cmd run build 及 npm.cmd test 均通过。M1 至 M4 浏览器流程覆盖收货 20 台、销售 6 台、重放真实 HTTP 出库请求、余 14 台、两笔流水及来源单跳转。
- 本机 8080 被 Steam 占用，演示端口调整为 8082，启动脚本、Spring 和 Vite 代理已同步。通过 5173 代理验证数据库与 API 正常。测试端口仍为 5174 和 8081。

### 后续

当前仅支持整单履约，幂等记录未配置过期清理。并发测试验证业务正确性，未测吞吐量及 P95。Docker 和托管 CI 未执行。M5 接入工作台、通知、审计筛选、演示数据与全栈部署。

## M5 工作台、通知、审计与演示

### 交付范围

- 对照 项目规划 完成工作台、收件箱、操作审计、开发数据生成与三分钟场景。Flyway V6 补齐 audit.read 和查询索引。开发库 V5 升级到 V6，保留旧业务数据。本机 5173 代理 8082，重启后旧会话需要重新登录。
- Workspace、ApprovalQueries、Orders、Posting、Accounts 分别负责查询与已读、待办条件、订单可见范围、过账通知与初始化授权。Dashboard.vue、Activity.vue、App.vue、Records.vue、Purchases.vue 接入首页、筛选、权限和跳转。见[架构与面试要点](decisions/006-workspace.md)。
- frontend/demo.mjs 用独立会话经真实 API 创建两家演示企业及所需角色，另有注册时自动创建的个人企业。开发模式停在 A 的流程、采购和销售草稿。实际执行 npm.cmd run demo 后逐个登录七个账号，确认默认角色、采购 12,000 元、销售草稿和 B 余额 1。凭据在本地忽略目录，未写入文档。
- deploy/compose.yaml、两个 Dockerfile、构建上下文白名单及 frontend/nginx.conf 组成全栈。新增 CI compose 作业，在隔离容器执行健康检查与浏览器脚本。仅验证 YAML 语法与上下文路径。本机无 Docker 或 Podman，未实跑镜像构建、Nginx、Compose 或托管 CI。

### 失败与复验

1. 首页调整后 smoke.mjs 在切换企业时误把常驻导航当成页面加载完成，提前点击商品管理，最终等待温度传感器超时。改为清除旧会话视图、路由切换后挂载新上下文，测试等待工作台标题。复跑 M1 至 M5 通过，旧截图保留，测试截图写入 .local。
2. PowerShell 直接传递连写的 MySQL 主机参数时客户端把地址识别为 127。分开传递 -h 与 127.0.0.1 后成功。为迁移测试新建独立空库 flowforge_m5_e4588e0f，临时端口 18085 连续启动同一包两次，两次健康检查通过，均为 6 条成功迁移、16 条权限、0 用户、0 企业、0 流程部署。保留该库，临时服务已退出。
3. JDK 21 和 MySQL 8.4.10 上按 README 设置 flowforge_test 执行 Maven Wrapper package，9 个方法通过。WorkspaceTest 覆盖审计白名单、查询权限、分页、同企业其他收件人、重复已读与跨企业 404。InventoryTest 新增上海零点边界。M1 至 M4 并发、回滚和金额边界测试均通过。
4. frontend 执行 npm.cmd run build、npm.cmd test。真实 Chrome 界面与 HTTP 混合验证，B 的 9,999.99 元只经主管，A 的 12,000 元经过主管及财务。主管处理后财务待办为 1，批准前后库存均为 0。仓管入 20 出 6，同键重放后余 14，流水两笔。B 的 M01 余 1，读取 A 采购和销售详情均为 404。回 A 核对审批人、仓管、来源单、审计筛选和七天合计。见[测试摘录](reports/M5.txt)与[工作台截图](dashboard.png)。

### 剩余事项

容器实跑仍是 M5 部署验收缺口。按 README 在 Docker 环境启动后，从 frontend 执行 node demo.mjs --compose-test 可走 Nginx 复验，会新增随机测试数据，请使用独立开发栈。M6 继续压测、SQL 执行计划、交互优化、录屏与简历材料。现有并发断言只证明正确性，未测吞吐量和 P95。

## M6 压测、SQL、交互和求职材料

### 实施与测量

- frontend/demo.mjs 复用真实演示夹具，load.mjs 增加 16 并发同仓同商品出库和 1、8、16 并发工作台读取。独立测试库运行三轮，每轮 320 笔出库全部成功，库存从 1,920 变为 0，321 笔不同来源流水、320 笔出库审计、待出库 0。第三轮追加 30 秒工作台读取，29,426 次，P95 20.15 ms，错误 0。scripts/check-load.mjs 已复算三个目录的全部样本。
- Workspace.java 将七日流水查询改为先做时间范围过滤与日聚合，再左连接日期。scripts/explain.ps1 保留旧 SQL 并提取现行 SQL，在同一测试租户交替执行 EXPLAIN ANALYZE。扫描 321 行的循环数从 7 变为 1，五轮结束耗时中位数 3.55 ms 降至 0.677 ms。HTTP 出库 P95 首轮复测从 77.48 ms 增到 91.02 ms，再测为 72.22 ms，未据此宣称写性能提升。见[报告与逐请求数据](reports/M6/README.md)、[决策及面试复现](decisions/007-performance.md)。
- Dashboard、Inventory、Purchases、Activity 增加周合计、直接打开流水、来源单返回、单商品过账数量提示、查询重置和失败重试。开发端口 8082 已换用 M6 包，经 5173 检查 API 与数据库正常。原数据保留，原登录会话需重新登录。

### 失败与复验

- MySQL 命令行初测未设 UTC，查询显示全零。脚本固定会话时区后，七行均一致，当日入库与出库各 1,920。Maven package 在 flowforge_test 上通过 9 个方法，含上海时间窗口边界、并发及租户隔离。
- 首次构建因库存空态模板双引号嵌套失败，修正后构建通过。Vite 仍保留之前的错误遮罩导致 Chrome 无法点击注册，重新加载配置后 npm.cmd test 全部通过，包括 M6 新增跳转和重置断言。
- 独立 Compose CLI v2.39.4 校验下载摘要后，config --quiet 返回 0。执行 up --build --wait 时沙箱和宿主环境都缺少 docker_engine 管道，没有可用 WSL。使用 scripts/test-nginx.ps1 在本机 Nginx 1.28.0 加载生产构建，8180 代理 8081，配置、健康与完整业务验收通过。CI 增加重建容器后的命名卷数据校验，未执行托管 CI。

### 交付与余项

frontend/record.mjs、encode.mjs 采集 Chrome 视口并按章节调速，输出[三分钟演示](FlowForge-M6.mp4)。FFmpeg 全片解码通过，1440 × 1000、12 fps、2,160 帧，抽查了采购与最后审批记录的字幕画面。复现命令在 [录屏指南](DEVELOPMENT.md#重新录屏)。剩余验收为在可用 Linux 容器引擎上执行 Compose 启动、浏览器回归和重建后持久化检查。无公网发布。

### 2026-12-20 本机 Docker 安装与重启前检查

- 固件虚拟化与二级地址转换均已开启。通过管理员 DISM 启用 VirtualMachinePlatform，使用 /NoRestart，返回 3010。系统 RebootPending 为真。没有自动重启电脑。
- winget 安装 Microsoft.WSL 首次报 0x80073d28，管理员安装成功。实测 WSL 3.0.5.0、默认版本 2、Docker Desktop 4.103.0、Docker CLI 29.10.2 和 Compose 5.8.1。
- 新增 scripts/test-compose.ps1。首次执行通过 config --quiet，停在 docker info。Docker Desktop 状态从 starting 转为 stopped，日志 hasNoVirtualization 为真，Windows HypervisorPresent 为假。wsl --status 确认当前无法启动 WSL 2。需要先重启 Windows 使虚拟机平台生效。
- 容器构建、容器内业务回归、重建后的数据对照尚未执行。后续按[部署复验步骤](DEVELOPMENT.md#部署复验)继续。此前宿主机 Nginx 验收保留为独立证据。

### 2026-12-20 重启后 M6 剩余验收通过

Windows 重启后 HypervisorPresent 为真，docker-desktop 在 WSL 2 运行。Docker Engine 29.10.2、Compose v5.8.1 已启动。运行 `.\scripts\test-compose.ps1` 完成独立项目构建、Chrome 端到端测试、强制重建和数据库对账。三个容器 ID 全部变化，MySQL 卷保持不变，重建前后 22 行快照完全一致。重建后首页 200，API 与数据库均健康。见[运行日志、快照和复现说明](reports/M6/README.md#容器重建复验)。

验收栈保留在 127.0.0.1:8180。[部署指南](DEVELOPMENT.md#部署复验)提供本次项目的停止和恢复命令。未改动宿主开发库，未发布公网。后续托管 CI 的 verify 和 compose 作业均通过，见[GitHub Actions 运行记录](https://github.com/dingdonglixianji/FlowForge/actions/runs/51619196033)。
