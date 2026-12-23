package com.topicmatching.batch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.UnaryOperator;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.topicmatching.common.error.BusinessException;
import com.topicmatching.common.error.ErrorCode;

/** Without a database: the template, the checks and the time windows after a change. */
class BatchScheduleTests {

    private static final Instant START = Instant.parse("2027-03-01T01:00:00Z");
    private static final RoundSettings DUAL = new RoundSettings(3, 6);
    private static final RoundSettings ALLOCATION = new RoundSettings(3, null);
    private static final StageRef CONFIRMING = new StageRef(1, Stage.CONFIRMING);

    private final BatchSchedule template = BatchSchedule.create(2, START);

    @Test
    @DisplayName("AC-01 模板：2 个双选轮和 1 个调剂轮，各阶段按默认时长首尾相接")
    void theTemplateLinesTheStagesUp() {
        assertThat(template.rounds()).extracting(Round::getRoundNo, Round::getRoundType, Round::settings)
                .extracting(Object::toString).containsExactly(
                        "(1, DUAL_SELECTION, RoundSettings[preferenceLimit=3, defaultApplicationLimit=6])",
                        "(2, DUAL_SELECTION, RoundSettings[preferenceLimit=3, defaultApplicationLimit=6])",
                        "(3, ALLOCATION, RoundSettings[preferenceLimit=3, defaultApplicationLimit=null])");
        assertThat(days(template)).containsExactly("TOPIC_REVIEW 0-7",
                "1 FILLING 7-10", "1 PROCESSING_1 10-12", "1 PROCESSING_2 12-14", "1 PROCESSING_3 14-16",
                "1 CONFIRMING 16-18",
                "2 FILLING 18-21", "2 PROCESSING_1 21-23", "2 PROCESSING_2 23-25", "2 PROCESSING_3 25-27",
                "2 CONFIRMING 27-29",
                "3 PREF_FILLING 29-31");
    }

    @ParameterizedTest
    @CsvSource({"1,20", "2,31", "3,42"})
    @DisplayName("1 至 3 个双选轮都可以，调剂轮总在最后")
    void acceptsOneToThreeRounds(int rounds, int days) {
        BatchSchedule schedule = BatchSchedule.create(rounds, START);

        assertThat(schedule.rounds()).hasSize(rounds + 1);
        assertThat(days(schedule)).last().isEqualTo((rounds + 1) + " PREF_FILLING " + (days - 2) + "-" + days);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 4})
    @DisplayName("AC-01 0 或 4 个双选轮：VALIDATION_FAILED")
    void rejectsOtherNumbersOfRounds(int rounds) {
        assertInvalid(() -> BatchSchedule.create(rounds, START));
        assertInvalid(() -> template.change(Collections.nCopies(rounds, DUAL), ALLOCATION, null));
    }

    @Test
    @DisplayName("AC-58 ③ 第一轮的 K 从 3 改为 2：去掉第 3 分段，之后的阶段前移，各自的时长不变")
    void aSmallerLimitRemovesAProcessingStage() {
        assertThat(days(withFirstLimit(template, 2))).containsExactly("TOPIC_REVIEW 0-7",
                "1 FILLING 7-10", "1 PROCESSING_1 10-12", "1 PROCESSING_2 12-14", "1 CONFIRMING 14-16",
                "2 FILLING 16-19", "2 PROCESSING_1 19-21", "2 PROCESSING_2 21-23", "2 PROCESSING_3 23-25",
                "2 CONFIRMING 25-27",
                "3 PREF_FILLING 27-29");
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2})
    @DisplayName("AC-58 ④ K 再改回 3：原有阶段的时长不变，新增的分段为 2 天")
    void aLargerLimitAddsProcessingStagesOfTheDefaultLength(int smaller) {
        BatchSchedule adjusted = adjust(template, 1, Stage.PROCESSING_1, 10, 15, 3);

        BatchSchedule changedBack = withFirstLimit(withFirstLimit(adjusted, smaller), 3);

        assertThat(withFirstLimit(withFirstLimit(template, smaller), 3).stages()).isEqualTo(template.stages());
        assertThat(days(changedBack)).startsWith("TOPIC_REVIEW 0-7", "1 FILLING 7-10", "1 PROCESSING_1 10-15",
                "1 PROCESSING_2 15-17", "1 PROCESSING_3 17-19", "1 CONFIRMING 19-21", "2 FILLING 21-24");
    }

    @Test
    @DisplayName("重新生成时，阶段之前留出的间隔保持不变，之前的阶段不动")
    void keepsTheGapsBetweenStages() {
        BatchSchedule withGap = adjust(template, 2, Stage.FILLING, 20, 23, 2);

        assertThat(days(withFirstLimit(withGap, 1)))
                .containsSequence("1 FILLING 7-10", "1 PROCESSING_1 10-12", "1 CONFIRMING 12-14", "2 FILLING 16-19");
        assertThat(days(withGap.change(List.of(DUAL, new RoundSettings(1, 6)), ALLOCATION, null)))
                .containsSequence("1 CONFIRMING 16-18", "2 FILLING 20-23", "2 PROCESSING_1 23-25",
                        "2 CONFIRMING 25-27", "3 PREF_FILLING 27-29");
    }

    @Test
    @DisplayName("修改双选轮数：新增的轮排在调剂轮之前，减少时去掉最后的双选轮，调剂志愿填报随之移动")
    void movesTheAllocationRound() {
        BatchSchedule three = template.change(List.of(DUAL, DUAL, new RoundSettings(1, 9)), ALLOCATION, null);
        BatchSchedule one = three.change(List.of(DUAL), ALLOCATION, null);

        assertThat(days(three)).startsWith(days(template).subList(0, 11).toArray(String[]::new))
                .endsWith("3 FILLING 29-32", "3 PROCESSING_1 32-34", "3 CONFIRMING 34-36", "4 PREF_FILLING 36-38");
        assertThat(one.stages()).isEqualTo(BatchSchedule.create(1, START).stages());
    }

    @Test
    @DisplayName("时间窗为半开区间：相邻阶段可以首尾相接，早 1 毫秒即为重叠")
    void adjacentWindowsDoNotOverlap() {
        StageWindow filling = template.stages().get(1);
        StageWindow early = new StageWindow(1, Stage.FILLING, filling.startAt().minusMillis(1), filling.endAt());

        assertThat(withWindow(filling).stages()).isEqualTo(template.stages());
        assertInvalid(() -> withWindow(early));
    }

    @Test
    @DisplayName("AC-01 开始时间等于或晚于结束时间：VALIDATION_FAILED；相差 1 毫秒可以，不足 1 毫秒按相等处理")
    void aWindowMustNotBeEmpty() {
        Instant start = template.stages().get(1).startAt();

        assertThat(withWindow(new StageWindow(1, Stage.FILLING, start, start.plusMillis(1))).stages()).hasSize(12);
        for (Instant end : List.of(start, start.minusMillis(1), start.plusNanos(999_999))) {
            assertInvalid(() -> withWindow(new StageWindow(1, Stage.FILLING, start, end)));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"1999-12-31T23:59:59Z", "2100-01-01T00:00:00Z", "+1000000000-12-31T23:59:59Z"})
    @DisplayName("明显有误、或数据库无法保存的时间：VALIDATION_FAILED")
    void rejectsImplausibleTimes(Instant time) {
        assertInvalid(() -> BatchSchedule.create(1, time));
        assertInvalid(() -> withWindow(new StageWindow(3, Stage.PREF_FILLING, template.stages().get(11).startAt(),
                time)));
    }

    @Test
    @DisplayName("时间窗缺少、多出或重复一个阶段：VALIDATION_FAILED；给出的次序不影响结果")
    void needsExactlyOneWindowPerStage() {
        List<StageWindow> windows = new ArrayList<>(template.stages());
        Collections.reverse(windows);
        assertThat(change(windows).stages()).isEqualTo(template.stages());

        assertInvalid(() -> change(List.of()));
        assertInvalid(() -> change(windows.subList(1, 12)));
        windows.add(windows.get(3));
        assertInvalid(() -> change(windows));
        assertInvalid(() -> template.change(List.of(DUAL, new RoundSettings(2, 6)), ALLOCATION, template.stages()));
    }

    @Test
    @DisplayName("第一轮的每题选报上限至多为 6，之后各轮不限；双选轮必须填写，调剂轮可以为空")
    void checksTheApplicationLimits() {
        template.change(List.of(DUAL, new RoundSettings(3, 7)), new RoundSettings(3, 100), null);

        assertInvalid(() -> template.change(List.of(new RoundSettings(3, 7), DUAL), ALLOCATION, null));
        assertInvalid(() -> template.change(List.of(DUAL, new RoundSettings(3, null)), ALLOCATION, null));
    }

    @Test
    @DisplayName("批次开始前没有冻结的内容；开始后，出题与审核期的时间窗不能再修改")
    void theStartFreezesTheReviewOfTheTopics() {
        BatchSchedule changed = adjust(template, null, Stage.TOPIC_REVIEW, 0, 6, 0);

        template.requireMayBecome(changed, false);
        assertFrozen(() -> template.requireMayBecome(changed, true));
        template.requireMayBecome(BatchSchedule.create(1, START), true);
    }

    @Test
    @DisplayName("BR-02 第一轮填报开始后：双选轮数、本轮的设置和已开始阶段的时间窗冻结，其余仍可修改")
    void aStartedRoundIsFrozen() {
        enter(template, 1, Stage.PROCESSING_1);

        assertFrozen(() -> template.requireMayBecome(BatchSchedule.create(1, START), true));
        assertFrozen(() -> template.requireMayBecome(BatchSchedule.create(3, START), true));
        assertFrozen(() -> template.requireMayBecome(withFirstLimit(template, 2), true));
        assertFrozen(() -> template.requireMayBecome(
                template.change(List.of(new RoundSettings(3, 5), DUAL), ALLOCATION, null), true));
        assertFrozen(() -> template.requireMayBecome(adjust(template, 1, Stage.PROCESSING_1, 10, 13, 1), true));

        template.requireMayBecome(adjust(template, 1, Stage.PROCESSING_2, 12, 15, 1), true);
        template.requireMayBecome(
                template.change(List.of(DUAL, new RoundSettings(1, 9)), new RoundSettings(2, 50), null), true);
    }

    @Test
    @DisplayName("调剂志愿填报开始后，调剂志愿个数上限冻结")
    void aStartedAllocationRoundIsFrozen() {
        enter(template, 1, Stage.CLOSED);
        enter(template, 2, Stage.CLOSED);
        BatchSchedule changed = template.change(List.of(DUAL, DUAL), new RoundSettings(2, null), null);

        template.requireMayBecome(changed, true);
        enter(template, 3, Stage.PREF_FILLING);
        assertFrozen(() -> template.requireMayBecome(changed, true));
    }

    @Test
    @DisplayName("提前结束而时间窗为空的阶段，不妨碍修改之后的轮次")
    void anEmptyWindowOfThePastIsAccepted() {
        List<StageWindow> windows = new ArrayList<>(template.stages());
        Instant start = windows.get(1).startAt();
        windows.set(1, new StageWindow(1, Stage.FILLING, start, start));
        BatchSchedule advanced = new BatchSchedule(template.rounds(), windows);

        assertThat(days(advanced.change(List.of(DUAL, new RoundSettings(1, 6)), ALLOCATION, null)))
                .contains("1 FILLING 7-7", "2 CONFIRMING 23-25");
    }

    @Test
    @DisplayName("决策 0019 第 12 条 提前推进：当前阶段结束于、下一阶段开始于推进时刻，其余不变")
    void anEarlyAdvanceChangesTwoWindows() {
        assertThat(days(advanceOnDay(template, 5))).startsWith("TOPIC_REVIEW 0-5", "1 FILLING 5-10",
                "1 PROCESSING_1 10-12").endsWith("3 PREF_FILLING 29-31");
        assertThat(days(advanceOnDay(template, -1))).as("before the stage has begun")
                .startsWith("TOPIC_REVIEW -1--1", "1 FILLING -1-10");
    }

    @Test
    @DisplayName("决策 0019 第 12 条 逾期推进：之后各阶段整体顺延同样的时长；按时推进不改动时间窗")
    void aLateAdvanceMovesTheLaterStages() {
        assertThat(days(advanceOnDay(template, 9))).startsWith("TOPIC_REVIEW 0-7", "1 FILLING 9-12",
                "1 PROCESSING_1 12-14").endsWith("3 PREF_FILLING 31-33");
        assertThat(advanceOnDay(template, 7).stages()).isEqualTo(template.stages());
    }

    @Test
    @DisplayName("两个阶段之间留有间隔时，在间隔内推进：下一阶段立即开始，仍按原定时间结束")
    void anAdvanceInAGapStartsTheNextStageAtOnce() {
        BatchSchedule withGap = adjust(template, 1, Stage.FILLING, 9, 12, 2);

        assertThat(days(advanceOnDay(withGap, 8))).startsWith("TOPIC_REVIEW 0-7", "1 FILLING 8-12",
                "1 PROCESSING_1 12-14");
    }

    @Test
    @DisplayName("决策 0019 第 12 条 关闭一轮：提前时只有确认阶段在此刻结束，下一轮的时间不变；逾期时之后各阶段顺延")
    void closingARoundMovesTheNextOneOnlyIfItIsLate() {
        assertThat(days(template.end(CONFIRMING, START.plus(Duration.ofDays(17))))).contains("1 PROCESSING_3 14-16",
                "1 CONFIRMING 16-17", "2 FILLING 18-21");
        assertThat(days(template.end(CONFIRMING, START.plus(Duration.ofDays(20))))).contains("1 PROCESSING_3 14-16",
                "1 CONFIRMING 16-18", "2 FILLING 20-23").endsWith("3 PREF_FILLING 31-33");
    }

    @Test
    @DisplayName("AC-55 ③ 延长当前阶段：之后各阶段整体顺延同样的时长，各自的时长不变")
    void anExtensionMovesTheLaterStages() {
        StageRef filling = new StageRef(1, Stage.FILLING);

        assertThat(days(template.extend(filling, START.plus(Duration.ofDays(12))))).startsWith("TOPIC_REVIEW 0-7",
                "1 FILLING 7-12", "1 PROCESSING_1 12-14").endsWith("3 PREF_FILLING 31-33");
        assertInvalid(() -> template.extend(filling, Instant.parse("2100-01-01T00:00:00Z")));
    }

    @Test
    @DisplayName("两轮之间留有间隔时，在间隔内关闭上一轮不算逾期：下一轮的时间不变，间隔过后才顺延")
    void closingARoundInAGapKeepsTheNextOne() {
        BatchSchedule withGap = adjust(template, 2, Stage.FILLING, 20, 23, 2);

        assertThat(days(withGap.end(CONFIRMING, START.plus(Duration.ofDays(19))))).contains("1 CONFIRMING 16-18",
                "2 FILLING 20-23", "2 PROCESSING_1 23-25");
        assertThat(days(withGap.end(CONFIRMING, START.plus(Duration.ofDays(21))))).contains("1 CONFIRMING 16-18",
                "2 FILLING 21-24", "2 PROCESSING_1 24-26");
    }

    @Test
    @DisplayName("AS-2 调剂志愿填报结束：提前时在此刻结束，逾期时时间窗不变；之后的阶段没有时间窗，不能直接推进")
    void theFillingStageOfTheAllocationRoundIsTheLastWindow() {
        StageRef filling = new StageRef(3, Stage.PREF_FILLING);

        assertThat(days(template.end(filling, START.plus(Duration.ofDays(30))))).endsWith("3 PREF_FILLING 29-30");
        assertThat(template.end(filling, START.plus(Duration.ofDays(40))).stages()).isEqualTo(template.stages());
        assertThat(template.next(filling)).isEqualTo(new StageRef(3, Stage.PREF_CLOSED));
        for (Stage stage : List.of(Stage.PREF_CLOSED, Stage.FROZEN, Stage.COMMITTED, Stage.SKIPPED)) {
            assertThat(template.next(new StageRef(3, stage))).isNull();
        }
    }

    private static BatchSchedule advanceOnDay(BatchSchedule schedule, int day) {
        return schedule.advance(new StageRef(1, Stage.FILLING), START.plus(Duration.ofDays(day)));
    }

    private BatchSchedule change(List<StageWindow> windows) {
        return template.change(List.of(DUAL, DUAL), ALLOCATION, windows);
    }

    private BatchSchedule withWindow(StageWindow window) {
        return change(template.stages().stream()
                .map(other -> other.ref().equals(window.ref()) ? window : other).toList());
    }

    private static BatchSchedule withFirstLimit(BatchSchedule schedule, int preferenceLimit) {
        return schedule.change(List.of(new RoundSettings(preferenceLimit, 6), DUAL), ALLOCATION, null);
    }

    /** Gives a stage another window, in days from the start, and moves the later ones by some days. */
    private static BatchSchedule adjust(BatchSchedule schedule, Integer roundNo, Stage stage, int from, int to,
            int laterDays) {
        int index = schedule.stages().stream().map(StageWindow::ref).toList().indexOf(new StageRef(roundNo, stage));
        List<StageWindow> windows = new ArrayList<>(schedule.stages());
        UnaryOperator<StageWindow> later = window -> new StageWindow(window.roundNo(), window.stage(),
                window.startAt().plus(Duration.ofDays(laterDays)), window.endAt().plus(Duration.ofDays(laterDays)));
        windows.subList(index + 1, windows.size()).replaceAll(later);
        windows.set(index, new StageWindow(roundNo, stage, START.plus(Duration.ofDays(from)),
                START.plus(Duration.ofDays(to))));
        return schedule.change(schedule.rounds().stream().limit(2).map(Round::settings).toList(), ALLOCATION, windows);
    }

    private static void enter(BatchSchedule schedule, int roundNo, Stage stage) {
        schedule.rounds().get(roundNo - 1).setStage(stage);
    }

    /** For example {@code 1 FILLING 7-10}: the round, the stage and its days, counted from the start. */
    private static List<String> days(BatchSchedule schedule) {
        return schedule.stages().stream().map(window -> (window.roundNo() == null ? "" : window.roundNo() + " ")
                + window.stage() + " " + Duration.between(START, window.startAt()).toDays()
                + "-" + Duration.between(START, window.endAt()).toDays()).toList();
    }

    private static void assertInvalid(ThrowingCallable change) {
        assertRejected(ErrorCode.VALIDATION_FAILED, change);
    }

    private static void assertFrozen(ThrowingCallable change) {
        assertRejected(ErrorCode.STAGE_CLOSED, change);
    }

    private static void assertRejected(ErrorCode code, ThrowingCallable change) {
        assertThatThrownBy(change).isInstanceOfSatisfying(BusinessException.class,
                exception -> assertThat(exception.getCode()).isEqualTo(code));
    }
}
