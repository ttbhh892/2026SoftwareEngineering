# 成员 B：#76、#77 公开引用与 #23 审批补强

日期：2027-01-01。工作区 `E:/reference/软工/2026SoftwareEngineering`；本地 main 基线 `682666c`，包含 PR #80（#22/#39）和 PR #74。GitHub 连接器未登录，公共接口也不可访问，因此直接依据 `.github/issue-plan.json`、`docs/development/collaboration-51/animal-reference.md`、`rescue-reference.md` 及已合入代码实施；远端 Issue 的最新状态尚未核验。未提交、推送或修改 Issue 状态。

## #76（UC14-02）优先开发

- 新增 animal 领域唯一生产 `AnimalCommunityReferenceAdapter`，支持 ANIMAL，复用 `CommunityReferencePort`；`community` 不直接读取动物表。
- 与既有动物公开查询共用 `AnimalMapper.PUBLIC_FILTER`，排除 ARCHIVED/DECEASED。当前尚无档案合并功能，未来合并失效必须继续沿用动物领域公开状态策略。
- 候选支持动物公开名称、种类、ID 的字面子串搜索，不查询区域、外观或内部数据；q≤80，page≥0，size 为 1～20。过滤后按 created_at、id 倒序稳定分页，total 同条件、同事务快照。返回 `type/id/animalId/label`，ID 一致；名称过长安全截断，空名称以动物编号代替。
- 有效登录账号才可搜索或引用；不存在及不可公开的动物统一 404 NOT_FOUND，管理员也不能绕过。写入事务内使用共享锁复核当前公开状态，保证可见性校验与发帖/关注之间的事务一致性。
- 现有 C 模块发帖、关注和重复关注直接调用真实适配器，无生产 Fake。已关注对象归档后仍可取消本人关注。

## #77（UC14-03）开发

- 新增 rescue 领域唯一生产 `RescueCommunityReferenceAdapter`，从真实事件返回所属动物，不信任客户端 animalId。通过新增 `animal.api.PublicAnimalReferenceQuery` 跨领域复核动物公开状态，而非读取 animals 内部表。
- 最小公开关联策略：已评估且未取消的有效事件（PENDING_DISPATCH、IN_PROGRESS、WAITING_EXTERNAL、MEDICAL、RECOVERING、RESOLVED、REOPENED）可引用；PENDING_ASSESSMENT/CANCELLED 在所属动物仍可感知时返回 403 REFERENCE_FORBIDDEN。事件缺失或所属动物不可公开时统一 404。
- 候选按救助事件 ID、所属动物 ID、状态及安全标题搜索；只返回通用标题和关联编号，不读取自由文本、位置、联系方式、医疗材料或媒体。按 ID 倒序分批查询，每批 200 条，过滤动物可见性后计算分页和 total，同一快照；该策略适用于当前 MVP，大数据量需进一步评估候选扫描成本。
- C 已有发布与编辑会校验所属动物一致，否则 400 REFERENCE_ANIMAL_MISMATCH；原动物必填且支持取消补充关联。

## #23（UC03-02）审批补强

既有管理员审批、原子建档、关联/退回、版本和审计/Outbox 逻辑已存在。本轮将含附件的批准复核改为已存在的 `MediaBindingPort.validateBoundReferences(actor, expectedIds, ...)`，而不是仅检查绑定数量；同数量但绑定被替换的错误图片将返回 422 MEDIA_NOT_READY，不能建立动物档案或写入审批历史。恢复正确绑定后可正常批准。未改媒体模块生产实现或其他成员职责。

## 接口与数据库

沿用 `/api/v1/community/reference-options`、`/community/posts` 与 `/community/animal-follows` 已有契约；没有新增 HTTP 路由、环境变量、数据库表/迁移或修改已发布的 SQL。C 的契约替身测试显式覆盖新增的两个 Bean，避免生产 Bean 多实例导致测试歧义；新集成测试不替换引用端口。

## 本地验收（实际）

环境：Java 18，release 17；Maven 3.9.12；独立 MySQL 8.4.0 测试库，端口 13385，运行后已关闭，未复用 3306 开发数据库。测试依赖复制到临时缓存，规避原缓存路径访问限制。编译过程曾遇到 Windows ZipFS 关闭 JAR 时的 AccessDeniedException，重试后已成功构建和执行下列测试。

| 测试 | 通过 | 失败/错误/跳过 |
|---|---:|---|
| AnimalCommunityReferenceIntegrationTests（仅两条不依赖 Redis 的真实数据库测试） | 2 | 0/0/0 |
| AnimalIntegrationTests（含 #23 精确绑定全新回归） | 11 | 0/0/0 |
| AnimalMediaIntegrationTests（媒体契约替身，非对象存储验收） | 2 | 0/0/0 |
| RescueIntegrationTests | 10 | 0/0/0 |
| ModularityTests | 1 | 0/0/0 |
| 总计 | 26 | 0/0/0 |

Maven `BUILD SUCCESS`。#76 验证真实候选、稳定分页、拒绝归档/死亡、缺失对象、无区域/外观泄露、重复关注、归档后取消关注；#77 验证真实救助事件候选、所属动物、取消事件和隐藏动物拒绝、直接引用校验。#23 验证等量错误附件绑定被拒绝且没有建档或审批历史，恢复后批准。

### 尚待真实 Redis 环境验收

`AnimalCommunityReferenceIntegrationTests.realCommunityPublicationFollowAndRejectionHaveCorrectTransactionSemantics` 与 `rescueReferenceUsesRealCaseOwnershipStatusAndPublicAnimalVisibility` 已编写并编译，但本机无 Redis/Docker，未执行，不会把上方 26 项解释为全部 Issue 的正式关闭条件。后续需运行两条实际发帖/编辑闭环、C 的浏览器协作验收和远端 CI。

Docker 环境运行整个后端套件：

```powershell
.\mvnw.cmd --batch-mode -pl backend -am verify
```

可使用专用 MySQL/Redis 测试实例复跑新增类（禁止指向生产库）：

```powershell
$env:CAMPUS_TEST_DB_URL='jdbc:mysql://127.0.0.1:13385/campus_test?serverTimezone=UTC&allowPublicKeyRetrieval=true&useSSL=false'
$env:CAMPUS_TEST_DB_USER='campus_test'
$env:CAMPUS_TEST_DB_PASSWORD='<test-only-password>'
$env:CAMPUS_TEST_REDIS_HOST='127.0.0.1'
$env:CAMPUS_TEST_REDIS_PORT='6379'
.\mvnw.cmd --batch-mode -pl backend -am '-Dtest=AnimalCommunityReferenceIntegrationTests' '-Dsurefire.failIfNoSpecifiedTests=false' test
```

## 其他成员 B 任务

本地计划显示 #40/#43 可能具备前置条件（#39 已合入）；它们是新的多人协作/资源申请完整业务，并非 #76/#77 的延伸。未擅自根据过时 Issue 状态确定关闭范围或改动数据库。#32/#35/#36/#41/#42 仍需结合前置 Issue 的远端实际状态；#33 是否 ready 需要核对 #25 等依赖。#15 是跟踪总包，不单独实现。
