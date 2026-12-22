package com.topicmatching.batch;

import jakarta.validation.constraints.NotNull;
import org.jspecify.annotations.Nullable;

/** @param roundNo null for the stage that belongs to the batch itself */
public record StageRef(@Nullable Integer roundNo, @NotNull Stage stage) {

    /** For messages to the user. */
    String title() {
        return roundNo == null ? stage.getTitle() : "第 " + roundNo + " 轮" + stage.getTitle();
    }
}
