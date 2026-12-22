package com.mirisallim.identity.persistence;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
public class LoginChallengeStore {

  public record ConsumedRow(String codeVerifier, String returnTo) {}

  private final JdbcClient jdbc;

  LoginChallengeStore(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  public void insert(
      String stateHash,
      String browserHash,
      String codeVerifier,
      String returnTo,
      Instant expiresAt) {
    jdbc.sql(
            """
            INSERT INTO oauth_challenges
                (state_hash, browser_hash, code_verifier, return_to, expires_at)
            VALUES (:stateHash, :browserHash, :codeVerifier, :returnTo, :expiresAt)
            """)
        .param("stateHash", stateHash)
        .param("browserHash", browserHash)
        .param("codeVerifier", codeVerifier)
        .param("returnTo", returnTo)
        .param("expiresAt", expiresAt.atOffset(ZoneOffset.UTC))
        .update();
  }

  // Reading and deleting in one statement is what makes a state single use: of two simultaneous
  // callbacks only one gets the row back.
  public Optional<ConsumedRow> consume(String stateHash, String browserHash, Instant now) {
    return jdbc.sql(
            """
            DELETE FROM oauth_challenges
            WHERE state_hash = :stateHash AND browser_hash = :browserHash AND expires_at > :now
            RETURNING code_verifier, return_to
            """)
        .param("stateHash", stateHash)
        .param("browserHash", browserHash)
        .param("now", now.atOffset(ZoneOffset.UTC))
        .query(
            (rs, row) -> new ConsumedRow(rs.getString("code_verifier"), rs.getString("return_to")))
        .optional();
  }

  public int deleteExpired(Instant now) {
    return jdbc.sql("DELETE FROM oauth_challenges WHERE expires_at <= :now")
        .param("now", now.atOffset(ZoneOffset.UTC))
        .update();
  }
}
