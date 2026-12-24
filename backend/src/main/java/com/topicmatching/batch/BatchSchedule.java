package com.topicmatching.batch;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import com.topicmatching.common.error.BusinessException;
import com.topicmatching.common.error.ErrorCode;

/**
 * The rounds of a batch and the time windows of its stages, both in their order: the pure calculations of
 * FR-01. Defaults and ranges are those of docs/requirements/rule-parameters.md, sections 1 and 3.
 */
record BatchSchedule(List<Round> rounds, List<StageWindow> stages) {

    static final int DEFAULT_DUAL_SELECTION_ROUNDS = 2;

    private static final int MAX_DUAL_SELECTION_ROUNDS = 3;
    /** A time outside of these years can only be a mistake; the database cannot store every one of them. */
    private static final Instant EARLIEST = Instant.parse("2000-01-01T00:00:00Z");
    private static final Instant LATEST = Instant.parse("2100-01-01T00:00:00Z");
    private static final RoundSettings DUAL_SELECTION_DEFAULTS = new RoundSettings(3, 6);
    private static final RoundSettings ALLOCATION_DEFAULTS = new RoundSettings(3, null);
    private static final List<Stage> PROCESSING =
            List.of(Stage.PROCESSING_1, Stage.PROCESSING_2, Stage.PROCESSING_3);
    private static final Comparator<StageWindow> IN_ORDER =
            Comparator.comparing(StageWindow::roundNo, Comparator.nullsFirst(Comparator.naturalOrder()))
                    .thenComparing(StageWindow::stage);

    /** The template: default settings, and stages of the default length that follow each other without a gap. */
    static BatchSchedule create(int dualSelectionRounds, Instant start) {
        requirePlausible(start);
        List<Round> rounds = configure(List.of(),
                Collections.nCopies(dualSelectionRounds, DUAL_SELECTION_DEFAULTS), ALLOCATION_DEFAULTS);
        BatchSchedule schedule = new BatchSchedule(rounds,
                arrange(List.of(), rounds, start.truncatedTo(ChronoUnit.MILLIS)));
        schedule.check();
        return schedule;
    }

    /**
     * The schedule with other settings, checked but not compared with what is frozen, see {@link #requireMayBecome}.
     *
     * @param windows the time windows of all stages; null to keep the present ones and to generate them again
     *                from the first stage on that is added or removed (decision 0019, item 12)
     */
    BatchSchedule change(List<RoundSettings> dualSelection, RoundSettings allocation, List<StageWindow> windows) {
        if (windows == null && stages.isEmpty()) {
            throw invalid("批次还没有时间窗，须填写各阶段的时间窗");
        }
        List<Round> changed = configure(rounds, dualSelection, allocation);
        BatchSchedule schedule = new BatchSchedule(changed, windows == null
                ? arrange(stages, changed, stages.get(0).startAt())
                : windows.stream().map(StageWindow::inMilliseconds).sorted(IN_ORDER).toList());
        schedule.check(stages);
        return schedule;
    }

    /** Rejects a schedule with which a batch cannot start. */
    void check() {
        check(List.of());
    }

    /** @param present windows that may be empty, because a stage can be ended early, even at its start */
    private void check(List<StageWindow> present) {
        checkRounds();
        if (!stages.stream().map(StageWindow::ref).toList().equals(stagesOf(rounds))) {
            throw invalid("时间窗与批次的阶段不一致，各阶段须各有一个时间窗：" + String.join("、",
                    stagesOf(rounds).stream().map(StageRef::title).toList()));
        }
        Instant end = stages.get(0).startAt();
        for (StageWindow window : stages) {
            requirePlausible(window.startAt());
            requirePlausible(window.endAt());
            if (!window.startAt().isBefore(window.endAt()) && !present.contains(window)) {
                throw invalid(window.ref().title() + "的开始时间须早于结束时间");
            }
            if (window.startAt().isBefore(end)) {
                throw invalid(window.ref().title() + "的开始时间不能早于上一阶段的结束时间");
            }
            end = window.endAt();
        }
    }

    private void checkRounds() {
        int allocation = rounds.size() - 1;
        boolean ordered = IntStream.rangeClosed(0, allocation).allMatch(index -> {
            RoundType type = index == allocation ? RoundType.ALLOCATION : RoundType.DUAL_SELECTION;
            return rounds.get(index).getRoundType() == type && rounds.get(index).getRoundNo() == index + 1;
        });
        if (allocation < 1 || allocation > MAX_DUAL_SELECTION_ROUNDS || !ordered) {
            throw invalid("批次须有 1 至 3 个双选轮，最后是唯一一个调剂轮");
        }
        if (rounds.subList(0, allocation).stream().anyMatch(round -> round.getDefaultApplicationLimit() == null)) {
            throw invalid("双选轮须填写每题选报上限");
        }
        if (rounds.get(0).getDefaultApplicationLimit() > Round.MAX_FIRST_APPLICATION_LIMIT) {
            throw invalid("第一轮的每题选报上限不能超过 " + Round.MAX_FIRST_APPLICATION_LIMIT);
        }
    }

    /**
     * Rejects a change of what is frozen (BR-02): the number of rounds once the first round has started, the
     * settings of a round once it has started, and the time window of a stage once it has begun.
     */
    void requireMayBecome(BatchSchedule changed, boolean batchStarted) {
        if (rounds.stream().anyMatch(Round::hasStarted) && changed.rounds.size() != rounds.size()) {
            throw new BusinessException(ErrorCode.STAGE_CLOSED, "第一轮填报已经开始，不能再修改双选轮数");
        }
        for (Round round : rounds) {
            if (round.hasStarted()
                    && !changed.rounds.get(round.getRoundNo() - 1).settings().equals(round.settings())) {
                throw new BusinessException(ErrorCode.STAGE_CLOSED,
                        "第 " + round.getRoundNo() + " 轮的填报已经开始，不能再修改志愿上限和选报上限");
            }
        }
        for (StageWindow window : stages) {
            boolean begun = window.roundNo() == null
                    ? batchStarted
                    : rounds.get(window.roundNo() - 1).hasBegun(window.stage());
            if (begun && !changed.stages.contains(window)) {
                throw new BusinessException(ErrorCode.STAGE_CLOSED,
                        window.ref().title() + "已经开始，不能再修改时间窗");
            }
        }
    }

    /**
     * The stage to which the administrator can go on from the given one; null if there is none. A dual selection
     * round ends with CLOSED and the filling stage of the allocation round with PREF_CLOSED, which have no time
     * window. From there on the allocation decides on the stage.
     */
    StageRef next(StageRef stage) {
        if (stage.stage() == Stage.CONFIRMING) {
            return new StageRef(stage.roundNo(), Stage.CLOSED);
        }
        if (stage.stage() == Stage.PREF_FILLING) {
            return new StageRef(stage.roundNo(), Stage.PREF_CLOSED);
        }
        List<StageRef> withWindow = stagesOf(rounds);
        int index = withWindow.indexOf(stage.stage() == Stage.CLOSED
                ? new StageRef(stage.roundNo(), Stage.CONFIRMING)
                : stage);
        return index < 0 || index + 1 == withWindow.size() ? null : withWindow.get(index + 1);
    }

    /** The time windows when the batch is started: the review of the topics begins with it, also before the plan. */
    BatchSchedule start(Instant now) {
        StageWindow review = stages.get(0);
        if (!now.isBefore(review.startAt())) {
            return this;
        }
        List<StageWindow> windows = new ArrayList<>(stages);
        windows.set(0, new StageWindow(review.roundNo(), review.stage(), now, review.endAt()));
        return new BatchSchedule(rounds, List.copyOf(windows));
    }

    /**
     * The time windows when the stage begins at the given moment (decision 0019, item 12). Before its planned
     * start only this stage and the one before it change: one ends and the other begins at that moment. After
     * the planned start this stage and all later ones move by the delay.
     */
    BatchSchedule advance(StageRef stage, Instant now) {
        List<StageWindow> windows = new ArrayList<>(stages);
        int index = indexOf(stages, stage);
        StageWindow next = stages.get(index);
        if (now.isBefore(next.startAt())) {
            windows.set(index - 1, stages.get(index - 1).endedAt(now));
            windows.set(index, new StageWindow(next.roundNo(), next.stage(), now, next.endAt()));
        } else {
            delay(windows, index, Duration.between(next.startAt(), now));
        }
        return new BatchSchedule(rounds, List.copyOf(windows));
    }

    /**
     * The time windows when the stage is left at the given moment for one without a time window. The later ones
     * only move if the next one should have begun already, as in {@link #advance}.
     */
    BatchSchedule end(StageRef stage, Instant now) {
        List<StageWindow> windows = new ArrayList<>(stages);
        int index = indexOf(stages, stage);
        windows.set(index, stages.get(index).endedAt(now));
        if (index + 1 < stages.size() && now.isAfter(stages.get(index + 1).startAt())) {
            delay(windows, index + 1, Duration.between(stages.get(index + 1).startAt(), now));
        }
        return new BatchSchedule(rounds, List.copyOf(windows));
    }

    /** The time windows when the stage ends later than planned; all later ones move by the same time. */
    BatchSchedule extend(StageRef stage, Instant endAt) {
        List<StageWindow> windows = new ArrayList<>(stages);
        int index = indexOf(stages, stage);
        StageWindow present = stages.get(index);
        windows.set(index, new StageWindow(present.roundNo(), present.stage(), present.startAt(), endAt));
        delay(windows, index + 1, Duration.between(present.endAt(), endAt));
        BatchSchedule schedule = new BatchSchedule(rounds, List.copyOf(windows));
        schedule.check(stages);
        return schedule;
    }

    private static void delay(List<StageWindow> windows, int first, Duration delay) {
        windows.subList(first, windows.size()).replaceAll(window -> new StageWindow(window.roundNo(),
                window.stage(), window.startAt().plus(delay), window.endAt().plus(delay)));
    }

    /** What the business log records. */
    Map<String, Object> state() {
        return Map.of("rounds", rounds.stream().map(Round::settings).toList(), "stages", stages);
    }

    /** A round that is there already keeps its id and its progress. */
    private static List<Round> configure(List<Round> present, List<RoundSettings> dualSelection,
            RoundSettings allocation) {
        List<Round> rounds = new ArrayList<>();
        for (RoundSettings settings : dualSelection) {
            rounds.add(configureRound(present, RoundType.DUAL_SELECTION, rounds.size() + 1, settings));
        }
        rounds.add(configureRound(present, RoundType.ALLOCATION, rounds.size() + 1, allocation));
        return List.copyOf(rounds);
    }

    private static Round configureRound(List<Round> present, RoundType type, int roundNo, RoundSettings settings) {
        Round round = new Round();
        present.stream()
                .filter(other -> other.getRoundType() == type
                        && (type == RoundType.ALLOCATION || other.getRoundNo() == roundNo))
                .findFirst().ifPresent(other -> {
                    round.setId(other.getId());
                    round.setStatus(other.getStatus());
                    round.setStage(other.getStage());
                });
        round.setRoundType(type);
        round.setRoundNo(roundNo);
        round.setPreferenceLimit(settings.preferenceLimit());
        round.setDefaultApplicationLimit(settings.defaultApplicationLimit());
        return round;
    }

    /**
     * Lines the stages up from the start. A present one keeps its length and its distance to the stage before
     * it; a new one follows the stage before it at once and gets the default length.
     */
    private static List<StageWindow> arrange(List<StageWindow> present, List<Round> rounds, Instant start) {
        List<StageWindow> windows = new ArrayList<>();
        Instant end = start;
        for (StageRef stage : stagesOf(rounds)) {
            int index = indexOf(present, stage);
            Duration gap = index < 1
                    ? Duration.ZERO
                    : Duration.between(present.get(index - 1).endAt(), present.get(index).startAt());
            Duration length = index < 0
                    ? defaultLength(stage.stage())
                    : Duration.between(present.get(index).startAt(), present.get(index).endAt());
            Instant begin = end.plus(gap);
            end = begin.plus(length);
            windows.add(new StageWindow(stage.roundNo(), stage.stage(), begin, end));
        }
        return List.copyOf(windows);
    }

    /** The number of the allocation round depends on how many rounds come before it. */
    private static int indexOf(List<StageWindow> windows, StageRef stage) {
        return IntStream.range(0, windows.size())
                .filter(index -> stage.stage() == Stage.PREF_FILLING
                        ? windows.get(index).stage() == Stage.PREF_FILLING
                        : windows.get(index).ref().equals(stage))
                .findFirst().orElse(-1);
    }

    /** The stages with a time window; the later ones of the allocation round end when the administrator goes on. */
    private static List<StageRef> stagesOf(List<Round> rounds) {
        List<StageRef> stages = new ArrayList<>();
        stages.add(new StageRef(null, Stage.TOPIC_REVIEW));
        for (Round round : rounds) {
            int roundNo = round.getRoundNo();
            if (round.getRoundType() == RoundType.ALLOCATION) {
                stages.add(new StageRef(roundNo, Stage.PREF_FILLING));
                continue;
            }
            stages.add(new StageRef(roundNo, Stage.FILLING));
            PROCESSING.stream().limit(round.getPreferenceLimit())
                    .forEach(stage -> stages.add(new StageRef(roundNo, stage)));
            stages.add(new StageRef(roundNo, Stage.CONFIRMING));
        }
        return stages;
    }

    private static Duration defaultLength(Stage stage) {
        return Duration.ofDays(switch (stage) {
            case TOPIC_REVIEW -> 7;
            case FILLING -> 3;
            default -> 2;
        });
    }

    static void requirePlausible(Instant time) {
        if (time.isBefore(EARLIEST) || !time.isBefore(LATEST)) {
            throw invalid("时间须在 2000 年至 2099 年之间");
        }
    }

    private static BusinessException invalid(String detail) {
        return new BusinessException(ErrorCode.VALIDATION_FAILED, detail);
    }
}
