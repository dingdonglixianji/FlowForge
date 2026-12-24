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

[实施记录](docs/PROGRESS.md)
