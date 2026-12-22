package com.topicmatching.batch;

import java.time.Clock;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class BatchService {

    private final BatchMapper batchMapper;
    private final Clock clock;

    @Transactional(readOnly = true)
    public List<Batch> list() {
        return batchMapper.selectAll();
    }

    @Transactional
    public Batch save(String name) {
        Batch batch = new Batch();
        batch.setName(name);
        batch.setStatus(BatchStatus.DRAFT);
        batch.setCreatedAt(clock.instant());
        batchMapper.insert(batch);
        return batch;
    }
}
