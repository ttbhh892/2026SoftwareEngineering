# Issue #22 与 #39 开发及验收记录

日期：2027-01-01。工作目录`E:/github/2026SoftwareEngineering`，分支`feature/animal-query`，已合并本地`main@c7960f1`（包含远端`main@276bf3d`及LF修复）。通过GitHub API核对分配给e7owlet的开放任务，当前ready为[#22](https://github.com/ttbhh892/2026SoftwareEngineering/issues/22)和[#39](https://github.com/ttbhh892/2026SoftwareEngineering/issues/39)。#23、#32、#33及其他后续任务仍为blocked，不扩大本轮关闭范围。

## 交付内容

### #22：真实媒体接入后的核实补全

main已有创建、本人/核实/待批准查询、五种核实决定、角色及版本校验、幂等/审计/Outbox。本轮修复了核实人员能看线索但不能看未批准照片的问题：媒体支持模块通过`MediaVisibilityPort.canReadAuthenticated`调用业务授权策略；未领取的待核实线索向有资格核实人员开放照片，领取后仅当前核实人或管理员可读，普通他人和游客仍返回404。已批准公开照片继续使用原公开规则。

新增真实MySQL授权回归，以及不替换媒体存储的`RealMediaWorkflowTests`。后者默认使用与部署一致的MinIO容器镜像，也支持独立原生MinIO测试服务，验证上传、绑定、核实人读取、幂等重放、批准后公开读取。独立领取、补充重提、超期与完整历史仍属#32；最终批准的完整交付仍属#23。

### #39：救助线索、评估与事件

- 新增`rescue_clues/rescue_assessments/rescue_cases`，迁移V1507。来源线索及评估与事件一对一约束，关键转换锁定线索并检查版本。
- 提交默认进入`PENDING_VERIFICATION`；本人查询默认MINE，核实队列仅志愿者/管理员。
- 核实决定VALID/REJECT/EXPIRE/DUPLICATE均记录依据；有效线索变为VERIFIED，再由当前核实人或管理员记录紧急度、事实和措施。
- ASSESSED线索才能转事件。通过`animal.api.RescueAnimalPort`关联有效动物，或明确种类与外观创建RESCUING档案。救助新建属于UC-06的核实权限，不改变UC-03仍须管理员最终批准的规则。
- 新事件为PENDING_DISPATCH；保留既有POST /rescue-cases接口，供志愿者/管理员对已知动物记录评估依据后直接建事件。该接口不接受普通用户，也不替代线索核实流程。
- 业务写入、审核审计及Outbox同一事务；通知载荷只有资源ID与动作，不携带详细位置或联系方式。通知最终投递留给#57。
- 详细位置/联系方式使用AES-GCM加密落库，并绑定线索ID；公开列表及详情不返回现场自由文本、评估依据、私密字段或附件。管理员和仍具备资格的事件负责人可查看相关私密详情。
- 救助照片始终使用授权读取，即使事件可公开也不自动公开照片。支持RESCUE_CLUE上传用途与绑定类型。

## 接口与页面

所有接口前缀`/api/v1`，详细请求字段以`api/openapi.yaml`为准。

| 接口 | 范围 |
|---|---|
| POST /rescue-clues | 已登录用户提交；必填Idempotency-Key，同键同内容复用，内容变化409 |
| GET /rescue-clues?view=MINE或VERIFICATION | 本人或授权队列，page从0开始，size为1～100 |
| GET /rescue-clues/{id} | 本人、授权核实人或管理员；无权感知返回404 |
| POST /rescue-clues/{id}/verify | 现场核实决定、reason、version |
| POST /rescue-clues/{id}/assess | urgency、facts、measures、version |
| POST /rescue-clues/{id}/convert-to-case | 当前version；关联animalId或新建species/appearance，两种方式互斥 |
| POST /rescue-cases | 保留animalId/urgency/summary契约；仅志愿者/管理员，幂等提交 |
| GET /rescue-cases及/{id} | 匿名可读脱敏进展，详情按登录身份追加授权内容 |

页面入口为`/rescue/new`、`/rescue/clues`、`/rescue/review`、`/rescue/cases`和`/rescue/cases/:id`。主导航及工作台新增入口。页面复用区域、上传、图片读取及分页组件，提交重试保留幂等键，核实/评估/转换传原版本，409不自动重放。

队列以created_at与id倒序稳定分页；公开事件支持状态筛选。任务拆分与参与者关系仍属#40，执行/外援/取消属#41，医疗/康复/重开属#42，本轮不提供任意修改事件状态的入口。事件状态矩阵见[救助状态说明](../../models/state-rescue-intake.mmd)。

## 部署配置

本轮共享最高版本为V1506，新增V1507；合入前再次检查编号。V1507同时扩展媒体绑定CHECK，使RESCUE_CLUE可绑定，不修改已应用V1506。

`RESCUE_PRIVATE_KEY`应配置为32字节随机值的Base64，Compose已透传，`.env.example`仅提供空配置。可使用系统安全随机源生成后放入本地环境或部署密钥管理中。未配置时含详细位置/联系方式的提交返回503并完整回滚；无私密字段的文字提交正常工作。保留同一密钥以读取既有记录，轮换需迁移加密数据，不可简单替换后丢弃旧值。测试中的全零值仅为隔离测试夹具。

## 实际验证

| 检查 | 结果 |
|---|---|
| Maven verify | BUILD SUCCESS；核心55项、通知服务1项，合计56项全部通过，0失败/0错误/0跳过 |
| RescueIntegrationTests | 10项通过：幂等/范围、四种核实、角色与版本、公开隐私、并发只建一次、审计和Outbox失败回滚、媒体绑定与再校验、已有动物关联/无效目标、旧接口/状态矩阵 |
| RealMediaWorkflowTests | 2项通过、0跳过：动物照片上传到批准后公开、救助照片上传到建事件后仍限制读取 |
| MediaIntegrationTests | 3项通过：真实数据库、绑定、图片处理及核实人读取；对象存储为测试替身 |
| 既有账号/动物与模块边界 | 全部通过 |
| 空库迁移/V1502升级 | 真实MySQL 8.4.0通过；重复迁移不新增执行 |
| 前端 | 28项测试通过，TypeScript与生产构建通过 |
| 实际公开动物HTTP回归 | 12次请求通过，包含应用重启持久化 |
| 浏览器救助图文流程 | Edge走通真实图片上传→提交→刷新→核实→评估→新建事件→刷新，验证授权图片读取与匿名拒绝；Chrome验证公开详情；390px手机无横向溢出 |
| OpenAPI | 校验通过；其他未实现模块的非阻断警告保留 |

浏览器证据见[evidence/ready-22-39/browser-result.json](evidence/ready-22-39/browser-result.json)、[授权详情截图](evidence/ready-22-39/rescue-authorized-desktop.png)、[匿名手机截图](evidence/ready-22-39/rescue-public-mobile.png)。其中位置/联系方式为明确测试标记，无真实个人信息。

本地完整日志位于`%TEMP%/campus-animal-tests-e84dc183028e40878a657f6104806ea3/verify.log`，精简结果保存在[evidence/ready-22-39/backend-tests.json](evidence/ready-22-39/backend-tests.json)。本机为MySQL 8.4.0、JDK18按release17编译；远端CI仍需JDK17验收。

## 复现与关闭门槛

```powershell
# Windows无Docker：专用新建测试库；不会复用已占用端口
pwsh -File scripts/test-mysql.ps1 -MySqlHome 'C:/tools/mysql-8.4' -JavaHome 'C:/tools/jdk-17' -MinioExecutable 'C:/tools/minio.exe' -HttpSmoke

# 有Docker时：包含真实MinIO与MySQL集成测试
./mvnw --batch-mode verify

cd frontend
npm ci
npm test
npm run build
```

本机未安装Docker，使用MinIO官方源码`RELEASE.2025-09-07T16-13-09Z`（提交`07c3a429bfed`）编译的独立原生服务，完成2项真实媒体测试及浏览器图片链路。未替换MinIO对象存储，不允许跳过该测试类；没有外部端点时测试自动启动MinIO容器，无法启动即失败。CI另行检查该类执行2项且无失败或跳过。原生服务、构建工具及数据均在临时目录，不提交到仓库。

当前代码、页面、契约和真实存储本地验收已完成，PR可使用`Closes #22`、`Closes #39`，在远端CI通过、非作者评审并合并后关闭。远端CI和人工评审未在本次执行中完成；未修改Issue状态，未推送分支。#23及#32、#40～#43不列入本PR关闭范围。代码由AI辅助编写，评审重点为授权媒体、UC-06建档权限、私密字段配置和事务边界。

## LF与手动提交

`.gitattributes`统一所有文本为LF，包括`.cmd`和`.ps1`；`.editorconfig`保留UTF-8/LF配置。`scripts/check-lf.py`检查Git跟踪文本是否含CR、BOM或非UTF-8内容，CI在OpenAPI任务开始时执行。当前工作区文本已归一化；不会修改图片、PDF、Office文档等二进制文件。

本轮不自动提交或推送。请在当前`feature/animal-query`分支提交本次功能改动；[PR正文](pull-request-22-39.md)可直接复制。提交前执行`python scripts/check-lf.py`与`git diff --cached --check`。源码有实际改动时，切分支前仍需要提交或保存这些改动。
