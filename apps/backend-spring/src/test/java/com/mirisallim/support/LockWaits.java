package com.mirisallim.support;

import java.time.Instant;
import org.springframework.jdbc.core.simple.JdbcClient;

public final class LockWaits {

  private LockWaits() {}

  // Returns once `expected` connections wait on a lock while running a statement that matches
  // `queryLike`, so a test that holds the lock knows where they parked before releasing it.
  public static void await(JdbcClient jdbc, int expected, String queryLike) {
    Instant deadline = Instant.now().plusSeconds(10);
    while (Instant.now().isBefore(deadline)) {
      // Statistics views are snapshotted once per transaction, and callers usually run in one.
      jdbc.sql("select pg_stat_clear_snapshot()").query().listOfRows();
      int parked =
          jdbc.sql(
                  "select count(*) from pg_stat_activity"
                      + " where wait_event_type = 'Lock' and query ilike :query")
              .param("query", queryLike)
              .query(Integer.class)
              .single();
      if (parked >= expected) {
        return;
      }
      Thread.onSpinWait();
    }
    throw new AssertionError("no statement matching " + queryLike + " parked on a lock");
  }
}
