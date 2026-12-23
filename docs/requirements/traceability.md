# 验收用例追踪表

> 由 `scripts/traceability.py` 生成，不手工修改；每个里程碑结束时更新（需求规格 §11.3 第 6 条）。

- 测试：标题（`@DisplayName` 或 `it`）中写有该用例编号的测试类。有测试不等于用例的全部条件都已覆盖，覆盖范围以 issue 的验收项为准。
- Issue：正文写到该用例的 issue；还没有拆出 issue 的，列出所属 Epic。

有测试的用例：64 / 84

| 用例 | 测试 | Issue |
| --- | --- | --- |
| AC-01 | `AdminBatchApiTests`、`BatchListView.spec.ts`、`BatchScheduleTests`、`BatchServiceTests`、`BatchView.spec.ts` | #78、#88 |
| AC-02 | `AdminQuotaApiTests`、`QuotaAdjustmentTests`、`TopicServiceTests`、`TopicsView.spec.ts` | #38、#82、#83、#90 |
| AC-03 | `AdvanceApiTests`、`TopicReviewTests`、`TopicServiceTests`、`TopicsView.spec.ts` | #83、#84、#85、#89、#90 |
| AC-04 | `StudentTopicApiTests`、`studentTopics.spec.ts` | #86、#119、#129 |
| AC-05 | `SelectionRaceTests` | #43 |
| AC-06 | `ApplicationServiceTests` | #39、#119 |
| AC-07 | `AdmissionServiceTests` | #40 |
| AC-08 | `AdmissionServiceTests` | #40 |
| AC-09 | `SelectionRaceTests` | #43 |
| AC-10 | `SelectionRaceTests` | #43 |
| AC-11 | `AdmissionServiceTests` | #40 |
| AC-12 | `AdmissionServiceTests`、`ApplicationsView.spec.ts` | #40、#120、#131 |
| AC-13 | `AdmissionDecisionTests`、`AdmissionsView.spec.ts` | #41、#122、#130 |
| AC-14 | `AdmissionDecisionTests`、`ApplicationServiceTests`、`ApplicationsView.spec.ts`、`TeacherDecisionTests` | #119、#120、#122 |
| AC-15 | `RoundProgressTests` | #124 |
| AC-16 | — | Epic #9 |
| AC-17 | `AllocRsd1Tests` | #46 |
| AC-18 | `AllocRsd1Tests` | #46 |
| AC-19 | `AllocRsd1Tests` | #46 |
| AC-20 | — | — |
| AC-21 | — | Epic #9 |
| AC-22 | `AdminBatchApiTests`、`AdminImportApiTests`、`AdminParticipantApiTests`、`AdminQuotaApiTests`、`AdminTopicApiTests`、`AdminUserApiTests`、`RolePermissionTests`、`StudentApplicationApiTests`、`TeacherApplicationApiTests`、`TeacherDecisionTests`、`TeacherTopicApiTests` | #24、#119、#120 |
| AC-23 | — | — |
| AC-24 | — | Epic #10、#11 |
| AC-25 | — | — |
| AC-26 | — | #28 |
| AC-27 | `AdminQuotaApiTests`、`TopicView.spec.ts` | #82、#89 |
| AC-28 | `ApplicationServiceTests`、`ApplicationsView.spec.ts`、`StudentApplicationApiTests` | #39、#119、#129 |
| AC-29 | `AdmissionDecisionTests`、`RoundProgressTests`、`RoundRaceTests` | #122、#124、#134 |
| AC-30 | `TeacherApplicationApiTests` | #92、#121 |
| AC-31 | `StudentTopicApiTests` | #92 |
| AC-32 | `AdvanceServiceTests`、`BatchServiceTests`、`ParticipantServiceTests`、`RoundProgressTests`、`TopicReviewTests`、`TopicTransitionTests`、`TransitionMatrixTests` | #42、#78、#81、#83、#84、#85、#123、#134 |
| AC-33 | `AdminQuotaApiTests`、`QuotaAdjustmentTests`、`QuotaStageTests` | #38、#82 |
| AC-34 | `AdmissionServiceTests`、`AdvanceServiceTests`、`BatchView.spec.ts`、`MajorQuotasTests` | #32、#40、#85、#88 |
| AC-35 | `ApplicationsView.spec.ts`、`RoundProgressTests`、`TeacherDecisionTests` | #120、#123、#131 |
| AC-36 | `RoundProgressTests` | #124 |
| AC-37 | `SelectionRaceTests` | #39、#44 |
| AC-38 | `SelectionRaceTests` | #43 |
| AC-39 | `RoundRaceTests` | #134 |
| AC-40 | `SelectionRaceTests` | #41、#44 |
| AC-41 | `AllocRsd1Tests` | Epic #9 |
| AC-42 | `AllocationGoldenTests` | #47 |
| AC-43 | — | Epic #9 |
| AC-44 | `RolePermissionTests`、`SessionAuthenticationTests` | #22、#24 |
| AC-45 | — | Epic #11 |
| AC-46 | `AdminImportApiTests`、`ImportsView.spec.ts`、`ParticipantServiceTests`、`ParticipantsView.spec.ts`、`TableFileTests` | #79、#87 |
| AC-47 | — | — |
| AC-48 | `AdvanceServiceTests` | #85 |
| AC-49 | `TopicReviewTests`、`TopicServiceTests` | #83、#84 |
| AC-50 | `AdminImportApiTests`、`AdminParticipantApiTests`、`ImportsView.spec.ts`、`ParticipantsView.spec.ts` | #79、#81、#87 |
| AC-51 | `AdminParticipantApiTests`、`ParticipantServiceTests`、`ParticipantsView.spec.ts` | #81、#87 |
| AC-52 | `AccountsView.spec.ts`、`AdminImportApiTests`、`AdminUserApiTests`、`ImportsView.spec.ts`、`PasswordGeneratorTests` | #79、#80、#87 |
| AC-53 | `AdmissionServiceTests`、`MajorQuotasTests`、`QuotaAdjustmentTests`、`QuotaServiceTests` | #32、#38、#40 |
| AC-54 | `BatchView.spec.ts`、`RoundProgressTests` | #123、#132 |
| AC-55 | `AdminBatchApiTests`、`BatchScheduleTests`、`BatchView.spec.ts`、`RoundProgressTests`、`StageWindowTests` | #119、#123、#125、#132 |
| AC-56 | `RoundProgressTests` | #123、#124、#132 |
| AC-57 | `ApplicationsView.spec.ts`、`StudentTopicApiTests`、`studentTopics.spec.ts` | #86、#91、#119、#129 |
| AC-58 | `ApplicationServiceTests`、`ApplicationsView.spec.ts`、`BatchScheduleTests`、`BatchServiceTests` | #39、#78、#119、#129 |
| AC-59 | `ApplicationServiceTests`、`ApplicationsView.spec.ts`、`RoundProgressTests`、`StudentApplicationApiTests` | #39、#119、#123、#129 |
| AC-60 | `ApplicationServiceTests`、`RoundProgressTests` | #119 |
| AC-61 | `TeacherDecisionTests` | #120 |
| AC-62 | `AdmissionDecisionTests`、`AdmissionsView.spec.ts`、`StudentAdmissionApiTests` | #41、#122、#130 |
| AC-63 | `PublicationApiTests`、`PublicationsView.spec.ts`、`StudentAdmissionApiTests`、`TeacherApplicationApiTests` | #121、#122、#127、#133 |
| AC-64 | — | Epic #9、#13、#16 |
| AC-65 | `RoundProgressTests` | #124 |
| AC-66 | — | Epic #9、#18 |
| AC-67 | — | Epic #9 |
| AC-68 | — | Epic #9、#10 |
| AC-69 | — | Epic #18 |
| AC-70 | `AdmissionDecisionTests` | #41 |
| AC-71 | — | Epic #18 |
| AC-72 | — | Epic #8、#10、#18 |
| AC-73 | — | Epic #11 |
| AC-74 | `AdmissionDecisionTests`、`AdmissionServiceTests` | #40、#41 |
| AC-75 | `StudentTopicApiTests` | #86 |
| AC-76 | `LoginView.spec.ts` | — |
| AC-77 | — | Epic #18 |
| AC-78 | `HomeView.spec.ts`、`RoundStatisticsApiTests`、`StatisticsView.spec.ts` | #126、#128、#130、#131、#132 |
| AC-79 | — | Epic #16 |
| AC-80 | `ApplicationServiceTests` | #39 |
| AC-81 | `ParticipantServiceTests` | Epic #19 |
| AC-82 | `SessionAuthenticationTests` | #22 |
| AC-83 | `SessionAuthenticationTests` | #22 |
| AC-84 | `ProductionSessionSettingsTests`、`SessionAuthenticationTests` | #22 |
