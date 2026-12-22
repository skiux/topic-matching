package com.topicmatching.common.transaction;

import org.springframework.context.annotation.Configuration;
import org.springframework.resilience.annotation.EnableResilientMethods;

/** Activates the retries of {@link WriteTransaction}; Spring applies them outside the transaction. */
@Configuration(proxyBeanMethods = false)
@EnableResilientMethods
class TransactionConfig {
}
