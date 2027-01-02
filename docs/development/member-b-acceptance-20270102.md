# 成员 B 验收与开发记录

2027-01-02，基于本地 main `fc1f1ed` 和现有工作区改动继续开发。读取了[共享聊天](https://chatgpt.com/share/6b388f09-590c-83ea-af03-489d8c1a8468)以及 GitHub Issue 正文和依赖。GitHub 检查时 #76、#77、#40、#43、#32、#33 可开展真实联调。新增迁移前，远端主分支最高版本为 V1509。

| Issue | 交付范围 | 本地结果 |
|---|---|---|
| [#76](https://github.com/ttbhh892/2026SoftwareEngineering/issues/76) · UC14-02 | 动物公开候选、按 ID 校验、发布、关注、重复关注、取消关注、关注筛选和拒绝回滚 | MySQL、Redis、Edge 和 Chrome 通过 |
| [#77](https://github.com/ttbhh892/2026SoftwareEngineering/issues/77) · UC14-03 | 救助公开候选、核对真实所属动物、发布与编辑、解除补充关联、越权和拒绝回滚 | MySQL、Redis、Edge 和 Chrome 通过 |
| [#40](https://github.com/ttbhh892/2026SoftwareEngineering/issues/40) · UC07-01 / FR-RESCUE-04～06 | 拆分子任务、指定或认领负责人、多人加入退出、管理员接手、任务筛选、参与历史、任务现场信息授权 | 后端、空库和升级迁移、Edge 和 Chrome 通过 |
| [#43](https://github.com/ttbhh892/2026SoftwareEngineering/issues/43) · UC20-01 / FR-RESCUE-08 | 资源申请、审批、领用、归还/耗用、结算、事件资源汇总和操作历史 | 后端及 Edge、Chrome 真实页面通过 |
| [#41](https://github.com/ttbhh892/2026SoftwareEngineering/issues/41) · UC07-02 | 实现开始、暂停、恢复和管理员取消。进度、结果提交与验收、事件进展聚合待开发 | 已实现部分通过专项回归 |
| [#32](https://github.com/ttbhh892/2026SoftwareEngineering/issues/32) · UC03-04 | 已实现按权限查询与分页的线索时间线，并接入提交者和审核页面。领取/重新指派、补充重提、定时超期待开发 | 线索及模块测试 12 项通过，前端构建通过 |

## #76 和 #77 的验收细节

- 真实生产 Bean 和 HTTP 入口使用动物、救助、社区各自的生产实现。候选校验使用 MySQL 数据，发帖发布和限流使用 Redis 8.4.7。测试断言 ANIMAL 和 RESCUE 各只有一个生产适配器。
- 验证候选过滤早于分页、稳定排序、total、公开摘要字段、归档和死亡拒绝、不可公开或缺失的资源 404、取消救助事件 403、跨动物关联 400。当前基线的公开可见性回归覆盖归档、死亡和隐藏所属动物。真实合并与恢复依赖 #35/#36。
- 真实社区页面能选择动物、发布、关注与取消关注，并筛选关注动态。救助引用页面支持发布、编辑时保留关联以及移除补充关联。集成测试断言失败后未新增帖子、历史、幂等成功记录或社区 Outbox 事件。
- 页面证据中的社区能力为 ANIMAL 和 RESCUE。社区图片或领养能力由 #78/#79 负责。

## #40、#41 和 #43 的实现决策

- V1510 使用生成列唯一约束串行保护活跃参与关系，退出保留历史。待认领时第一名合格志愿者成为负责人。负责人退出时按加入顺序移交给仍合格的参与者。无人接手时，已认领任务回到待认领，执行中的任务转暂停。
- 接手分两步。管理员安排接手时只改变负责人和参与关系。管理员确认阻塞条件解除后调用恢复，服务端再次校验负责人能力和活跃参与关系。运输、就医、临时安置分别要求运输、医疗协助、临时安置能力。
- 任务现场位置与联系方式默认只向事件负责人和管理员显示。创建者可配置向当前合格参与者共享，退出后仍可查看本人参与记录。公开救助摘要和任务分页不带现场私密字段。
- V1511 使用事件资源表和追加式历史表。事件负责人、管理员及当前活跃任务参与者可申请。同一申请的审核人必须为另一名管理员。已结束事件禁止新申请、批准和领用，允许继续登记归还、耗用和结算。费用用途以说明记录，数量为整数。
- 写入采用版本检查，并在同一事务保存数据、历史、审计及最小 Outbox 事件。

## 证据与复跑

真实 MySQL 8.4.0、Redis 8.4.7、MinIO 和本机 Chrome/Edge 均使用隔离验收配置。桌面检查用 1360 px，手机用 375 px。后端专项 `verify` 共 67 项通过，失败、错误和跳过均为 0；#32 加入后另复跑 12 项线索与模块测试。前端 33 项测试及生产构建通过。OpenAPI 使用仓库 CI 的 Redocly minimal 规则校验。

- [后端 67 项摘要](evidence/member-b-20270102/backend-v3.txt) · [#32 复跑摘要](evidence/member-b-20270102/clue-history.txt)
- [Chrome 结果](evidence/member-b-20270102/chrome-results.json) · [Edge 结果](evidence/member-b-20270102/edge-results.json)
- [#76 关注筛选](evidence/member-b-20270102/01-76-followed-feed.png) · [#77 手机关联编辑器](evidence/member-b-20270102/02-77-mobile-editor.png)
- [#40 手机本人参与历史](evidence/member-b-20270102/03-40-mobile-own-history.png) · [#40 管理员接手](evidence/member-b-20270102/04-40-admin-assignment.png)
- [#43 手机资源结算历史](evidence/member-b-20270102/05-43-mobile-resource-history.png)

集成测试可通过 Docker 使用 Testcontainers，也可用独立 MySQL 和 Redis，通过 `CAMPUS_TEST_DB_URL`、`CAMPUS_TEST_DB_USER`、`CAMPUS_TEST_DB_PASSWORD`、`CAMPUS_TEST_REDIS_HOST` 和 `CAMPUS_TEST_REDIS_PORT` 注入。迁移用例额外需要 `CAMPUS_EMPTY_DB_URL` 和 `CAMPUS_MIGRATION_DB_URL`，两者均应为独立空库。

```powershell
.\mvnw.cmd --batch-mode -pl backend -am '-Dtest=AnimalCommunityReferenceIntegrationTests,RescueTaskIntegrationTests,DatabaseMigrationTests,ResourceRequestDomainTests,AnimalIntegrationTests,ModularityTests' '-Dsurefire.failIfNoSpecifiedTests=false' verify
cd frontend
npm run test
npm run build
```

浏览器脚本 `node frontend/scripts/verify-member-b.cjs` 使用本机 `18092` 的后端、`13392` 的 MySQL 和 `campus_browser` 验收库。设置 `E2E_MYSQL_EXECUTABLE`、`E2E_MYSQL_PASSWORD`、`PLAYWRIGHT_CHROMIUM_EXECUTABLE` 与 `E2E_BROWSER_NAME` 后运行。脚本创建合成账号和动物数据，业务动作走真实 UI 和 HTTP。脚本会启动临时 Vite 并把结果写入 `frontend/.e2e-artifacts/member-b-76-77-40`。

本轮使用 AI 辅助实现和验证。非作者代码评审、C/D 的正式验收签字及远端 PR CI 仍待完成。未提交或推送，也未变更 GitHub Issue 状态。#33、#35、#36、#42 本轮未交付。
