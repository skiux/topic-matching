package com.topicmatching.oplog;

/** An entry with its states as JSON. */
record OperationLogRow(OperationLog log, String beforeState, String afterState) {
}
