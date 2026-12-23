package com.topicmatching.batch;

import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
interface BatchMapper {

    /** Newest first. */
    List<Batch> selectAll();

    /** The started batches that the student takes part in, newest first. */
    List<Batch> selectByStudentUser(long userId);

    /** The started batches in which the teacher has a quota, newest first. */
    List<Batch> selectByTeacherUser(long userId);

    Batch selectById(long id);

    Batch selectByIdForShare(long id);

    Batch selectByIdForUpdate(long id);

    /** Inserts the batch and sets its generated id. */
    int insert(Batch batch);

    /** Stores the status and who started the batch. */
    int updateStarted(Batch batch);

    /** Does nothing if the batch has a seed already. */
    int updateRandomSeed(@Param("id") long id, @Param("seed") long seed);
}
