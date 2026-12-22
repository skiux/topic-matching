package com.topicmatching.support;

import static org.assertj.core.api.Assertions.assertThat;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;

/** Shows that ./mvnw verify runs jqwik properties on the JUnit version managed by Spring Boot. */
class PropertyTestSmokeTests {

    @Property
    void reversingTwiceGivesTheOriginal(@ForAll String text) {
        String reversed = new StringBuilder(text).reverse().toString();
        assertThat(new StringBuilder(reversed).reverse().toString()).isEqualTo(text);
    }
}
