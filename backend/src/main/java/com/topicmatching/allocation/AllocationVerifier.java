package com.topicmatching.allocation;

import java.util.List;
import java.util.stream.IntStream;

import com.topicmatching.allocation.algorithm.AllocRsd1;
import com.topicmatching.allocation.algorithm.AllocationDetail;
import com.topicmatching.allocation.algorithm.AllocationSnapshot;
import com.topicmatching.allocation.algorithm.CanonicalJson;

/**
 * Calculates a run again from its snapshot and compares it with what has been saved (docs/design/allocation.md,
 * section 6.1). The data of today plays no part in it.
 */
final class AllocationVerifier {

    private AllocationVerifier() {
    }

    /**
     * @param batchSeed the seed of the batch, of which the run has a copy
     * @param details   those of the run, in the order of processing
     * @return the first thing that does not fit; null if everything does
     */
    static String findProblem(AllocationRun run, long batchSeed, List<AllocationDetail> details) {
        if (!CanonicalJson.sha256(run.getSnapshotJson()).equals(run.getSnapshotSha256())) {
            return "快照与保存的摘要不符";
        }
        AllocationSnapshot snapshot = CanonicalJson.parse(run.getSnapshotJson());
        if (!CanonicalJson.inputSha256(snapshot.input()).equals(run.getInputSha256())) {
            return "输入数据与保存的摘要不符";
        }
        if (snapshot.seed() != run.getSeed() || batchSeed != run.getSeed()) {
            return "快照、运行记录和批次中的种子不同";
        }
        List<AllocationDetail> calculated = AllocRsd1.allocate(snapshot);
        if (calculated.size() != details.size()) {
            return "重算得到 " + calculated.size() + " 条明细，保存的有 " + details.size() + " 条";
        }
        return IntStream.range(0, details.size())
                .filter(index -> !calculated.get(index).equals(details.get(index))).boxed().findFirst()
                .map(index -> "第 " + (index + 1) + " 条明细与重算的结果不同").orElse(null);
    }
}
