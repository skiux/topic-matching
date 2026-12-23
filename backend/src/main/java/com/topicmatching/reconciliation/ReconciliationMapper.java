package com.topicmatching.reconciliation;

import java.util.List;
import java.util.Map;

import org.apache.ibatis.annotations.Mapper;

/** Each query returns the rows of a batch that break the invariant of the same number. */
@Mapper
interface ReconciliationMapper {

    List<Map<String, Object>> selectC1(long batchId);

    List<Map<String, Object>> selectC2(long batchId);

    List<Map<String, Object>> selectC3(long batchId);

    List<Map<String, Object>> selectC4(long batchId);

    List<Map<String, Object>> selectC5(long batchId);

    List<Map<String, Object>> selectC6(long batchId);

    List<Map<String, Object>> selectC7(long batchId);

    List<Map<String, Object>> selectC8(long batchId);

    List<Map<String, Object>> selectC9(long batchId);

    List<Map<String, Object>> selectC10(long batchId);

    List<Map<String, Object>> selectC11(long batchId);

    List<Map<String, Object>> selectC12(long batchId);

    List<Map<String, Object>> selectC13(long batchId);

    List<Map<String, Object>> selectC14(long batchId);
}
