package com.topicmatching.quota;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.IntStream;

import com.topicmatching.common.error.BusinessException;
import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.common.error.ErrorItem;

/**
 * The items of a request that is carried out completely or not at all. If some of them break a rule, the
 * request is rejected and {@code errors} names their positions.
 *
 * @param name the name of the list in the request
 */
record Items<T>(String name, List<T> values) {

    /** @param violation returns why the item breaks the rule, in words the user can read, or null */
    void require(ErrorCode code, String field, Function<T, String> violation) {
        List<ErrorItem> errors = IntStream.range(0, values.size())
                .mapToObj(index -> {
                    String reason = violation.apply(values.get(index));
                    return reason == null ? null : new ErrorItem(name + "[" + index + "]." + field, reason);
                })
                .filter(Objects::nonNull).toList();
        if (!errors.isEmpty()) {
            throw new BusinessException(code, code.title(), errors);
        }
    }

    void requireDistinct(String field, Function<T, Long> id) {
        Set<Long> seen = new HashSet<>();
        require(ErrorCode.VALIDATION_FAILED, field, item -> seen.add(id.apply(item)) ? null : "重复出现");
    }
}
