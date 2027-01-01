# 成员 B 动物模块对接说明

> 本文保留#21初次交付时的范围。main已合入#28真实媒体适配，#22及#39当前进展与媒体授权变更见[animalquery验收记录](animalquery-ready-issues.md)。

对应 #21；同时提供 #22/#23 的独立实现和测试。需求依据为 FR-ANIMAL-01～05/09～10、FR-SYS-04/05。当前工作分支以 `264df92` 为起点，未将待接入的媒体能力视为已完成。

## 交付范围

- #21：动物/线索领域与仓储边界、MyBatis真实持久化、区域公开端口、公开列表与详情、V1503迁移。
- #22：线索提交/详情/分视角查询、五种核实决定、原子记录核实人、真实幂等/审计/Outbox调用。独立领取、重提和超期调度属于#32。
- #23：管理员批准新建、批准关联、退回；同事务保存档案、线索、审核证据、审计与Outbox。species由管理员明确确认。
- V1504保存追加式决定证据，不提供#32的完整历史查询页面/API。
- 公开页面属于#25，审核页面属于#26，观察历史属于#33。测试中的媒体替身不代表#28已验收。

## 公开查询（给 C）

所有路径以 `/api/v1` 开头。游客无需令牌。

```http
GET /api/v1/animals?page=0&size=20&sort=createdAt,desc
GET /api/v1/animals/101
```

列表正常示例（ID和数据仅为契约样例，不是生产种子）：

```json
{"items":[{"id":101,"displayName":"小白","species":"CAT","appearance":"白色短毛","areaName":"校园北区","status":"NORMAL"}],"page":0,"size":20,"total":1}
```

空列表：`{"items":[],"page":0,"size":20,"total":0}`。详情直接返回列表中的单个动物对象。不存在、死亡、归档均返回404；管理员访问公开接口也不绕过该规则。显式筛选 `ARCHIVED`/`DECEASED` 返回空列表。

`page>=0`，`1<=size<=100`；排序只接受 `createdAt,asc`/`createdAt,desc`，同时间按ID同方向排序。参数错误400：

```json
{"code":"INVALID_REQUEST","message":"分页或排序参数不合法","requestId":"animal-example","details":[]}
```

404示例：`{"code":"NOT_FOUND","message":"资源不存在","requestId":"animal-example","details":[]}`。公开响应不含areaId、精确区域、联系方式、提交者、核实人及内部字段。当前不启用缓存。新生成的动物/线索ID沿用账号接口的JavaScript安全整数范围，数据库仍使用BIGINT及唯一约束。

## 区域与媒体边界（给 D）

`animal.api.AreaQuery.listPublic()/getPublic(id)`仅返回`id/publicName`；#28通过命名接口调用，不直接读取AnimalMapper。区域表由V1503创建；最小区域数据放在测试夹具中。生产区域须由真实试点配置确认，当前迁移不预置虚构区域。

新增的 `support.api.MediaBindingPort` 是跨模块约定，当前没有生产适配器：

- `validateAndBind(actor, mediaIds, "ANIMAL_CLUE", clueId)`：校验安全状态、归属与授权，并在调用方数据库事务中建立绑定。
- `validateExistingBindings(actor, "ANIMAL_CLUE", clueId)`：最终批准前重新校验已绑定附件，不能要求管理员必须是上传者，应根据目标对象的审核授权判断。

没有媒体适配器时，含附件的提交或批准返回503 `MEDIA_SERVICE_UNAVAILABLE`，整个业务事务回滚。契约允许空附件数组，纯文字线索可使用真实账号和数据库验证；这不代表图片链路已完成。不得向生产注册允许所有附件通过的Fake。#28仍须完成MinIO、EXIF、安全元数据及受控读取。

## 线索与批准（给 C/A）

真实用户从`@AuthenticationPrincipal CurrentUser`读取。列表默认`view=MINE`，即使是管理员也默认只看本人；`VERIFICATION`限志愿者/管理员，`PENDING_APPROVAL`仅管理员。未知或无权感知的详情返回404。核实队列只展示待核实或核实中记录；志愿者不能看到其他人已领取的队列项。

提交示例：

```http
POST /api/v1/animal-clues
Idempotency-Key: clue-example-0001
Authorization: Bearer <accessToken>
Content-Type: application/json

{"areaId":7000,"appearance":"白色短毛","foundAt":"2026-01-01T01:02:03.123Z","mediaIds":[]}
```

示例areaId需替换为测试/试点已有区域。成功201 `{"id":...}`。相同用户、端点、键及请求内容复用结果；同键不同内容409；重放不新增审计和事件。幂等记录保留1天。

核实使用`POST /animal-clues/{id}/review`，请求包含`decision/version`。决定为`REQUEST_MORE_INFO/REJECT/MARK_EXPIRED/RECOMMEND_CREATE_ANIMAL/RECOMMEND_LINK_ANIMAL`。前3种必须提供非空note；仅关联建议传targetAnimalId。初次核实原子记录核实人；独立claim属于#32。核实不创建动物。

管理员批准使用`POST /admin/animal-clues/{id}/approve`：

```json
{"decision":"APPROVE_CREATE_ANIMAL","species":"CAT","displayName":"小白","version":1}
```

关联动作使用`APPROVE_LINK_ANIMAL`和匹配建议的targetAnimalId；退回使用`RETURN_FOR_REVIEW`和非空reason。species/displayName仅用于新建。成功返回线索`id/status/version`；通过线索详情animalId查新建/关联档案。旧版本、重复批准和建议不一致返回409；目标不可用或缺少新建species返回422。角色不足403，格式/Bean Validation错误400。

真实事务顺序：锁线索并校验版本 → 校验建议/媒体/目标 → 新建或关联 → 线索条件更新 → 审核历史 → 审计 → Outbox。通知服务不参与同步请求。任一步失败回滚，外部消息最终送达由#57负责。

## 数据迁移与验证

V1503新增`activity_areas/animals/animal_clues`；V1504新增`animal_clue_decisions`。已应用迁移不得修改；若其他PR先占用版本，合入前递增重编号。

有Docker时，默认测试使用Testcontainers MySQL 8.4：

```powershell
.\mvnw.cmd --batch-mode verify
```

Windows没有Docker时，可用PowerShell 7运行以下脚本。它检查MySQL 8.4版本及端口占用，在临时目录初始化独立实例，运行完整Maven验证及实际HTTP检查，重启应用验证持久化，结束后关闭自己启动的进程。MySQL安装目录不会被改写；日志与测试数据留在输出的临时目录。

```powershell
pwsh -File scripts/test-mysql.ps1 -MySqlHome 'C:/tools/mysql-8.4' -JavaHome 'C:/tools/jdk-17' -HttpSmoke
```

也可使用自己管理的专用可丢弃MySQL 8.4实例，分别提供业务测试库和每次新建的空迁移测试库：

```powershell
$env:CAMPUS_TEST_DB_URL = 'jdbc:mysql://127.0.0.1:13384/campus_test?serverTimezone=UTC'
$env:CAMPUS_MIGRATION_DB_URL = 'jdbc:mysql://127.0.0.1:13384/campus_migration_fresh?serverTimezone=UTC'
$env:CAMPUS_TEST_DB_USER = '<test user>'
$env:CAMPUS_TEST_DB_PASSWORD = '<test password>'
.\mvnw.cmd --batch-mode verify
```

测试会写入测试账号并清理动物模块测试表，禁止指向共享/生产数据库。迁移测试要求空库，先迁移到V1502并保存旧用户，再升级，验证旧数据保留和重复迁移无新增执行；Spring集成测试覆盖空业务库直接迁移。

验证类：AnimalDomainTests（含Fake仓储）、AnimalIntegrationTests（真实MySQL+MockMvc认证HTTP链）、AnimalMediaIntegrationTests（真实事务+测试媒体端口）、DatabaseMigrationTests、ModularityTests。媒体测试只证明调用方与事务行为。

CI公开接口冒烟检查已从允许404改为必须200并解析分页JSON。仍需在远端CI和非作者评审通过后关闭#21；#22/#23仅使用Refs，等待真实媒体及完整业务联调。测试执行结果与真实HTTP响应见[验收记录](member-b-animal-verification.md)。

## AI辅助与人工复核

代码与测试由AI辅助编写。评审重点为公开字段白名单、SQL过滤与排序、线索状态机、媒体失败时拒绝处理、事务回滚与模块边界。本文件不代替非作者的GitHub Review，也不记录未经发生的人工批准。

## 本地交付与评审入口

当前改动集中在`feature/animal-query`工作区，包含#21交付和#22/#23准备，尚未创建远端PR。不能将同一批未合入代码描述成三个已合入分支。可使用[PR正文草稿](member-b-animal-pr.md)审阅当前整体差异；如按原计划拆分，#21先保留基础领域/三表/公开查询，V1504及线索应用服务、控制器、事务测试放入后续分支，并分别重跑检查。
