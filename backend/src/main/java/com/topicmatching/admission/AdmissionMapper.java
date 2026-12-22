package com.topicmatching.admission;

import org.apache.ibatis.annotations.Mapper;

@Mapper
interface AdmissionMapper {

    /** The pending admission that belongs to an application. */
    Admission selectPendingByApplication(long applicationId);

    /** Inserts the admission and sets its generated id. */
    int insert(Admission admission);
}
