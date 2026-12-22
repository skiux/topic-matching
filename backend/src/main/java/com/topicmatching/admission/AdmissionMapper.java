package com.topicmatching.admission;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
interface AdmissionMapper {

    Admission selectById(long id);

    /** The pending admission that belongs to an application. */
    Admission selectPendingByApplication(long applicationId);

    /** Inserts the admission and sets its generated id. */
    int insert(Admission admission);

    /** Writes the decision, but only if the row still has the expected status. */
    int updateDecision(@Param("admission") Admission admission, @Param("expected") AdmissionStatus expected);
}
