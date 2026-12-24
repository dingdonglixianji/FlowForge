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
