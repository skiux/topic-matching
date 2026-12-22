package com.topicmatching.support;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.TestTemplate;
import org.junit.jupiter.api.extension.AfterTestExecutionCallback;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.Extension;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.TestTemplateInvocationContext;
import org.junit.jupiter.api.extension.TestTemplateInvocationContextProvider;
import org.springframework.test.context.junit.jupiter.SpringExtension;

/**
 * A test in which threads compete for the same rows of the real database. It runs once by default;
 * {@code -Dconcurrency.repetitions=50} repeats it. After every round all {@link InvariantCheck}
 * beans are verified.
 *
 * <p>The test class must not be {@code @Transactional}: other threads see committed data only.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Tag("concurrency")
@TestTemplate
@ExtendWith(ConcurrentTest.Rounds.class)
public @interface ConcurrentTest {

    class Rounds implements TestTemplateInvocationContextProvider {

        @Override
        public boolean supportsTestTemplate(ExtensionContext context) {
            return true;
        }

        @Override
        public Stream<TestTemplateInvocationContext> provideTestTemplateInvocationContexts(ExtensionContext context) {
            int rounds = Integer.getInteger("concurrency.repetitions", 1);
            return IntStream.range(0, rounds).mapToObj(round -> new Round());
        }
    }

    class Round implements TestTemplateInvocationContext, AfterTestExecutionCallback {

        @Override
        public String getDisplayName(int invocationIndex) {
            return "round " + invocationIndex;
        }

        @Override
        public List<Extension> getAdditionalExtensions() {
            return List.of(this);
        }

        @Override
        public void afterTestExecution(ExtensionContext context) {
            SpringExtension.getApplicationContext(context).getBeanProvider(InvariantCheck.class)
                    .forEach(InvariantCheck::verify);
        }
    }
}
