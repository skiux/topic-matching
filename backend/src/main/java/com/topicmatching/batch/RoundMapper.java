package com.topicmatching.batch;

import org.apache.ibatis.annotations.Mapper;

@Mapper
interface RoundMapper {

    Round selectById(long id);

    boolean selectAllocationClosed(long batchId);
}
