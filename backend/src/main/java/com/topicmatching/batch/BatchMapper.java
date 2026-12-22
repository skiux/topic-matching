package com.topicmatching.batch;

import java.util.List;

import org.apache.ibatis.annotations.Mapper;

@Mapper
interface BatchMapper {

    /** All batches, newest first. */
    List<Batch> selectAll();

    /** Inserts the batch and sets its generated id. */
    int insert(Batch batch);
}
