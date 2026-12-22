package com.topicmatching.batch;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;

/** Gives a new development database one batch, so that the home pages have something to show. */
@Component
@Profile("dev")
@RequiredArgsConstructor
class DevBatchCreator implements ApplicationRunner {

    private final BatchService batchService;

    @Override
    public void run(ApplicationArguments args) {
        if (batchService.list().isEmpty()) {
            batchService.save("开发示例批次");
        }
    }
}
