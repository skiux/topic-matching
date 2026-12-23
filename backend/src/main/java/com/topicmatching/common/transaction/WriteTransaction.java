package com.topicmatching.common.transaction;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.lang.reflect.Method;

import org.springframework.core.annotation.AliasFor;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.resilience.annotation.Retryable;
import org.springframework.resilience.retry.MethodRetryPredicate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * A business write: one transaction that is repeated as a whole, up to three times, after a deadlock or
 * a lock wait timeout (ADR 0004). For public service methods that a controller calls. Services that take
 * part in the transaction of another service use {@code @Transactional(propagation = MANDATORY)}.
 *
 * <p>If the method changes data of a batch, its first statement locks the batch, see {@code BatchGuard}.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Transactional
@Retryable(includes = PessimisticLockingFailureException.class, predicate = WriteTransaction.Outermost.class,
        maxRetries = 3, delay = 50, jitter = 50)
public @interface WriteTransaction {

    /** The exceptions after which the changes are kept although the request fails. */
    @AliasFor(annotation = Transactional.class)
    Class<? extends Throwable>[] noRollbackFor() default {};

    /**
     * Repeats only the outermost method. The retry runs outside the transaction of its own method, so an
     * active transaction means that the method was called within another one, which has to start over.
     */
    class Outermost implements MethodRetryPredicate {

        @Override
        public boolean shouldRetry(Method method, Throwable failure) {
            return !TransactionSynchronizationManager.isActualTransactionActive();
        }
    }
}
