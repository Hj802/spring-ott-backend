package com.hj802.ott.catalog.service;

import com.hj802.ott.global.exception.ApiException;
import com.hj802.ott.global.exception.ErrorCode;
import java.util.function.Supplier;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Admin write transaction (api.md section 6): READ COMMITTED, so reads after a row lock see the
 * latest committed state rather than a snapshot taken earlier in the transaction. A deadlock or
 * lock wait timeout becomes 409 INVALID_STATE; the administrator reloads and retries.
 */
@Component
class AdminTransactions {
  private final TransactionTemplate template;

  AdminTransactions(PlatformTransactionManager transactionManager) {
    this.template = new TransactionTemplate(transactionManager);
    this.template.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
  }

  <T> T execute(Supplier<T> work) {
    try {
      return template.execute(status -> work.get());
    } catch (PessimisticLockingFailureException exception) {
      throw new ApiException(ErrorCode.INVALID_STATE);
    }
  }

  void run(Runnable work) {
    execute(
        () -> {
          work.run();
          return null;
        });
  }
}
