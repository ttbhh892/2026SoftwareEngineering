# [UC14-02] 社区动物公开关联校验与候选查询（B协作）

负责人：B / e7owlet。

规约基线：远程main `28b57c470fbe7a2507b6edac3d3936c366127ac3`。依据SRS FR-COMM-01/02/06/11、详细设计§8/§9及原OpenAPI的`animalId`必填规则。关联 #51；仅补所负责领域的公开能力，不转移业务所有权，不表示原MVP Issue未完成。C当前实现位于PR #74，端口源文件位于`community/api`。

## 范围与接口要求

在animal领域实现`CommunityReferencePort`的ANIMAL能力（或导出等价公开端口，由C做薄适配；变动先在PR说明）。不得由C读取animals内部表。

```java
boolean supports(String type); // 仅ANIMAL
Reference requirePublicReference(CurrentUser actor, String type, long id);
ReferencePage searchPublic(CurrentUser actor, String type, String q, int page, int size);
// Reference(type, id, animalId, label)；ANIMAL时id == animalId
// ReferencePage(items, page, size, total)
```

- 注册有效用户可选择原公开查询策略允许感知的动物；存在但非公开、已归并失效或无权关联的资源不得因为知道ID就通过。沿用本领域公开状态与归并规则，不让C另造枚举。
- requirePublicReference必须校验“允许用于PUBLIC社区披露”，不只是“操作者有内部读取权限”；不存在/不可感知统一404，无额外泄露；可感知但不允许操作403。
- 候选查询q最长80字符，page从0、size为1～20；按公开授权条件先过滤再稳定分页，total同条件；label最长120字符且仅公开安全摘要。C的HTTP `/community/reference-options?type=ANIMAL`转发该端口，不要求B重复开发HTTP接口。
- 新发必填animalId；该接口也用于新增关注动物时的可感知校验。取消本人关注不依赖对象仍存在。

## 验收标准

- [ ] 真实数据库中的允许公开动物可搜索、校验成功并返回正确animalId。
- [ ] 非公开/失效/归并后的对象不会出现在候选列表，猜ID不能绕过；分页与total一致，无位置泄露。
- [ ] C真实发布、关注/重复关注、取消关注及关注筛选跑通；拒绝后无社区写入。
- [ ] ANIMAL仅一个生产适配器；不存在生产Fake或默认允许回退。

## 依赖

复用已关闭#21的动物公开事实、#18账号能力；不等待B其他总包或#54完整完成。

## 交付与验收记录

- [ ] PR说明实际接口、错误语义、正常/越权/缺失对象/并发或回滚测试及证据；模块边界检查与CI通过。
- [ ] 只改本人负责领域，新增必要迁移；不修改main已应用迁移；PR #74社区迁移已顺延V1508/V1509。新增迁移编号提交前重新核对主分支与在途PR，避免撞号。
- [ ] C接入真实实现并复跑社区端到端；替身测试不能作为本Issue真实完成证据。
- [ ] 不读取或输出精确位置、联系方式、私密领养材料、对象存储地址。

当前阻塞的是#51相应真实能力，C可并行开发契约、页面和测试。不要把此Issue设置为依赖#51关闭，否则形成循环。
