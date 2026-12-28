# UC-10 管理员账号管理（#34）

## 运行与权限

从仓库根目录配置独立 MySQL 的 CORE_DB_URL、CORE_DB_USER、CORE_DB_PASSWORD，启动 `./mvnw -pl backend spring-boot:run`。在 frontend 执行 `npm ci`、`npm run dev`。Vite 将 /api 转发至 8080。用测试环境已有 ADMIN 账号登录，从工作台进入 /admin/users。应用不提供客户端提权入口。测试可参考 MemberAIntegrationTests.account 在隔离库为新建测试账号分配角色。

登录页通过 POST /auth/login 和 GET /auth/me 获取身份。访问令牌只在当前标签页的 sessionStorage 中保留。刷新页面后重新确认角色，退出调用 POST /auth/logout。没有自动续期，过期后重新登录。普通用户直接访问管理页返回工作台，管理接口另外校验 ADMIN 权限，MODERATOR 无权操作。

## 接口与事务

完整参数和返回值见 [OpenAPI](../../api/openapi.yaml)。以下路径均以 /api/v1 开头。

| 请求 | 行为 |
|---|---|
| GET /admin/users | keyword 按用户名或昵称进行字面包含匹配。status 取 ACTIVE 或 DISABLED，不传则全部。按创建时间和 ID 倒序。仅返回 id、username、nickname、status、version、admin。 |
| POST /admin/users/{id}/disable | 仅 ACTIVE 可禁用，清除所有设备的会话。 |
| POST /admin/users/{id}/restore | 仅 DISABLED 可恢复，清除残留会话，要求重新登录。 |
| GET /admin/users/{id}/history | 读取 USER_STATUS 审计记录，返回操作、原因、操作者用户名、时间，最新在前。 |

两项列表均返回 items、page、size、total。page 从 0 起，size 默认 20，范围 1 至 100。界面每页显示 10 条。操作提交示例为 `{"reason":"管理员核实账号异常","version":0}`，版本从列表读取。空白或超过 1000 字的原因返回 400。不存在的用户返回 404。自禁、重复变更或旧版本返回 409，页面刷新数据，禁止自动重试写入。

- 状态变更在同一事务中按 ID 升序锁定操作人和目标账号，再校验当前会话、账号状态、ADMIN 权限。目标必须与操作人不同，成功后至少保留操作人这一名有效管理员。两个管理员互禁时后到事务必须重验身份。
- 禁用提交后，旧访问令牌、刷新令牌失效。已完成身份校验的只读请求可以结束。申请、审核、账号管理等敏感写入须在事务中重新检查会话。先取得锁的写操作先完成，禁用先完成则拒绝旧身份。登录、刷新也按用户在前、会话在后的顺序加锁。
- users.version 递增、会话删除、审计和 auth.status-changed.v1 事件一起提交或回滚。Outbox 仅保存状态和版本，原因只在审计历史中显示。投递由 #57 负责。
- V1502 为账号列表新增索引，历史复用 V1500 的 audit_logs，未修改已共享的迁移。合并前确认并行迁移编号。

## 验收与复现

1. 用两个独立浏览器上下文分别登录管理员和普通用户。搜索普通用户，点禁用，检查空白原因无法提交，取消后账号仍正常。
2. 填写原因并确认，刷新后按已禁用筛选，打开历史核对原因和时间。普通用户用原会话访问受保护接口应返回 401。
3. 用当前版本恢复。原访问和刷新令牌仍返回 401，重新登录成功。普通用户请求列表及历史应返回 403。
4. 管理员本人的禁用按钮不可用。直接请求自禁返回 409。两次同版本并发禁用仅一次返回 200，另一次返回 409。
5. 后端执行 `./mvnw verify`，默认需 Docker。无 Docker 时设置专用 CAMPUS_TEST_DB_URL、CAMPUS_TEST_DB_USER、CAMPUS_TEST_DB_PASSWORD 后运行 `./mvnw verify '-Dtest=!DatabaseMigrationTests'`，单独的容器迁移测试留给 CI。前端执行 `npm run test` 和 `npm run build`。

本次代码与测试由 AI 辅助编写。#34 人工评审及团队联调状态以对应 PR 为准。
