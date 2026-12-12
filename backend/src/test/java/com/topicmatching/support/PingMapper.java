package com.topicmatching.support;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

/**
 * Test-only mapper used to check that the MyBatis starter works with this Spring Boot version (ADR 0001).
 */
@Mapper
public interface PingMapper {

    @Select("SELECT 1")
    int ping();
}
