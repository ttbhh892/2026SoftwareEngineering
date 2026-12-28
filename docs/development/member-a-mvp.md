# 成员 A 首版对接说明

对应 #18、#19、#20。接口以 [OpenAPI](../../api/openapi.yaml) 为准。运行环境见 [开发说明](bootstrap.md)。数据库沿用 V1000、V1500，新增 V1501。合并前与其他成员确认迁移版本。

## 本地运行和验证

使用 JDK 17、MySQL 8.4。设置 CORE_DB_URL、CORE_DB_USER 和 CORE_DB_PASSWORD 后，从仓库根目录运行 `./mvnw -pl backend spring-boot:run`。Windows 使用 `.\mvnw.cmd`。多实例部署需通过 JWT_SIGNING_KEY 注入相同的高熵随机密钥，至少 32 字节。单机开发时留空会生成临时密钥，重启后旧访问令牌失效。

执行 `./mvnw clean verify`。默认通过 Testcontainers 创建 MySQL。无 Docker 时设置 CAMPUS_TEST_DB_URL、CAMPUS_TEST_DB_USER、CAMPUS_TEST_DB_PASSWORD 指向专用、可丢弃的 MySQL 测试库。测试会写入测试用户、角色、申请和业务记录，禁止指向共享库。管理员仅由测试代码在测试库内授权。

## C 端登录与审核

所有路径以 `/api/v1` 开头。POST 使用 application/json。注册和登录只使用以下字段，传入角色字段无法提权。

```json
{"username":"student01","password":"example-only-042","nickname":"小林"}
```

1. POST /auth/register 返回 201。用户名 4 至 40 字符，密码至少 8 字符、最多 72 个 UTF-8 字节。重复用户名返回 409。
2. POST /auth/login 传 username、password。响应结构为 `{"accessToken":"<JWT>","expiresIn":1800,"refreshToken":"<刷新令牌>"}`。单实例按来源 IP 每自然分钟最多 20 次，超限返回 429。反向代理部署前需确认真实来源 IP 和多实例限流方案。
3. 受保护接口带 `Authorization: Bearer <accessToken>`。GET /auth/me 返回 `{"userId":123,"roles":["USER"]}`。角色为 USER、VOLUNTEER、MODERATOR、ADMIN。每次请求读取数据库中的角色及账号状态。
4. POST /auth/refresh 只传 `{"refreshToken":"<刷新令牌>"}`，无需传旧 Authorization。刷新令牌有效期 7 天，每次刷新同时替换两个令牌。POST /auth/logout 撤销当前会话并返回 204，客户端清除本地凭证。仅清除本地凭证不会撤销服务端会话。
5. POST /volunteer-applications 传 `{"capabilities":["FEEDING"],"reason":"每周可参加两次喂养"}`。GET /volunteer-applications/me 返回最近一次申请组成的数组，无申请时为空数组。
6. 管理员 GET /admin/volunteer-applications?page=0&size=20&sort=createdAt,desc，返回 items、page、size、total。POST /admin/volunteer-applications/{id}/review 传 `{"decision":"APPROVE","reason":"核实通过","version":0}`，拒绝使用 REJECT。审核后原访问令牌即可查询新角色。旧版本或重复审核返回 409。补材料、能力维护和完整历史留给 #31。

未登录示例为 `{"code":"UNAUTHENTICATED","message":"请重新登录","requestId":"r1","details":[]}`（401）。越权示例为 `{"code":"FORBIDDEN","message":"权限不足","requestId":"r2","details":[]}`（403）。

## B 端身份及事务接入

控制器参数使用 `@AuthenticationPrincipal CurrentUser user`，通过 user.userId() 和 user.hasRole("VOLUNTEER") 访问身份。测试中直接构造 `new CurrentUser(42L, Set.of("USER", "VOLUNTEER"))`，仅传给被测业务服务。真实权限校验须走登录和审核。匿名 GET /animals 与 /animals/{id} 已放行，实际档案数据由 #21 提供。

在业务服务的 @Transactional 方法中调用以下模式。digest 为规范化请求内容的摘要。DTO 使用显式类型和实际成功状态码，五参数构造仅适合默认 200 和普通 JSON 值。不要从请求中接收 Java 类名。

```java
var context = new IdempotencyPort.IdempotencyContext(
        user.userId(), "POST /animal-clues", key, digest, Duration.ofDays(1), ClueResult.class, 201);
return idempotency.execute(context, () -> {
    var result = saveClue();
    audit.record(auditFor(result));
    outbox.append(eventFor(result));
    return result;
});
```

仅做业务单测时可用 Mockito 模拟 AuditPort 和 OutboxPort，并让 IdempotencyPort 的 execute 调用传入的 Supplier。真实并发与回滚验证见 [集成测试](../../backend/src/test/java/com/campus/animal/MemberAIntegrationTests.java)。AuditPort 和 OutboxPort 要求存在外层事务。相同用户、路径、键和摘要复用响应，摘要不同返回 409。事务失败时业务、审计、Outbox 与幂等结果一起回滚。

## D 端验收

审核事件为 volunteer.application-reviewed.v1，状态 PENDING，payload 包含 applicationId 和 status。通过 trace_id 关联请求。消息发布、重试和收件箱在 #57 联调。上线前需确定过期会话和幂等记录清理策略。

本地已验证注册、重复账号、凭证错误、会话轮换、注销、禁用账号、限流、权限、申请与审核并发、角色即时生效、拒绝重提、幂等冲突和事务回滚。尚待团队 CI、真实前端、动物模块及 Docker 环境联合验收。代码与测试由 AI 辅助编写，已完成人工复核。

## 首版联调补充

- B、D 通过 `auth.api.UserAccessPort.getAccess(id)` 读取当前账号状态、角色和能力。缺失或禁用账号返回 inactive 和空权限集合。仅 VOLUNTEER 的已授予能力可用于 hasCapability。单测可模拟该端口，禁止跨模块直读账号表。
- B 的幂等单测可使用下列替身，仅验证调用方逻辑。真实测试参见 MemberAIntegrationTests.concurrentRetriesUseOneResult 与 callerRollbackIncludesBusinessAuditOutboxAndReplay。

```java
IdempotencyPort fake = new IdempotencyPort() {
    public <T> T execute(IdempotencyContext ctx, java.util.function.Supplier<T> action) {
        return action.get();
    }
};
```

- C 联调登录后调用 GET /auth/me，普通用户应只有 USER。审核通过后携原访问令牌再次请求应包含 VOLUNTEER。刷新时单独发送 refreshToken，旧令牌应失效。对接公开动物接口时要验证真实返回内容，当前安全测试允许 404 仅表示游客能通过认证过滤器。
