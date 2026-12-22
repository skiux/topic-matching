package com.topicmatching.batch;

import java.util.List;

import org.apache.ibatis.annotations.Mapper;

@Mapper
interface BatchMapper {

    /** All batches, newest first. */
    List<Batch> selectAll();

    Batch selectById(long id);

    Batch selectByIdForShare(long id);

    Batch selectByIdForUpdate(long id);

    /** Inserts the batch and sets its generated id. */
    int insert(Batch batch);

    /** Stores the status and who started the batch. */
    int updateStarted(Batch batch);
}
