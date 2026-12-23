package com.topicmatching.oplog;

import java.time.Instant;
import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import com.topicmatching.common.web.PageQuery;

@Mapper
interface OperationLogMapper {

    int insert(@Param("rows") List<OperationLogRow> rows, @Param("createdAt") Instant createdAt);

    List<OperationLogEntry> selectPage(@Param("query") OperationLogQuery query, @Param("page") PageQuery page);

    long count(@Param("query") OperationLogQuery query);
}
