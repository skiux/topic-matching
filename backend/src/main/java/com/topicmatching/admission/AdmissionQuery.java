package com.topicmatching.admission;

import org.springdoc.core.annotations.ParameterObject;

/**
 * Selects pending and effective admissions; a condition that is null is ignored.
 *
 * @param keyword a part of the student's number or name, of the topic's title or of the teacher's name
 */
@ParameterObject
record AdmissionQuery(String keyword, AdmissionSource source) {
}
