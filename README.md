# FlowForge 多企业进销存与审批平台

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

- M0 搭建 Spring Boot 与 Vue 工程，接入 MySQL 迁移、健康检查和 Flowable 事务回滚测试
- M1 实现企业注册切换、成员角色授权、租户隔离与商品管理

[实施记录](docs/PROGRESS.md)

### 演示账号与操作

1. 注册企业甲和邮箱 A，打开商品管理，新建 W-100 商品，退出。注册企业乙和另一个邮箱 B，在乙新建同编码、不同名称的商品。
2. 在乙的企业成员中添加已注册邮箱 A，选择审计员。退出并用 A 登录，核对甲的商品可编辑。
3. 从顶部切换到乙，重新打开商品管理，同一编码显示乙的商品且仅可查看。可打开两个标签页，一个切换企业后另一个提交旧商品表单，应提示刷新。
4. 通过角色权限页可新建自定义角色，成员可同时拥有多个角色。管理员角色受保护。

![登录页](docs/login.png)
![切换到审计员](docs/products.png)

### Chrome 自动验收

需要本机 Chrome，使用独立数据库 flowforge_test。先在 backend 运行 .\mvnw.cmd package 打包测试服务。新开两个终端分别执行前两行，服务启动后在第三个终端执行最后一行。脚本创建随机测试账号，截图写入 .local。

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
