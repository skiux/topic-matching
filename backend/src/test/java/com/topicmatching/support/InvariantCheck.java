package com.topicmatching.support;

/** A property of the stored data that must hold after every round of a {@link ConcurrentTest}. */
public interface InvariantCheck {

    /** @throws AssertionError if the data violates the property */
    void verify();
}
