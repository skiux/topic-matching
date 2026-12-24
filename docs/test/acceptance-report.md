# 验收报告

> 依据：需求规格 §11、开发计划 3.8 节。
> 日期：2026-12-23，代码为 v1.0.0-rc.1

## 1. 结论

| 结果 | 数量 | 用例 |
| --- | --- | --- |
| 通过 | 81 | 自动化测试覆盖每一项预期结果；AC-84 的第 ③ 项为手工验证 |
| 待手工确认 | 1 | AC-76（浏览器） |
| 未验收 | 2 | AC-25（规定环境中的压测）、AC-26（真实服务器上的部署），都需要服务器 |

没有未修复的 S1、S2 缺陷。

## 2. 方法

1. 逐条把验收标准拆成单项预期（每个错误码、状态、计数、流水和“数据不变”），在测试代码中查找会因它不成立而失败的断言。只看测试标题不算。
2. 第一次核对时，52 条完全覆盖，28 条共有 36 处预期没有断言，例如“第二轮开始之后，对第一轮的写请求仍被拒绝”“随机分配的学生，调剂志愿也全部取消”。都已补上断言，全部一次通过，没有因此发现功能缺陷。
3. 31 个并发用例在 CI 上各重复 100 轮，没有失败：[运行记录](https://github.com/skiux/topic-matching/actions/runs/51474115615)。
4. 后端 822 个测试、前端 367 个测试通过。
5. M6 的独立评审对 35 处业务代码做了反向验证（改错一处，对应的测试应当失败），其中 33 处被发现；没有被发现的两处（AC-57 按本人专业计算配额、数据库故障不计为登录失败）已补充断言。

用例到测试类和 issue 的完整对应关系见 [追踪表](../requirements/traceability.md)；下表列出每条用例最有代表性的几个测试。

## 3. 逐条结果

| 编号 | 结果 | 主要依据 |
| --- | --- | --- |
| AC-01 | 通过 | `BatchScheduleTests.theTemplateLinesTheStagesUp`、`BatchServiceTests.createsADraft`、`AdminBatchApiTests.createsABatch` |
| AC-02 | 通过 | `TopicServiceTests.theTeacherQuotaLimitsTheSubmittedTopics`、`QuotaAdjustmentTests.theTeacherQuotaCoversTheValidTopics`、`AdminQuotaApiTests.rejectsTheWholeListOfTeacherQuotas`、`TopicsView.spec.ts` |
| AC-03 | 通过 | `TopicServiceTests.followsTheReviewOfATopic`、`AdvanceApiTests.aReviewedTopicIsPublished`、`TopicReviewTests.approvesAChangedTopicAgain`、`TopicsView.spec.ts` |
| AC-04 | 通过 | `StudentTopicApiTests.showsWhyATopicIsUnavailable`、`SelectionRaceTests.theLastApplicationOfATopic`、`AllocationPreferenceTests.keepsTheConfiguredLimit`、`studentTopics.spec.ts` |
| AC-05 | 通过 | `SelectionRaceTests.theLastApplicationOfATopic`、`ReconciliationServiceTests.reportsEachViolation` |
| AC-06 | 通过 | `ApplicationServiceTests.rejectsADuplicate`、`StudentApplicationApiTests.submitsAnApplication`、`TransitionMatrixTests.applicationTransitions` |
| AC-07 | 通过 | `AdmissionServiceTests.theMajorCanBeFull`、`TeacherApplicationApiTests.showsWhyThereIsNoPlace` |
| AC-08 | 通过 | `AdmissionServiceTests.theTeacherCanBeFull`、`AdmissionServiceTests.reportsTheFullLevelInTheDocumentedOrder`、`TeacherApplicationApiTests.showsWhyThereIsNoPlace` |
| AC-09 | 通过 | `SelectionRaceTests.theLastPlaceOfATopic` |
| AC-10 | 通过 | `SelectionRaceTests.twoTeachersWantTheSameStudent` |
| AC-11 | 通过 | `AdmissionServiceTests.nothingRemainsOfAFailedAdmission`、`ErrorResponseTests.unexpectedException` |
| AC-12 | 通过 | `AdmissionServiceTests.admitsAStudent`、`StudentAdmissionApiTests.listsTheAdmissions`、`TeacherApplicationApiTests.listsTheAdmissions` |
| AC-13 | 通过 | `AdmissionDecisionTests.confirmsAnAdmission`、`RoundProgressTests.settlesTheRound`、`RoundProgressTests.aClosedRoundIsFinal`、`AdmissionsView.spec.ts` |
| AC-14 | 通过 | `ApplicationServiceTests.theTimeOfTheFillingStageLimitsChanges`、`TeacherDecisionTests.decidesInTheTimeOfTheStageOnly`、`AdmissionDecisionTests.answersInTheTimeOfTheStageOnly` |
| AC-15 | 通过 | `RoundProgressTests.settlesTheRound`、`RoundProgressTests.aClosedRoundIsFinal`、`WholeBatchEndToEndTests.runsAWholeBatch` |
| AC-16 | 通过 | `AllocationFreezeTests.refusesToFreezeTooEarly`、`AllocationCommitTests.refusesToCommitWithoutAPlan`、`AllocationView.spec.ts` |
| AC-17 | 通过 | `AllocRsd1Tests.theSecondPreferenceIsUsedWhenTheFirstIsFull`、`AllocationFreezeTests.plansEveryKindOfResult`、`AllocationCommitTests.carriesOutThePlan` |
| AC-18 | 通过 | `AllocationCommitTests.cancelsThePreferencesOfAStudentWhoseTopicIsDrawn`、`AllocRsd1Tests.aCandidateIsDrawnWhenNoPreferenceIsAssignable`、`AllocationPropertyTests.everyDetailFollowsFromThePlacesLeftAtThatMoment` |
| AC-19 | 通过 | `AllocRsd1Tests.aStudentWithoutAssignableTopicsIsUnassigned`、`AllocationCommitTests.carriesOutThePlan`、`AllocationPropertyTests.noLevelIsExceeded` |
| AC-20 | 通过 | `AllocationVerificationTests.reproducesTheRun`、`AllocationVerificationTests.findsWhatHasBeenTamperedWith`、`AllocationPropertyTests.theSameSnapshotGivesTheSameResult`、`AllocationView.spec.ts` |
| AC-21 | 通过 | `AllocationCommitTests.commitsOnlyOnce`、`AllocationCommitTests.commitsOnlyOnceInARace`、`AdminAllocationApiTests.voidsAndCommits` |
| AC-22 | 通过 | `EndpointPermissionTests.belongToOneRole`、`EndpointPermissionTests.refuseForeignObjects`、`StudentApplicationApiTests.keepsTheApplicationsOfOthersApart` |
| AC-23 | 通过 | `OperationLogApiTests.showsTheHistoryOfAStudent`、`WholeBatchEndToEndTests.runsAWholeBatch`、`OperationLogApiTests.showsWhoAndWhy` |
| AC-24 | 通过 | `FinalResultsTests.showsEverySource`、`FinalResultsTests.publishesTheResultsOfTheBatch`、`FinalResultsTests.exportsTheResults` |
| AC-25 | **未验收** | 开发机上的结果满足要求，见 [压测报告](performance-report.md)；规定的环境需要服务器（#187、#28） |
| AC-26 | **未验收** | 部署、冒烟检查、备份与恢复在 CI 的虚拟机上每次都执行；真实服务器尚未执行（#28） |
| AC-27 | 通过 | `AdminQuotaApiTests.overridesMajorQuotas`、`AdminQuotaApiTests.validatesOverrides`、`AdmissionServiceTests.theMajorCanBeFull` |
| AC-28 | 通过 | `ApplicationServiceTests.withdrawsAndSubmitsAgain`、`ApplicationServiceTests.limitsTheApplicationsOfAStudent`、`ApplicationServiceTests.onlyTheFillingStageAcceptsChanges` |
| AC-29 | 通过 | `RoundProgressTests.aClosedRoundIsFinal`、`RoundRaceTests.confirmingMeetsTheSettlement`、`AdmissionDecisionTests.theSettlementIsFinal` |
| AC-30 | 通过 | `TeacherApplicationApiTests.refusesTheApplicationsOfOthers` |
| AC-31 | 通过 | `RoundProgressTests.leavesOtherBatchesAlone`、`AdmissionDecisionTests.batchesDoNotAffectEachOther`、`ApplicationServiceTests.reportsTheFirstViolationInTheDocumentedOrder` |
| AC-32 | 通过 | `RoundProgressTests.aClosedRoundIsFinal`、`TransitionMatrixTests.applicationTransitions`、`TransitionMatrixTests.admissionTransitions` |
| AC-33 | 通过 | `QuotaAdjustmentTests.nothingFallsBelowTheOccupiedPlaces`、`QuotaStageTests.onlyRaisesDuringARound`、`QuotaStageTests.limitsAreFrozenWhenTheirRoundStarts` |
| AC-34 | 通过 | `MajorQuotasTests.smallMajorsGetAQuotaOnSmallTopics`、`AdmissionServiceTests.aSmallMajorHasAPlaceInEveryTopic`、`AdvanceServiceTests.asksToConfirmAMajorWithTooFewPlaces` |
| AC-35 | 通过 | `TeacherDecisionTests.decidesOnTheRankOfTheStageOnly`、`RoundProgressTests.returnsWhatHasNotBeenDecided`、`RoundProgressTests.leavesNothingOpenAfterTheLastProcessingStage` |
| AC-36 | 通过 | `RoundProgressTests.keepsTheAllocationForAnUnconfirmedAdmission`、`RoundProgressTests.settlesTheRound`、`RoundProgressTests.aClosedRoundIsFinal` |
| AC-37 | 通过 | `SelectionRaceTests.withdrawingMeetsTheEndOfTheStage` |
| AC-38 | 通过 | `SelectionRaceTests.theLastApplicationOfAStudent` |
| AC-39 | 通过 | `RoundRaceTests.admittingMeetsTheEndOfTheProcessing`、`RoundProgressTests.leavesNothingOpenAfterTheLastProcessingStage` |
| AC-40 | 通过 | `SelectionRaceTests.loweringTheCapacityMeetsAnAssignment` |
| AC-41 | 通过 | `AllocationFreezeTests.leavesOutWhatAStudentHasDeclined`、`StudentTopicApiTests.listsOnlyThePoolInTheAllocationRound`、`AllocationFreezeTests.plansEveryKindOfResult` |
| AC-42 | 通过 | `AllocationGoldenTests.theResultIsThatOfTheGoldenFile`、`AllocRsd1Tests.anEmptyPoolAndAnotherVersion` |
| AC-43 | 通过 | `AllocationCommitTests.rollsBackAsAWhole`、`AllocationFreezeTests.freezesTheRound`、`AllocationCommitTests.carriesOutThePlan` |
| AC-44 | 通过 | `EndpointPermissionTests.requireALogin`、`SessionAuthenticationTests.anonymousRequestIsUnauthenticated`、`RolePermissionTests.anonymousReachesNoArea` |
| AC-45 | 通过 | `FinalResultsTests.exportsTheResults` |
| AC-46 | 通过 | `AdminImportApiTests.reportsAllErrorsOfTheRows`、`ParticipantServiceTests.rejectsAnInvalidFile`、`TableFileTests.reportsErrorsOfTheFile` |
| AC-47 | 通过 | `LoginLockTests.locksTheAccountForTheAddress`、`LoginLockTests.aLoginForgetsTheFailures`、`ErrorCodeTests.matchesTheRequirements` |
| AC-48 | 通过 | `AdvanceServiceTests.publishesTheApprovedTopics`、`StudentTopicApiTests.listsTheTopicsOfTheMajor`、`TopicServiceTests.theTeacherQuotaLimitsTheSubmittedTopics` |
| AC-49 | 通过 | `TopicServiceTests.publishedTopicsAreLocked`、`TopicReviewTests.withdrawsAPublishedTopic`、`TopicReviewTests.aTopicWithAnAdmissionCannotBeWithdrawn` |
| AC-50 | 通过 | `AdminImportApiTests.updatesStudents`、`AdminImportApiTests.updatesTeachers`、`AdminImportApiTests.reportsAllErrorsOfTheRows` |
| AC-51 | 通过 | `AllocationFreezeTests.usesTheMajorsOfTheParticipants`、`ParticipantServiceTests.correctingThePersonKeepsTheSnapshot`、`ApplicationServiceTests.reportsTheFirstViolationInTheDocumentedOrder` |
| AC-52 | 通过 | `AdminImportApiTests.updatesTeachers`、`AdminImportApiTests.createsStudentsWithAccounts`、`AdminUserApiTests.resetsThePassword` |
| AC-53 | 通过 | `MajorQuotasTests.smallMajorsGetAQuotaOnSmallTopics`、`MajorQuotasTests.exactSharesAreNotRoundedUp`、`QuotaServiceTests.createsTheMajorQuotasOfAnApprovedTopic` |
| AC-54 | 通过 | `AdvanceServiceTests.needsEnoughPlacesInTotal`、`AdvanceServiceTests.asksToConfirmAMajorWithTooFewPlaces`、`RoundProgressTests.onlyWarnsBeforeLaterRounds` |
| AC-55 | 通过 | `StageWindowTests.acceptsApplicationsInTheWindow`、`RoundProgressTests.movesTheTimeWindows`、`AdvanceServiceTests.movesTheTimeWindows` |
| AC-56 | 通过 | `RoundProgressTests.refusesInconsistentData`、`RoundProgressTests.returnsWhatHasNotBeenDecided`、`RoundProgressTests.settlesTheRound` |
| AC-57 | 通过 | `StudentTopicApiTests.countsThePlacesOfTheOwnMajor`、`StudentTopicApiTests.listsTheTopicsOfTheMajor`、`StudentTopicApiTests.showsWhyATopicIsUnavailable`、`studentTopics.spec.ts` |
| AC-58 | 通过 | `ApplicationServiceTests.limitsTheApplicationsOfAStudent`、`AllocationPreferenceTests.collectsThePreferences`、`BatchServiceTests.changesThePreferenceLimitOfAStartedBatch` |
| AC-59 | 通过 | `RoundProgressTests.closesTheGapsInTheOrder`、`ApplicationServiceTests.savesTheOrder`、`StudentApplicationApiTests.withdrawsAndOrders`、`ApplicationsView.spec.ts` |
| AC-60 | 通过 | `ApplicationServiceTests.someTopicsCannotBeAppliedForAgain`、`TeacherDecisionTests.returnsAnApplication`、`AdmissionDecisionTests.declinesAnAdmission`、`studentTopics.spec.ts` |
| AC-61 | 通过 | `TeacherDecisionTests.usesAPlaceAgainInTheSameStage`、`AdmissionDecisionTests.revokesAPendingAdmission`、`AdmissionServiceTests.checksTheStudentBeforeTheApplication` |
| AC-62 | 通过 | `AdmissionDecisionTests.declinesAnAdmission`、`TeacherDecisionTests.decidesInAProcessingStageOnly`、`AdmissionDecisionTests.answersInTheConfirmationStageOnly` |
| AC-63 | 通过 | `PublicationApiTests.needsASettledRound`、`PublicationApiTests.publishesTheConfirmedAdmissions`、`WholeBatchEndToEndTests.runsAWholeBatch`、`PublicationsView.spec.ts` |
| AC-64 | 通过 | `WholeBatchEndToEndTests.runsAWholeBatch`、`AllocationPreferenceTests.collectsThePreferences`、`StudentTopicApiTests.listsOnlyThePoolInTheAllocationRound` |
| AC-65 | 通过 | `RoundProgressTests.skipsANeedlessAllocation`、`FinalResultsTests.needsNoAllocation`、`ParticipantServiceTests.addsAStudentAfterTheStart` |
| AC-66 | 通过 | `AllocationFrozenTests.refusesLowerNumbers`、`AllocationFrozenTests.refusesEveryChangeOfTheInput`、`AllocationRaceTests.raisingACapacityMeetsTheFreeze` |
| AC-67 | 通过 | `AllocationCommitTests.voidsAPlanThatDoesNotFitAnyMore` |
| AC-68 | 通过 | `AllocationCommitTests.freezesAgainWithTheSameSeed`、`AllocationFreezeTests.freezesTheRound`、`AdminAllocationApiTests.voidsAndCommits` |
| AC-69 | 通过 | `AdmissionDecisionTests.assignsAStudentByHand`、`AdmissionDecisionTests.assignsAfterTheAllocationOnly`、`AdmissionDecisionTests.assignsOnlyWhereThereIsAPlace` |
| AC-70 | 通过 | `AdmissionDecisionTests.revokesAPendingAdmission`、`AdmissionDecisionTests.revokesAnEffectiveAdmissionAfterTheAllocation`、`TransitionMatrixTests.admissionTransitions` |
| AC-71 | 通过 | `ExclusionTests.cancelsWhatHasBeenSubmitted`、`ExclusionTests.anExcludedStudentTakesNoPart`、`ExclusionTests.readmitsAStudent` |
| AC-72 | 通过 | `FinalResultsTests.needsEveryStudentToBeSettled`、`FinalResultsTests.publishesTheResultsOfTheBatch`、`FinalResultsTests.closesTheBatchAfterTheLastPublication` |
| AC-73 | 通过 | `FinalResultsTests.showsEverySource`、`FinalResultsTests.exportsTheResults`、`WholeBatchEndToEndTests.runsAWholeBatch` |
| AC-74 | 通过 | `AdmissionServiceTests.repeatedAdmissionChangesNothing`、`TransitionMatrixTests.admissionTransitions`、`AdmissionDecisionTests.answersInTheTimeOfTheStageOnly` |
| AC-75 | 通过 | `EndpointPermissionTests.belongToOneRole`、`StudentTopicApiTests.showsATopic`、`TeacherApplicationApiTests.listsTheApplications` |
| AC-76 | **待手工确认** | 登录页的提示有页面测试；主流程须在 Chrome 和 Edge 的最近两个大版本中按 [演示脚本](../demo.md) 走一遍 |
| AC-77 | 通过 | `FinalResultsTests.showsEverySource`、`AdmissionDecisionTests.assignsInAdvance`、`TopicServiceTests.aTopicWithAnAdmissionStays` |
| AC-78 | 通过 | `TeacherApplicationApiTests.showsWhatCanBeDecided`、`RoundStatisticsApiTests.countsTheChoicesOfEveryTopic` |
| AC-79 | 通过 | `SubmissionLimitTests.limitsTheRequestsOfAnAccount` |
| AC-80 | 通过 | `ApplicationServiceTests.needsPlacesLeft`、`StudentTopicApiTests.showsWhyATopicIsUnavailable`、`WholeBatchEndToEndTests.runsAWholeBatch` |
| AC-81 | 通过 | `ParticipantServiceTests.refusesChangesThatTakeOccupiedPlaces` |
| AC-82 | 通过 | `SessionAuthenticationTests.writeWithoutAValidCsrfTokenIsRejected` |
| AC-83 | 通过 | `SessionAuthenticationTests.failedLoginsAreIndistinguishable`、`LoginLockTests.doesNotTellWhetherTheAccountExists` |
| AC-84 | 通过 | `SessionAuthenticationTests.loginOpensASession`、`ProductionSessionSettingsTests`；③ 手工验证，见 [安全检查报告](security-report.md) 第 2 节 |

## 4. 核对中的说明

- AC-22 的“学生查询他人的志愿”：接口只按批次返回本人的志愿，没有按志愿或学生查询的请求，所以查不到，而不是返回 403；撤回和排序他人的志愿返回 403。
- AC-23：系统触发的操作在接口中没有操作者（`actor` 为空），页面显示“系统”。
- AC-64 的“教师余量不小于 1”：不单独判断。名下有效题目的容量之和不超过教师名额（BR-07），题目有余量时教师必有余量。
- AC-81：预分配的名额以夹具设置，配额重算只取决于已占用的数量。
