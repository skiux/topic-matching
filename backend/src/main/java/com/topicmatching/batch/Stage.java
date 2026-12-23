package com.topicmatching.batch;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * The stages in their order: first the one of the batch, then those of dual selection rounds, then those of
 * the allocation round (docs/design/state-machines.md).
 */
@Getter
@RequiredArgsConstructor
public enum Stage {

    TOPIC_REVIEW("出题与审核期"),

    FILLING("填报"),
    PROCESSING_1("第 1 处理分段"),
    PROCESSING_2("第 2 处理分段"),
    PROCESSING_3("第 3 处理分段"),
    CONFIRMING("确认"),
    CLOSED("关闭"),

    PREF_FILLING("调剂志愿填报"),
    PREF_CLOSED("待冻结"),
    FROZEN("已冻结"),
    COMMITTED("已提交"),
    SKIPPED("已跳过");

    private final String title;

    /** The rank of the applications that teachers decide on in this stage (BR-16); 0 if they decide on none. */
    public int processedRank() {
        return switch (this) {
            case PROCESSING_1 -> 1;
            case PROCESSING_2 -> 2;
            case PROCESSING_3 -> 3;
            default -> 0;
        };
    }
}
