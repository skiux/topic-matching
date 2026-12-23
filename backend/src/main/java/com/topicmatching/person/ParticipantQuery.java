package com.topicmatching.person;

import org.springdoc.core.annotations.ParameterObject;

/**
 * Selects participants of a batch; a condition that is null is ignored.
 *
 * @param keyword a part of the student number or the name
 * @param majorId the major of the snapshot
 */
@ParameterObject
public record ParticipantQuery(String keyword, Long majorId, MatchStatus matchStatus) {
}
