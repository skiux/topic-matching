package com.topicmatching.allocation;

import java.util.List;

import com.topicmatching.allocation.algorithm.AllocationDetail;

/**
 * Everything that is needed to calculate a run again without the application, see scripts/allocation_reference.py.
 * There are only ids and numbers in it.
 *
 * @param snapshot the canonical text, whose digest is snapshotSha256
 */
record AllocationExportResponse(long runId, String algorithmVersion, long seed, String inputSha256,
        String snapshotSha256, String snapshot, List<AllocationDetail> details) {

    static AllocationExportResponse of(AllocationRun run, List<AllocationDetail> details) {
        return new AllocationExportResponse(run.getId(), run.getAlgorithmVersion(), run.getSeed(),
                run.getInputSha256(), run.getSnapshotSha256(), run.getSnapshotJson(), details);
    }
}
