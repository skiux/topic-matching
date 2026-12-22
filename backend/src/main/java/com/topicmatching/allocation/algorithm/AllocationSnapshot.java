package com.topicmatching.allocation.algorithm;

/** Everything a run of the allocation depends on: the version of the algorithm, the input and the 48-bit seed. */
public record AllocationSnapshot(String algorithmVersion, AllocationInput input, long seed) {

    public AllocationSnapshot {
        // java.util.Random ignores the higher bits, so two different seeds would give the same result
        if (seed < 0 || seed >= 1L << 48) {
            throw new IllegalArgumentException("The seed must have 48 bits: " + seed);
        }
    }
}
