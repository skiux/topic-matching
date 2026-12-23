package com.topicmatching.person;

import java.util.List;

import org.apache.ibatis.annotations.Mapper;

@Mapper
interface MajorMapper {

    List<Major> selectAll();

    Major selectById(long id);

    /** Inserts the major and sets its generated id. */
    int insert(Major major);
}
