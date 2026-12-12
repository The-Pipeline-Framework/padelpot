package dev.padelpot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.padelpot.persistence.ApprovedTurnEntity;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.pipelineframework.persistence.sql.SnapshotSqlAdapter;
import org.pipelineframework.persistence.sql.SqlColumnType;
import org.pipelineframework.persistence.sql.SqlDialects;
import org.pipelineframework.persistence.sql.SqlParameterSink;

class ApprovedHistorySchemaUpgradeTest {
  @Test
  void generatedDdlCreatesIdempotentSnapshotTableAndPreservesExistingHistory() throws Exception {
    String url = "jdbc:h2:mem:history-upgrade-" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1";
    @SuppressWarnings("unchecked")
    SnapshotSqlAdapter<ApprovedTurnEntity> adapter =
        (SnapshotSqlAdapter<ApprovedTurnEntity>)
            Class.forName("dev.padelpot.pipeline.ApprovedTurnEntitySnapshotSqlAdapter")
                .getDeclaredConstructor()
                .newInstance();
    String ddl = SqlDialects.H2.createTableDdl(adapter.tableSpec());
    String insertSql = SqlDialects.H2.insertSql(adapter.tableSpec(), false);

    var turn = new ApprovedTurnEntity();
    turn.eventId = "legacy-event";
    turn.tenantId = "tenant";
    turn.ownerId = "owner";
    turn.conversationId = "owner";
    turn.requestId = "request";
    turn.speaker = "agent";
    turn.occurredAt = Instant.now();
    turn.text = "retained history";
    turn.reviewRound = 0;

    try (var connection = DriverManager.getConnection(url, "sa", "")) {
      try (var statement = connection.createStatement()) {
        statement.execute(ddl);
      }
      try (var insert = connection.prepareStatement(insertSql)) {
        adapter.bind(
            turn,
            new SqlParameterSink() {
              private int index = 1;

              @Override
              public void addValue(Object value, SqlColumnType sqlType) {
                try {
                  insert.setObject(index++, value);
                } catch (SQLException e) {
                  throw new IllegalStateException(e);
                }
              }

              @Override
              public void addNull(SqlColumnType sqlType) {
                try {
                  insert.setNull(index++, Types.NULL);
                } catch (SQLException e) {
                  throw new IllegalStateException(e);
                }
              }
            });
        insert.executeUpdate();
      }
      // Re-running CREATE TABLE IF NOT EXISTS must not discard existing history.
      try (var statement = connection.createStatement()) {
        statement.execute(ddl);
      }
      try (var query =
               connection.prepareStatement(
                   "SELECT \"review_round\", \"text\" FROM \"approved_conversation_turn\" WHERE \"event_id\" = ?")) {
        query.setString(1, "legacy-event");
        try (var rs = query.executeQuery()) {
          assertTrue(rs.next());
          assertEquals(0, rs.getInt("review_round"));
          assertEquals("retained history", rs.getString("text"));
        }
      }
    }
  }
}
