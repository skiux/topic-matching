package com.topicmatching.oplog;

import java.time.Instant;
import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
interface OperationLogMapper {

    int insert(@Param("rows") List<OperationLogRow> rows, @Param("createdAt") Instant createdAt);
}
