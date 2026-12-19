package com.hj802.ott.global.exception;

import java.sql.SQLException;

/** MySQL vendor error codes used where a DB constraint decides the API result. */
public final class MySqlErrors {
  public static final int DUPLICATE_KEY = 1062;
  public static final int ROW_IS_REFERENCED = 1451;

  private MySqlErrors() {}

  /** True when any cause in the chain is a MySQL error with this code. */
  public static boolean is(Throwable exception, int errorCode) {
    for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
      if (cause instanceof SQLException sql && sql.getErrorCode() == errorCode) {
        return true;
      }
    }
    return false;
  }
}
