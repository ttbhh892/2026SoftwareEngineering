# #51 社区模块：按当前main规约补齐成员C实现

规约基线：远程main `28b57c470fbe7a2507b6edac3d3936c366127ac3`。实现分支`feature/member-c-ready-issues`，PR #74。只修改社区与成员C前端，不实现B/D内部业务。

## 与main一致的边界

- `CommunityPostCreate`继续必填postType、animalId、content；不再允许未关联动物的日常发布。之前PR将animalId改为可选的行为已纠正。
- #51先交付PUBLIC普通动态；受限范围#52、领养日记#53、评论/点赞/收藏#54、治理#55、用户限制#56不伪装为本轮完成。
- SRS要求救助/领养关联，但main OpenAPI没有字段，详细设计要求先评审扩充。因此在本PR补充可选rescueEventId/adoptionRelationId及查询/编辑契约，保留必填animalId；由所属领域验证补充记录属于该动物。没有修改SRS或放宽授权。
- 关注动物子集属于C的#54，现提前实现以支撑#51筛选，不因此关闭#54，也不建立#51依赖整张#54的循环。
- 不直接读动物、救助、领养或媒体内部表。媒体EXIF、安全处理、用途和绑定由D负责；对象公开授权由B/D负责。

完整逐项核对见[main规约一致性检查](community-51-main-consistency.md)。

## 本轮成员C已实现

1. 动态创建、公开信息流、时间/话题/关联/关注动物筛选、分页、详情、本人列表、本人修改/软删除/历史。
2. 动物必选、救助/领养补充关联选择、跨动物引用拒绝；候选查询经公开端口先授权再分页，缺少适配器返回503。
3. 图片上传表单（COMMUNITY_POST用途）、预览、最多9张、编辑增删、列表/详情展示；后端调用完整绑定替换契约，缺能力时禁用上传而非假成功。
4. `CommunityMediaAccessPort`查询帖子当前PUBLIC/VISIBLE状态和当前mediaIds；移除/删除/隐藏后旧图片不再被本策略授权。已在C模块实现main现有`MediaVisibilityPort`的PUBLIC回调，不要求support反向依赖community。社区上传用途和完整绑定替换仍待D，不能据此宣称端到端图片功能完成。
5. `animal_follows`联合主键、幂等关注/取消、本人分页管理、关注信息流；新关注需要B校验，取消本人关注不依赖动物仍存在。
6. 幂等、所有者权限、版本冲突、正文文本显示、图片/关联/动物历史快照，事务内审计和Outbox。
7. Redis Lua原子发布配额：跨实例共享同一用户自然分钟计数，默认5次新尝试；成功幂等重放不消耗配额；Redis不可用503拒绝新发布。不是单实例内存回退。
8. 内容检查`CommunityContentPolicy`与发帖限制`CommunityWritePolicy`扩展点；没有生产治理实现时不声称自动内容识别或举报治理已完成。
9. 主分支V1507为救助迁移；社区创建顺延为V1508、扩展顺延为V1509，SQL内容保留；共享迁移回归仅同步本次新增迁移数量。

主要页面：`/community`、`/community/new`、`/community/mine`、`/community/:id`、编辑/历史页及`/community/follows`。

## 接口与协作契约

- `/api/v1/community/posts`：GET列表；POST创建（必填animalId，Idempotency-Key）。
- `/posts/{id}`：GET公开详情；PUT本人版本化修改；DELETE携version软删除；`/{id}/history`本人历史。
- `/posts/capabilities`：只报告真实接通能力。没有ANIMAL公开校验适配器时publicText=false、页面不可发布。
- `/community/reference-options`：type=ANIMAL/RESCUE/ADOPTION，q≤80，page≥0，size1～20；B/D提供安全候选及授权。
- `/community/animal-follows`：本人分页；`/{animalId}` PUT幂等关注、DELETE幂等取消。
- 修改省略mediaIds保留旧图，空数组解绑全部；省略补充关联保留，clearExtraReference=true取消补充关联且保留必需动物。

正式HTTP字段以[OpenAPI](../../api/openapi.yaml)为准。跨领域Java端口在`community/api`；main已提供通用MediaVisibilityPort，C已接入PUBLIC回调；完整绑定替换仍需D补公共写接口、C再做薄适配，不能让support反向依赖community形成模块环。

## 已发布的协作Issue

| Issue | 负责人 | 交付 |
| --- | --- | --- |
| [#76](https://github.com/ttbhh892/2026SoftwareEngineering/issues/76) | B / e7owlet | ANIMAL公开引用校验与候选分页，支撑必选动物和新增关注 |
| [#77](https://github.com/ttbhh892/2026SoftwareEngineering/issues/77) | B / e7owlet | RESCUE公开引用校验、所属动物，原依赖#39已关闭，仍需社区公开端口 |
| [#78](https://github.com/ttbhh892/2026SoftwareEngineering/issues/78) | D / Elysiumgo | ADOPTION普通动态公开关联与所属动物，依赖#48，不等于日记资格 |
| [#79](https://github.com/ttbhh892/2026SoftwareEngineering/issues/79) | D / Elysiumgo | 社区上传用途、完整替换绑定、实时对象读取授权 |

每项的具体参数、返回值、错误、隐私/事务要求与验收标准也保存在[协作文档目录](collaboration-51/)。

## 验证及当前结论

- 完整Maven verify：69项测试，0失败、0错误、0跳过，含11项社区MySQL集成、2项限流测试与模块边界检查。社区集成使用隔离真实MySQL/Redis，B/D端口仅测试上下文契约替身；不代表真实领域接口已联调。
- 前端33项单测、类型检查与生产构建通过。OpenAPI有效，43项告警（不是零告警）。
- 浏览器8项通过：3项真实依赖拒绝/授权检查，5项独立契约页面检查。截图和JSON显式区分real-dependency-guard与contract-double，不合并称为真实端到端通过。
- 旧community目录的10项结果属于PR早期“动物可选”的历史实现，不能作为当前规约验收证据。同步main后的当前证据在`evidence/pr74-main-sync-20270101/community/`，旧的member-c-20270101证据仅作历史追溯。
- 临时浏览器账号与数据按归属清理；没有把测试替身安装到生产应用。

**#51仍不能Close。** B/D真实适配交付后，C还需完成针对最终端口的薄适配、真实带图/关联/关注全链路回归及评审合入。现有独立可开展部分已补，后续适配受外部契约交付约束；不以503或契约替身代替完成。

依赖计划在PR #74中增加#76～#79；自动标签/依赖摘要使用main计划，须该PR合入后才按新计划同步，不抢先宣称已部署自动化规则。

## 本轮同步main后的线索回归

#22与#39已完成关闭。#25/#26真实浏览器16组检查全部通过、blockers为空：管理员读取待审图片200，带图批准建档后匿名读取图片200。旧REVIEWER_MEDIA_404已解除；#26正式结项仍受开放的#23约束。救助和社区导航、路由及工作台入口同时保留，未重写B/D业务。

本机旧开发库已执行过PR早期的社区V1507/V1508，与main救助V1507不能共用历史。本轮在独立`campus_pr74_main_sync`验收，原库保留，不执行repair或改写flyway_schema_history。详见[同步记录](pr74-main-sync.md)。
