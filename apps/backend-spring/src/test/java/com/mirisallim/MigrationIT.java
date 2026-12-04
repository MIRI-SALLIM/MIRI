package com.mirisallim;

import static org.assertj.core.api.Assertions.assertThat;

import com.mirisallim.support.PostgresContainerConfig;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

@SpringBootTest
@Import(PostgresContainerConfig.class)
class MigrationIT {

  @Autowired JdbcClient jdbc;
  @Autowired Flyway flyway;

  @Test
  void baselineMigrationIsApplied() {
    Long applied =
        jdbc.sql("select count(*) from flyway_schema_history where version = '1' and success")
            .query(Long.class)
            .single();

    assertThat(applied).isEqualTo(1L);
  }

  @Test
  void migratingAgainExecutesNothing() {
    assertThat(flyway.info().applied()).as("migrations applied at startup").isNotEmpty();
    assertThat(flyway.migrate().migrationsExecuted).isZero();
  }
}
