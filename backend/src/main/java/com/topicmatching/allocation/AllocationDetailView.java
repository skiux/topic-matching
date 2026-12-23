package com.topicmatching.allocation;

import com.topicmatching.allocation.algorithm.AllocationDetail;
import com.topicmatching.allocation.algorithm.AllocationDetail.MatchType;

import lombok.Getter;
import lombok.Setter;

/** An {@link AllocationDetail} with the names that the pages show. */
@Getter
@Setter
class AllocationDetailView {

    private int sequenceNo;
    private long studentId;
    private String studentNo;
    private String studentName;
    private String majorName;
    private MatchType matchType;
    private String topicTitle;
    private String teacherName;
    private Integer preferenceRank;
    private Integer candidateCount;
    private Integer drawnIndex;
    private String preferenceMisses;
    /** Whether an administrator has changed the result since the run was committed. */
    private boolean changed;
}
