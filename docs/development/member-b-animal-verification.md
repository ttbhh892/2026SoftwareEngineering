# 动物模块本地验收记录

执行日期：2026-12-30。代码基于`main@264df92`，当前分支`feature/animal-query`；记录对应本地工作区，尚未提交远端PR。

## 验收结果

#21的公开查询、迁移及区域端口已通过本地验证。#22/#23的线索、核实、批准逻辑通过真实数据库与测试媒体端口验证；含真实图片的闭环尚待#28，不能据此关闭#22/#23。远端CI、容器部署和非作者评审仍未完成。

| 检查 | 实际结果 |
|---|---|
| Maven整个项目`verify` | BUILD SUCCESS，37项测试，0失败/错误/跳过 |
| AnimalDomainTests | 9项，通过；五种决定、领域状态、Fake仓储版本冲突 |
| AnimalIntegrationTests | 10项，通过；真实MySQL、认证HTTP链、公开过滤、权限、幂等、并发和回滚 |
| AnimalMediaIntegrationTests | 2项，通过；媒体归属/安全/绑定失败、批准前再校验；媒体实现为测试替身 |
| DatabaseMigrationTests | 1项，通过；V1502升级、旧用户保留、重复迁移为0；其他集成测试及HTTP启动覆盖空库迁移 |
| 既有账号/志愿者回归 | MemberAIntegrationTests 13项，通过 |
| Spring Modulith | ModularityTests 1项，通过 |
| 通知服务 | EventEnvelopeTests 1项，通过 |
| 实际HTTP应用进程 | 12次匿名请求，通过；包括应用重启前后查询一致 |
| 前端现有测试与构建 | `npm test` 4个文件/14项通过；`npm run build`通过 |
| OpenAPI | Redocly minimal校验通过；30个现有非阻断警告，来自其他模块缺少标签描述或operationId |

测试使用Windows、MySQL **8.4.0**独立实例、JDK 18（按项目`release 17`编译），没有用H2代替MySQL。远端CI按仓库配置使用JDK 17和Testcontainers；本地通过不代表远端CI已经通过。

## 真实HTTP及持久化证据

请求访问本地应用进程`127.0.0.1:18081`，MySQL位于独立测试实例`127.0.0.1:13384`。测试用库`campus_http`由脚本新建，与业务集成测试、迁移升级测试分别隔离。应用第一次启动完成空库迁移后，先检查空列表，再插入一条正常、归档、死亡档案。精确区域字段加入检查标记，公开响应未出现该标记。

所有响应保存在[HTTP验收JSON](evidence/animal-http-smoke.json)，均为测试数据：

| 请求（省略`/api/v1`） | 结果 |
|---|---|
| 空库`GET /animals` | 200，`items=[]`、`page=0`、`size=20`、`total=0` |
| `GET /animals?size=1&sort=createdAt,asc` | 200，仅ID 101正常档案，`total=1` |
| `GET /animals/101` | 200，字段严格为`id/displayName/species/appearance/areaName/status` |
| `GET /animals/102`、`/103`、`/999` | 归档、死亡、未知ID均404；统一`NOT_FOUND`与`requestId` |
| 按`ARCHIVED`、`DECEASED`筛选 | 各返回200空列表且`total=0` |
| `size=101`或`sort=id,desc` | 400，带`INVALID_REQUEST`与`requestId` |
| 停止应用、启动新进程后查询详情及列表 | ID 101详情不变，列表仍只有一条公开档案 |

重启验证未重新插入样例；应用读回的是MySQL已持久化的数据。归档/死亡过滤对管理员同样有效，另由认证集成测试覆盖。测试脚本结束时关闭自己启动的应用和MySQL进程，保留临时日志与数据供复核。

## 并发、回滚与授权证据

- 两个管理员请求同时批准同一版本线索，实际结果为一次200、一次409，只产生一个动物档案和一条批准Outbox记录。
- 同用户、同键、同内容并发提交，实际返回相同线索ID；更换内容使用原键返回409。
- 通过既有真实账号登录取得令牌，验证普通用户不能核实、志愿者不能批准，列表默认只查本人，不能覆盖另一志愿者已领取的线索。
- 待批准线索不产生公开档案；明确`species`批准新建后可公开查询。建议类型/目标不匹配返回409，目标归档后拒绝关联。
- 注入Outbox写入异常，验证新动物、线索批准状态、批准历史及审计全部回滚；恢复依赖后同版本可成功批准。
- 没有生产媒体适配器时，含附件提交返回503且线索/幂等记录回滚；媒体测试替身分别模拟他人附件、非安全状态、绑定失败及批准前附件失效。

## 复现方法

有Docker的环境按项目默认命令运行`./mvnw --batch-mode verify`。Windows无Docker时，准备MySQL 8.4和JDK，使用PowerShell 7：

```powershell
pwsh -File scripts/test-mysql.ps1 -MySqlHome 'C:/tools/mysql-8.4' -JavaHome 'C:/tools/jdk-17' -HttpSmoke
```

脚本初始化全新临时数据目录，拒绝复用已占用端口；`-Port`和`-HttpPort`可覆盖默认端口。内部HTTP脚本由主脚本调用。日志包括`verify.log`、`http-results.json`及两次应用启动日志。此轮完整运行目录为本机`%TEMP%/campus-animal-tests-26825b338e824adb801f7a4c8bfb2b11`；其他机器重新运行将得到不同目录。

```powershell
npx --yes @redocly/cli lint api/openapi.yaml --extends minimal
cd frontend
npm ci
npm test
npm run build
```

如自行配置`CAMPUS_TEST_DB_URL`和`CAMPUS_MIGRATION_DB_URL`，必须使用可丢弃专用库；迁移测试库每轮必须为空。完整说明见[成员B对接文档](member-b-animal-mvp.md)。

## 合入与关闭门槛

- 当前没有修改任何GitHub Issue状态、推送分支或创建PR；未发生人工评审。
- #21还需远端CI及非作者评审，迁移版本应在合入前再次确认无冲突。
- #22/#23保持`Refs`，由#28实现`MediaBindingPort`后完成真实上传、授权绑定及批准前安全校验联调。
- 生产区域来自真实试点配置；迁移没有写入虚构动物、测试区域或测试账号。公开前端页面仍属#25，审核前端仍属#26。
