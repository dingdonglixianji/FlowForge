# 实施记录

## M0 环境和基础设施

空目录初始化 Git。Node 24.22.1，npm 11.19.1。系统未配置 Java、Maven、Docker、MySQL 命令。使用项目本地 Corretto 21、IDEA Maven 及 Wrapper。backend 提供健康接口、V1 迁移与 RollbackTest，frontend 提供中文状态组件，deploy 和 scripts 分别支持 Compose 和 Windows 独立实例，.github/workflows/ci.yml 使用真实 MySQL 服务。

npm run build 通过。初次测试数据库未就绪，补齐 MySQL 安装包后需复验。
MySQL 8.4.10 校验后启动，JDK 21 下 mvn test 通过 1/1，空库迁移、任务租户过滤与业务联合回滚均成功。

M0 浏览器验收通过。Chrome 经 Vite 代理读到后端及数据库正常。Windows 正在运行的 jar 阻止重新打包，改用 .local 下的运行副本。Docker 未安装，Compose 与 GitHub 托管 CI 尚未实跑。
