package com.topicmatching.quota;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.topicmatching.common.error.BusinessException;
import com.topicmatching.common.error.ErrorCode;

import lombok.RequiredArgsConstructor;

/**
 * The places that an admission takes at three levels: the teacher's, the topic's and those of the
 * student's major in the topic (BR-09). Only the admission package uses it.
 */
@Service
@RequiredArgsConstructor
public class PlaceService {

    private final PlaceMapper placeMapper;

    /** Takes a place at each level, or none if one of the levels is full. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void occupy(long batchId, long teacherId, long topicId, long majorId) {
        // The rows are locked in the global order; which full level is reported follows another one (BR-09)
        boolean teacherHasPlace = placeMapper.updateTeacherOccupied(batchId, teacherId, 1) == 1;
        boolean topicHasPlace = placeMapper.updateTopicOccupied(topicId, 1) == 1;
        boolean majorHasPlace = placeMapper.updateMajorOccupied(topicId, majorId, 1) == 1;
        if (!topicHasPlace) {
            throw new BusinessException(ErrorCode.TOPIC_QUOTA_EXHAUSTED);
        }
        if (!majorHasPlace) {
            throw new BusinessException(ErrorCode.MAJOR_QUOTA_EXHAUSTED);
        }
        if (!teacherHasPlace) {
            throw new BusinessException(ErrorCode.TEACHER_QUOTA_EXHAUSTED);
        }
    }

    /** Gives back the place at each level that an admission has taken. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void release(long batchId, long teacherId, long topicId, long majorId) {
        placeMapper.updateTeacherOccupied(batchId, teacherId, -1);
        placeMapper.updateTopicOccupied(topicId, -1);
        placeMapper.updateMajorOccupied(topicId, majorId, -1);
    }
}
