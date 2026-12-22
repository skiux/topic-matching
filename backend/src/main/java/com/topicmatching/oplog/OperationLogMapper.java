package com.topicmatching.oplog;

import java.time.Instant;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
interface OperationLogMapper {

    int insert(@Param("log") OperationLog log, @Param("beforeState") String beforeState,
            @Param("afterState") String afterState, @Param("createdAt") Instant createdAt);
}
