package com.topicmatching.batch;

import java.time.Clock;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;

/** Gives a new development database one draft from the template, so that the pages have something to show. */
@Component
@Profile("dev")
@RequiredArgsConstructor
class DevBatchCreator implements ApplicationRunner {

    private final BatchMapper batchMapper;
    private final BatchService batchService;
    private final Clock clock;

    @Override
    public void run(ApplicationArguments args) {
        if (batchMapper.selectAll().isEmpty()) {
            batchService.save("开发示例批次", BatchSchedule.DEFAULT_DUAL_SELECTION_ROUNDS, clock.instant(), null);
        }
    }
}
