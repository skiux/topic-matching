package com.topicmatching.topic;

import java.util.ArrayList;
import java.util.List;

import org.jspecify.annotations.Nullable;

import com.topicmatching.common.error.BusinessException;
import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.common.error.ErrorItem;
import com.topicmatching.person.Major;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * What a teacher enters for a topic. A draft needs the title only; a topic under review needs all texts.
 *
 * @param capacity         1 by default
 * @param eligibleMajorIds null for all majors of the participants
 */
record TopicRequest(@NotBlank @Size(max = 200) String title, @Nullable @Size(max = 2000) String requirements,
        @Nullable @Size(max = 50) String topicType, @Nullable @Size(max = 50) String topicSource,
        @Nullable @Size(max = 5000) String content, @Nullable @Min(1) Integer capacity,
        @Nullable @Size(min = 1, message = "至少选择一个专业") List<@NotNull Long> eligibleMajorIds) {

    TopicRequest {
        capacity = capacity == null ? 1 : capacity;
    }

    static TopicRequest of(Topic topic) {
        return new TopicRequest(topic.getTitle(), topic.getRequirements(), topic.getTopicType(),
                topic.getTopicSource(), topic.getContent(), topic.getCapacity(),
                topic.getEligibleMajors().stream().map(Major::getId).toList());
    }

    /** @param majorIds in the order of the ids */
    TopicRequest withMajors(List<Long> majorIds) {
        return new TopicRequest(title, requirements, topicType, topicSource, content, capacity, majorIds);
    }

    void requireComplete() {
        List<ErrorItem> missing = new ArrayList<>();
        addIfBlank(missing, "requirements", requirements);
        addIfBlank(missing, "topicType", topicType);
        addIfBlank(missing, "topicSource", topicSource);
        addIfBlank(missing, "content", content);
        if (!missing.isEmpty()) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "提交审核的题目须填写要求、类型、来源和研究内容",
                    missing);
        }
    }

    private static void addIfBlank(List<ErrorItem> missing, String field, String value) {
        if (value == null || value.isBlank()) {
            missing.add(new ErrorItem(field, "不能为空"));
        }
    }
}
