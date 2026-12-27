# FlowForge 开发与验收指南

[返回项目首页](../README.md) · [本地运行](#windows-本地运行) · [三分钟演示](#三分钟演示) · [部署复验](#部署复验) · [并发复现](#并发复现)

命令默认从仓库根目录执行。阶段编号对应[开发记录](PROGRESS.md)。

## M6 性能复测与演示录制

[三分钟演示 MP4](FlowForge-M6.mp4) · [压测与部署报告](reports/M6/README.md) · [SQL 设计取舍](decisions/007-performance.md)

从下方 Windows 本地运行和 Chrome 自动验收步骤启动 MySQL、8081 测试后端与 5174 测试前端。使用新 PowerShell 终端，在仓库根目录执行。测试只向独立测试库追加随机企业，保留旧数据。运行压测期间不要同时跑回归或录屏。

```powershell
Push-Location frontend
npm.cmd ci
npm.cmd run build
npm.cmd test
node demo.mjs --load --sustain
Pop-Location
$run = Get-ChildItem .local -Directory -Filter 'load-*' | Sort-Object LastWriteTime -Descending | Select-Object -First 1
node scripts/check-load.mjs $run.FullName
$summary = Get-Content (Join-Path $run.FullName 'summary.json') -Raw | ConvertFrom-Json
.\scripts\explain.ps1 -Tenant $summary.tenant | Tee-Object (Join-Path $run.FullName 'plan.txt')
node scripts/check-load.mjs docs/reports/M6/before docs/reports/M6/after docs/reports/M6/sustained
```

若已经安装依赖并运行 Vite，跳过 npm ci，避免替换运行中的依赖。压测直接访问 8081，省略 --sustain 可只跑 320 单出库和三档工作台短测。原始样本位于 .local/load-时间戳。SQL 对照脚本使用 .local 下的 MySQL 客户端和本地测试库，自动从 Workspace.java 提取现行查询，并读取 scripts/dashboard-before.sql。请在生成数据后七日内运行。旧版 HTTP 基线来自升级前的服务，当前版本可重测新版与同库新旧 SQL，可直接复算旧版留档。

本机 16 并发持续读取工作台 30 秒，29,426 次完成，P95 20.15 ms，错误率 0%。三轮出库测试每轮 320 张单，1,920 台降到 0，流水和审计全部对平。详见报告中的单会话与硬件限制。

### 重新录屏

需要 Chrome 和支持 libass、libx264 的 FFmpeg。录制仅操作 5174 测试前端。先运行下列命令，若 ffmpeg 不在 PATH 中，在编码前将环境变量 FFMPEG 设置为 ffmpeg.exe 的绝对路径。

```powershell
Push-Location frontend
node demo.mjs --record
if ($LASTEXITCODE) { throw '录屏失败，请检查测试服务' }
$movie = Get-ChildItem ../.local -Directory -Filter 'movie-*' | Sort-Object LastWriteTime -Descending | Select-Object -First 1
node encode.mjs $movie.FullName
Pop-Location
```

编码会覆盖 docs/FlowForge-M6.mp4。录屏按 18 个业务步骤采集 Chrome 视口，逐段调整播放速度到 10 秒并叠加中文字幕，无旁白。原始帧和时间戳保留在本机 .local。视频从规则发布开始，账号、基础资料和草稿由真实接口预先创建。

### 部署复验

2026-12-20 已在 Docker Desktop 4.103.0、WSL 2、Linux Engine 29.10.2 和 Compose v5.8.1 上通过全栈验收。Chrome 经 Nginx 完成双企业演示，三个容器强制重建后仍健康，MySQL 命名卷不变，22 行对账快照逐字节一致。见[部署证据](reports/M6/README.md#容器重建复验)。

启动 Docker Desktop，确认使用 Linux 容器。在项目根目录用 PowerShell 7 运行以下命令。需要 Chrome、Node 24 和空闲的本机 8180 端口。脚本会创建独立的随机项目和命名卷，无需启动宿主机 MySQL、Java 或 Vite。若已有验收栈占用端口，请先用下方停止命令释放端口。

```powershell
docker info --format '{{.OSType}}'
.\scripts\test-compose.ps1
```

脚本构建并启动三项服务，通过 Nginx 执行 Chrome 端到端脚本，再用 `--force-recreate` 重建容器。核对三个容器 ID 均变化、MySQL 卷名保持不变、健康检查正常，并逐行比较库存余额、三笔流水、订单、审批轮次和审计。只有完整通过才写出 `.local/flowforgecheck*/verified.json`。同目录的 .env 含随机数据库凭据，请勿分享。脚本保留容器和卷，结束时打印停止命令。托管 CI 另在独立环境中验证重建前后的流水数量，见[GitHub Actions 运行记录](https://github.com/dingdonglixianji/FlowForge/actions/runs/51619196033)。

本次验收栈使用 http://127.0.0.1:8180 ，数据库与 Windows 开发库相互独立。测试账号使用随机密码，不复用 5173 的凭据。如需手动演示，在 frontend 运行 `node demo.mjs --compose-dev` 另建一组可登录的演示账号。以下命令在仓库根目录管理本次验收栈，其他运行请替换项目名。

```powershell
$project = 'flowforgecheckfe4c64f358'
docker compose --env-file ".local/$project/.env" -p $project -f deploy/compose.yaml ps
# 停止并保留数据卷
docker compose --env-file ".local/$project/.env" -p $project -f deploy/compose.yaml down
# 使用同一卷恢复
docker compose --env-file ".local/$project/.env" -p $project -f deploy/compose.yaml up -d --wait
```

已另行验证本机 Nginx 同源链路。将 Windows Nginx 1.28.0 解压为 .local/nginx-1.28.0，确保测试后端 8081 可用、8180 空闲且已生成 frontend/dist。在根目录运行 `.\scripts\test-nginx.ps1`。它复用 frontend/nginx.conf，替换监听地址、静态目录和 API 地址，运行配置检查、健康检查和 Chrome 验收后退出临时代理。

## M5 快速演示

启动 Windows 服务后打开 [数据工作台](http://127.0.0.1:5173/#/dashboard)。首次准备数据时在 frontend 执行 `npm.cmd run demo`。仅在本机开发环境执行一次即可。该命令通过真实 HTTP 接口创建一组随机账号、企业与单据，每次执行都会新增一组，已有数据保留。启动应用和迁移不会加载演示数据。凭据写入命令打印的 `.local/demo-随机串.json`，仅供本机使用，勿上传或截图。

### 三分钟演示

提前用独立浏览器配置文件分别登录下面的账号。普通标签页会共享会话。注册接口会给每个新账号创建自己的企业，演示时选择海川制造 A。北辰工业 B 已通过 9,999.99 元的单节点审批收货 1 台。

| 时间 | 账号与操作 | 预期 |
|---|---|---|
| 0:00 | admin 在流程设计发布已有草稿 | 低于一万元走主管，达到一万元增加财务 |
| 0:25 | buy 打开采购订单中的 20 台 × 600 元草稿并提交，lead 通过 | finance 工作台显示 1 个待办，store 库存无余额行，数量为 0 |
| 1:00 | finance 通过，store 刷新工作台，从待收货进入详情确认收货 | 批准时仍为 0，收货后 20 台 |
| 1:30 | sell 提交已有 6 台销售草稿，store 从待出库确认出库 | 余 14 台。用浏览器网络面板重发同一 ship 请求，保留原始请求键、会话和请求体，刷新后仍为两笔流水 |
| 2:10 | admin 切到 B，以审计员查看 M01 和 A 的单据 | B 余 1 台。用 B 当前会话和 X-Context 请求 A 的采购、销售详情均为 404 |
| 2:35 | admin 切回 A，从库存流水打开采购单，查看审批时间线，再在操作审计筛选出库 | 核对申请人、主管、财务、仓管与来源单。adminb 是 B 管理员 |

自动复现使用下文 8081 与 5174 测试服务，在 frontend 执行 `node demo.mjs --test`。该脚本混合使用 Playwright 浏览器和真实 HTTP 会话，自动执行同键重放及跨租户请求。完整回归 `npm.cmd test` 还会操作 Chrome 中的流程发布、审批、收货和出库界面。测试使用独立随机数据，保留手动演示的草稿。

![数据工作台](dashboard.png)

[站内通知截图](inbox.png) · [操作审计截图](audit.png)

### 工作台与追溯接口

沿用 /api/v1、X-Context 和写请求 CSRF 约定。列表支持 page、size，默认每页 20 条，上限 100。

| 接口 | 范围和筛选 |
|---|---|
| GET /dashboard | 当前角色可处理的待办、本人未读数、可见的待收货与待出库数。inventory.read 可看包含今天的上海时间七个自然日，汇总各商品过账数量，不做单位换算 |
| GET /notifications | 仅本企业当前成员，onlyUnread=true 仅未读 |
| POST /notifications/{id}/read | 请求体为 {}，重复读取保留首次时间，其他收件人的记录返回 404 |
| GET /audit-logs | audit.read，管理员、审计员默认拥有。action、traceId 精确查询，actor 邮箱与 resource 路径包含匹配。记录流程发布、采购审批及履约状态变更，不记录请求体、Cookie 和口令 |

暂不提供推送或自动刷新，跨账号操作后点刷新。详见[设计取舍](decisions/006-workspace.md)及[测试证据](reports/M5.txt)。

### Docker Compose 全栈部署

需 Docker Compose v2 与 Linux 容器。仓库根目录执行以下 PowerShell 命令。若已有 .env，保留原有数据库密码。首次启动需要拉取镜像、Maven 和 npm 依赖。

```powershell
if (!(Test-Path .env)) {
  "DB_PASSWORD=$([guid]::NewGuid().ToString('N'))","MYSQL_ROOT_PASSWORD=$([guid]::NewGuid().ToString('N'))" | Set-Content .env -Encoding ascii
}
docker compose --env-file .env -f deploy/compose.yaml config --quiet
docker compose --env-file .env -f deploy/compose.yaml up --build --wait --wait-timeout 240
Invoke-RestMethod http://127.0.0.1:8180/api/v1/health
docker compose --env-file .env -f deploy/compose.yaml ps
```

浏览器访问 http://127.0.0.1:8180 。Nginx 提供 Vue 静态文件并保留 /api 路径代理至 api:8082，数据库地址为 mysql:3306。宿主机仅绑定回环 8180。可选开发数据在 frontend 执行 `npm.cmd ci` 后运行 `node demo.mjs --compose-dev`。停止用 `docker compose --env-file .env -f deploy/compose.yaml down`，保留命名卷。该配置面向本机，生产还需 HTTPS、Secure Cookie 与独立密钥管理。当前本机安装和验收状态见上方部署复验。

## Windows 本地运行

需要 JDK 21、Node 24、MySQL 8.4。下列命令从仓库根目录运行。

1. 将 MySQL 官方 Windows ZIP 解压到 .local，保留 mysql-8.4.x-winx64 这一层目录。在独立终端执行 `.\scripts\local-db.ps1`。首次启动生成随机凭据、开发库及测试库。仅供本地开发，请保护 .local 下的凭据。
2. 新终端执行

```powershell
$env:DB_PASSWORD=Get-Content .local/password
cd backend
.\mvnw.cmd spring-boot:run
```

3. 另一终端运行 `cd frontend; npm.cmd ci; npm.cmd run dev -- --host 127.0.0.1`。访问 http://127.0.0.1:5173 。健康检查 http://127.0.0.1:8082/api/v1/health 。接口文档 http://127.0.0.1:8082/swagger-ui/index.html 。本机 8080 已被其他应用占用，演示后端默认使用 8082。
4. 测试时在后端终端设置 `$env:DB_NAME='flowforge_test'`，执行 `.\mvnw.cmd test`。开发时恢复为 flowforge。前端执行 `npm.cmd run build`。

容器方式见下方全栈部署。Compose 的 MySQL 仅开放给容器网络，宿主机测试使用独立的 flowforge_test。

```mermaid
flowchart LR
  Vue --> Nginx
  Nginx -->|同源 /api| Spring[Spring Boot 模块化单体]
  Spring --> MySQL
  Spring -->|共享事务| Flowable
  Flowable --> MySQL
```

详见 [实施记录](PROGRESS.md)。

## 本机快捷启动与验收

本工作区已经准备好 .local 下的 JDK、MySQL 和 backend/target 下的可执行包。先访问 http://127.0.0.1:5173 ，若已在运行则无需重复启动。重启电脑后从项目根目录分三个 PowerShell 终端执行以下命令，每行一个终端。等待数据库 ready 后启动后端。

```powershell
.\scripts\local-db.ps1
.\scripts\api.ps1
cd frontend; npm.cmd run dev -- --host 127.0.0.1
```

修改后端源码后重新打包。以下命令使用本机 JDK 和本地网络配置。在无代理环境去掉 -s 及其参数。切勿把 .local 加入版本库。

```powershell
$env:JAVA_HOME=(Resolve-Path .local/jdk21*).Path
$env:DB_PASSWORD=Get-Content .local/password
$env:DB_NAME='flowforge_test'
cd backend
.\mvnw.cmd -s ../.local/settings.xml -B package
```

### 演示账号与操作

1. 注册企业甲和邮箱 A，打开商品管理，新建 W-100 商品，退出。注册企业乙和另一个邮箱 B，在乙新建同编码、不同名称的商品。
2. 在乙的企业成员中添加已注册邮箱 A，选择审计员。退出并用 A 登录，核对甲的商品可编辑。
3. 从顶部切换到乙，重新打开商品管理，同一编码显示乙的商品且仅可查看。可打开两个标签页，一个切换企业后另一个提交旧商品表单，应提示刷新。
4. 通过角色权限页可新建自定义角色，成员可同时拥有多个角色。管理员角色受保护。

![登录页](login.png)
![切换到审计员](products.png)

### Chrome 自动验收

需要本机 Chrome，使用独立数据库 flowforge_test。新开两个终端分别执行前两行，服务启动后在第三个终端执行最后一行。脚本创建随机测试账号，截图写入 .local。

```powershell
.\scripts\api.ps1 -TestServer
cd frontend; $env:API_TARGET='http://127.0.0.1:8081'; npm.cmd run dev -- --host 127.0.0.1 --port 5174 --strictPort
cd frontend; npm.cmd test
```

### M1 数据关系

```mermaid
erDiagram
  users ||--o{ memberships : joins
  tenants ||--o{ memberships : includes
  tenants ||--o{ roles : defines
  memberships ||--o{ member_roles : assigned
  roles ||--o{ member_roles : grants
  roles ||--o{ role_permissions : contains
  permissions ||--o{ role_permissions : maps
  tenants ||--o{ products : owns
  memberships ||--o{ products : creates
```

已实现 M0 至 M6 的业务与测试功能，可从企业注册演示到采购审批、收货、销售出库和库存核对。工作台、通知和审计已接入，性能实测见 M6 报告。参见 [事务取舍](decisions/001-platform.md)、[权限设计](decisions/002-identity.md)、[采购草稿设计](decisions/003-purchasing.md)、[流程版本与事务边界](decisions/004-workflow.md) 和 [库存并发设计](decisions/005-inventory.md)。

## M2 采购演示

首次启动新版后端时 Flyway 自动执行 V3，补齐已有内置角色的权限。旧会话失效后请重新登录。使用管理员账号可以独立走通下列步骤。

1. 在商品管理添加轴承和电缆，在仓库管理添加上海中心仓，在供应商添加海川机电。客户管理可单独维护客户，采购单只能选择供应商。
2. 打开采购订单 → 新建采购单，选择供应商和仓库。录入轴承 3 × 0.10 元和电缆 2 × 19.99 元，填写备注并保存。页面显示服务端合计 40.28 元。
3. 刷新后按供应商或单号查询，点击单号查看快照。将轴承改为 5 件并保存，合计应为 40.48 元。
4. 停用任一已引用商品，旧单仍能查看，新建采购单不可选。再次保存旧单需替换停用项。仓库和供应商同样处理。

![采购单详情](purchase.png)

| 角色 | M2 权限 |
|---|---|
| 企业管理员 | 维护全部基础资料、查看企业采购单、编辑本人草稿 |
| 仓管 | 维护商品与仓库 |
| 采购员 | 查看商品与仓库、维护供应商和本人采购草稿 |
| 销售员 | 查看商品与仓库、维护客户 |
| 审计员 | 只读企业资料和全部采购单 |

自定义角色可组合授权。授予采购草稿维护权限自动包含仓库和供应商读取权限。查看全部采购单不授予编辑他人草稿的权限。

### M2 接口

统一前缀为 `/api/v1`。请求附带 `/me` 返回的 context 作为 X-Context，写请求同时带 X-CSRF-TOKEN。列表支持 q、page、size。资料列表可用 active 筛选。

| 路径 | 方法与约束 |
|---|---|
| /warehouses、/partners | GET 列表、POST 新增。partners 读取时用查询参数 kind，写入时在 JSON 中传 kind，取值 SUPPLIER 或 CUSTOMER |
| /warehouses/{id}、/partners/{id} | GET 详情、PUT 全量更新，更新需 version，停用传 active=false |
| /purchases、/purchases/{id} | GET 列表或详情，POST 新建，PATCH 按原 version 整体替换草稿明细 |

采购新建请求示例，ID 需替换为当前企业实际记录。

```json
{
  "warehouseId": "1", "supplierId": "2", "note": "到货前请联系仓库",
  "items": [
    {"productId": "3", "qty": 3, "unitPrice": "0.10"},
    {"productId": "4", "qty": 2, "unitPrice": "19.99"}
  ]
}
```

单据限单仓、人民币、1 至 100 行，数量为正整数，单价非负且最多两位小数。草稿不改变库存。选择器每次返回前 50 条启用资料，可按编码或名称搜索。

## M3 可配置采购审批

按前文命令重新打包并启动。Flyway V4 创建业务表，Flowable 7.1.0 启动时维护引擎表。本地使用同一个 MySQL 库和 Spring 事务管理器，无需另起流程服务。重启后请重新登录。

### 三账号演示

1. 准备三个不同的已注册邮箱。用企业管理员 A 在「企业成员」添加 B 和 C，分别授予主管、财务角色。B 和 C 登录后切换至 A 的企业。使用独立浏览器配置文件可同时演示三个会话。
2. A 打开「流程设计」。保留默认 10,000 元阈值，低金额路径为主管，高金额路径为主管 → 财务。可调整审批顺序、增删角色节点或输入金额预览路径。保存流程草稿后，在版本列表发布 V1。未发布前不能提交采购单。
3. A 以本人名义新建采购单，录入 20 台 × 600 元，保存后提交审批。B 在「审批中心 → 我的待办」查看快照并通过。C 可看到财务待办。A 刷新采购详情可查看当前轮次。
4. C 填写原因并拒绝。A 打开详情，修订为草稿，补充备注后保存并重提。审批中 A 也可撤回申请，随后修订重提。拒绝或撤回后旧任务不可继续处理。
5. B、C 依次通过后订单变为已批准。查看「我的已办」「我发起的」和采购详情中的各轮快照、意见与操作时间。批准不会增加库存。
6. 版本验证可在 12,000 元单据提交后，将阈值改为 20,000 元，另存草稿并发布 V2。旧单仍需财务，新提交的同额订单只需主管。重新载入旧版并发布会创建一个新版本。

![流程设计与分支预览](workflow.png)

![财务审批与提交快照](approval.png)

### 接口与限制

接口沿用 M2 的会话和 CSRF 要求。路径均相对于 /api/v1。

| 方法与路径 | 用途 |
|---|---|
| GET /workflows | 组织管理员查询版本，已发布项中版本号最高者生效 |
| POST /workflows | 保存独立草稿，示例 `{"threshold":"10000.00","low":["6"],"high":["6","7"]}`，角色 ID 取自本企业 /roles |
| POST /workflows/{id}/publish | 发布指定未发布草稿，重复发布返回 409 |
| POST /purchases/{id}/submit、withdraw、revise | 本人操作，提交当前单据的 `{"version":0}`，每次变更后重新读取版本 |
| GET /purchases/{id}/history | 本人或拥有企业采购读取权的成员查询历次审批 |
| GET /tasks?view=PENDING | 按轮次分页，DONE 为已办，MINE 为本人发起，携带该轮快照和审批记录 |
| POST /tasks/{id}/decision | `{"decision":"APPROVE","comment":"核对通过"}` 或 REJECT，拒绝必须填写原因 |

首版支持每家企业一个金额阈值、两条串行路径，每条路径 1 至 10 个审批节点。审批权限取决于活动任务的候选角色，管理员无自动审批权，禁止本人审批。没有其他有效审批人时，提交或推进会返回 409。若在途节点的所有候选人被停用，管理员需要恢复该角色的有效成员，或由申请人撤回。通知和审计已写入数据库，可在站内通知与操作审计中查询。

```mermaid
sequenceDiagram
  participant U as 采购员
  participant A as 应用服务
  participant F as Flowable
  participant D as MySQL
  U->>A: 提交单据和版本号
  A->>D: 锁单头并校验资料、候选人、已发布版本
  A->>F: 按定义 ID 启动并传入整数分
  F-->>A: 返回当前角色任务
  A->>D: 保存轮次、快照、任务索引、通知和审计
  A-->>U: 事务提交后返回
  Note over A,D: 处理任务时重新锁单并校验候选角色，失败则联合回滚
```

### 回归测试

按前文使用 flowforge_test 执行 Maven Wrapper package，启动 8081 测试后端与 5174 测试前端。frontend 内执行 `npm.cmd test` 依次运行 M1 至 M5。仅跑审批和库存用 `node approval.mjs`，脚本通过真实接口准备账号和订单，再用独立 Chrome 会话演示发布、撤回、拒绝、重新审批、入库和出库。测试数据保留在测试库。

## M4 收货、出库与库存核对

启动后端时 Flyway V5 自动创建销售、库存及幂等表，并补齐已有内置角色权限。管理员默认能查看库存并创建销售单，执行收发货需要另授仓管角色或 inventory.post。销售员维护本人销售单，仓管可读待执行和已过账单据，审计员可读本企业全部订单与库存。自定义角色授予收发货权限时自动包含库存查询权限。

1. 延续 M3 演示，将第四个已注册账号加入企业并授予仓管。批准 20 台伺服电机的采购单后，库存仍为零。没有发生过收发的商品不显示余额行。
2. 仓管打开采购订单，筛选已批准，进入详情并确认收货。在库存管理查看对应仓库余额 20。
3. 管理员或销售员创建客户，新增销售订单，选择相同商品和仓库，填 6 台后保存并提交。订单进入待出库，库存仍为 20。
4. 仓管在销售订单详情确认出库。库存余额变为 14。点击「查看流水」可见 +20、−6，点击单号打开来源单。支持按商品、SKU、仓库名和仓库编码筛选。
5. 另开一张 15 台的销售单并提交。确认出库时应提示库存不足，单据保持待出库，余额和流水不变。可补货后重试或由本人取消。

![库存流水与来源单](inventory.png)

### 接口约定

沿用 /api/v1、X-Context 和写请求的 CSRF 令牌。下表涉及的 M4 写操作必须传 Idempotency-Key，使用 1 至 128 个非空格可打印 ASCII 字符，建议每次新操作生成 UUID。网络超时后按原路径、原键和原参数重试。相同企业、成员、操作和键的成功请求重放首次响应，换单据或参数返回 409。失败后可重试。M1 至 M3 的原有写接口沿用原约定。

| 路径 | 用途 |
|---|---|
| GET、POST /sales | 本人或授权范围列表、新增草稿。入参与采购草稿同形，使用 customerId 替换 supplierId |
| GET、PATCH /sales/{id} | 详情、按 version 整体替换本人草稿 |
| POST /sales/{id}/submit、ship、cancel | 提交、整单出库、出库前取消 |
| POST /purchases/{id}/receive、cancel | 仓管整单收货、本人在批准后收货前取消。采购取消必填 reason |
| GET /inventory/balances、movements | 余额与流水，支持 page、size、productId、warehouseId、q、warehouse |

状态操作请求体示例为 `{"version":1}`，以当前单据详情返回的版本为准。取消示例为 `{"version":2,"reason":"客户变更采购计划"}`。收发数量全部取自订单明细。销售单不经过审批，已收货或出库的单据禁止修改和取消。

### 并发复现

启动本地 MySQL 后，在项目根目录执行 `.\scripts\test-inventory.ps1`。脚本使用 flowforge_test 和独立随机企业，测试经过 Spring MVC、认证、事务和真实 MySQL，无需启动前端。浏览器验收另按上文进行。详见 [测试记录](PROGRESS.md)。

| 场景 | 预期结果 |
|---|---|
| 同键 10 次并发收货 | 返回相同结果，余额 10，入库流水 1 笔 |
| 余额 10，20 张不同销售单并发各扣 1 | 成功 10、库存不足 10，余额 0，出库流水 10 笔 |
| 两项明细中第二项缺货 | 第一项余额保持 5，订单仍待出库，无新增出库流水、审计或幂等记录；补货后原键重试成功 |
