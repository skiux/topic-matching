package com.topicmatching.admission;

/**
 * An approved topic that is open to the student's major. An assignment needs a free place at all three levels.
 *
 * @param majorPlaces the free places for the student's major in this topic
 * @param ruledOut    whether the teacher has returned the student's application for it or the student has declined it
 */
record AssignableTopicResponse(long id, String title, String teacherName, int topicPlaces, int majorPlaces,
        int teacherPlaces, boolean ruledOut) {
}
