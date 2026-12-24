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
