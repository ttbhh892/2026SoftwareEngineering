# 需求追溯矩阵 V2

本矩阵建立“需求编号 → 用例 → 分析类 → 状态图/顺序图”的初步对应关系。后续设计阶段应继续补充设计条目和测试用例编号。

| 需求范围 | 对应用例 | 主要分析类 | 行为模型 |
|---|---|---|---|
| FR-AUTH-01、FR-AUTH-02 | UC-01 | `UserAccount` | `seq-uc01-register-login.mmd` |
| FR-AUTH-03、FR-AUTH-04 | UC-02 | `VolunteerApplication`, `UserAccount` | `state-volunteer-application.mmd`, `seq-uc02-volunteer-application.mmd` |
| FR-AUTH-05 | UC-10 | `UserAccount`, `AuditLog` | `seq-uc10-admin-user-management.mmd` |
| FR-AUTH-06、FR-AUTH-07 | UC-17、UC-25 | `UserRestriction`, `ModerationRecord` | `state-content-report.mmd`, `seq-uc17-content-moderation.mmd` |
| FR-ANIMAL-01、FR-ANIMAL-02、FR-ANIMAL-03 | UC-03 | `AnimalClue`, `VerificationTask` | `state-animal-clue.mmd`, `seq-uc03-animal-clue-review.mmd` |
| FR-ANIMAL-04、FR-ANIMAL-05、FR-ANIMAL-06、FR-ANIMAL-07 | UC-11、UC-19 | `DuplicateCandidate`, `AnimalMergeRecord`, `Animal` | `state-animal-clue.mmd`, `seq-uc11-animal-dedup-merge.mmd` |
| FR-ANIMAL-08、FR-ANIMAL-09、FR-ANIMAL-10 | UC-18 | `AnimalObservation`, `Animal`, `ActivityArea` | `state-animal-profile.mmd` |
| FR-FEED-01、FR-FEED-02、FR-FEED-03、FR-FEED-04 | UC-04、UC-21 | `FeedingPlan`, `FeedingAssignment` | `state-feeding-plan.mmd`, `seq-uc04-create-feeding-plan.mmd` |
| FR-FEED-05、FR-FEED-06、FR-FEED-07、FR-FEED-08 | UC-05、UC-22 | `FeedingPlan`, `FeedingRecord`, `AnimalObservation` | `state-feeding-plan.mmd`, `seq-uc05-complete-feeding.mmd` |
| FR-RESCUE-01、FR-RESCUE-02、FR-RESCUE-03 | UC-06 | `RescueClue`, `RescueCase`, `RescueAssessment` | `state-rescue-case.mmd`, `seq-uc06-rescue-clue-to-case.mmd` |
| FR-RESCUE-04、FR-RESCUE-05、FR-RESCUE-06、FR-RESCUE-07 | UC-07 | `RescueTask`, `TaskParticipant`, `RescueProgress` | `state-rescue-task.mmd`, `seq-uc07-rescue-collaboration.mmd` |
| FR-RESCUE-08 | UC-20 | `ResourceRequest`, `RescueCase` | `class-rescue.mmd` |
| FR-RESCUE-09、FR-RESCUE-10、FR-RESCUE-11 | UC-12 | `MedicalRecord`, `FosterPlacement`, `RescueCase` | `state-rescue-case.mmd`, `seq-uc12-rescue-medical-foster.mmd` |
| FR-ADOPT-01、FR-ADOPT-02、FR-ADOPT-03、FR-ADOPT-04 | UC-08 | `AdoptionListing`, `AdoptionApplication`, `AdoptionInterview`, `HomeAssessment` | `state-adoption-application.mmd`, `seq-uc08-adoption-review.mmd` |
| FR-ADOPT-05、FR-ADOPT-06 | UC-09 | `AdoptionHandover`, `TrialAdoption` | `state-adoption-application.mmd`, `seq-uc09-adoption-handover.mmd` |
| FR-ADOPT-07、FR-ADOPT-08、FR-ADOPT-09、FR-ADOPT-10 | UC-13、UC-23 | `TrialAdoption`, `AdoptionFollowUp`, `ReturnRecord` | `state-trial-adoption.mmd`, `seq-uc13-trial-adoption-followup.mmd` |
| FR-ADOPT-11 | UC-09、UC-13 | `AdoptionApplication`, `AdoptionListing` | `seq-uc09-adoption-handover.mmd`, `seq-uc13-trial-adoption-followup.mmd` |
| FR-COMM-01、FR-COMM-02 | UC-14、UC-24 | `CommunityPost`, `PostMedia`, `Topic`, `Animal` | `state-community-post.mmd`, `seq-uc14-community-post.mmd` |
| FR-COMM-03、FR-COMM-04 | UC-15 | `AdoptionDiary`, `TrialAdoption`, `CommunityPost` | `seq-uc15-adoption-diary.mmd` |
| FR-COMM-05、FR-COMM-06、FR-COMM-07 | UC-16 | `Comment`, `PostReaction`, `Favorite`, `AnimalFollow` | `seq-uc16-community-interaction.mmd` |
| FR-COMM-08、FR-COMM-09、FR-COMM-10、FR-COMM-11 | UC-17、UC-25 | `ContentReport`, `ModerationRecord`, `UserRestriction` | `state-content-report.mmd`, `state-community-post.mmd`, `seq-uc17-content-moderation.mmd` |
| FR-SYS-01、FR-SYS-02 | UC-26 | `Notification` | 各核心顺序图中的通知参与者 |
| FR-SYS-03、FR-SYS-04、FR-SYS-05 | UC-01～UC-26 | `AuditLog` 及各领域类 | 总类图与关键顺序图 |
