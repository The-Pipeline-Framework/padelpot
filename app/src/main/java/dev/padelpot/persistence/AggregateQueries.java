package dev.padelpot.persistence;

import dev.padelpot.domain.*;
import io.quarkus.runtime.StartupEvent;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import jakarta.interceptor.Interceptor;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.*;
import javax.sql.DataSource;

/**
 * Local database observation and explicit erasure for the demo; writes belong to the TPF aspect.
 */
@ApplicationScoped
public class AggregateQueries {
  @Inject DataSource dataSource;
  @Inject OwnerMapper owners;
  @Inject MatchMapper matches;

  public record HistoryTurn(long cursor, String eventId, String speaker, String text, String occurredAt) {}

  public record HistoryPage(List<HistoryTurn> turns, Optional<Long> nextCursor) {
    public HistoryPage {
      turns = List.copyOf(turns);
      nextCursor = Objects.requireNonNull(nextCursor);
    }
  }

  void syncCursorOnStartup(@Observes @Priority(Interceptor.Priority.APPLICATION + 600) StartupEvent ignored) {
    try (Connection conn = dataSource.getConnection();
         PreparedStatement ps = conn.prepareStatement("SELECT COALESCE(MAX(\"cursor\"), 0) FROM \"approved_conversation_turn\"");
         ResultSet rs = ps.executeQuery()) {
      if (rs.next()) {
        ApprovedTurnEntity.syncCursor(rs.getLong(1));
      }
    } catch (SQLException ignoredWhenTableMissing) {
      // Schema bootstrap may be disabled or not yet initialized in unit tests.
    }
  }

  public HistoryPage historyPage(String tenantId, String ownerId, long afterCursor, int limit) {
    if (afterCursor < 0 || limit < 1 || limit > 100)
      throw new IllegalArgumentException("Invalid history cursor or limit");
    String sql =
        "SELECT \"cursor\", \"event_id\", \"speaker\", \"text\", \"occurred_at\" "
            + "FROM \"approved_conversation_turn\" "
            + "WHERE \"tenant_id\" = ? AND \"owner_id\" = ? AND \"cursor\" > ? "
            + "AND (\"status\" IS NULL OR \"status\" <> 'HISTORY_ERASED') "
            + "ORDER BY \"cursor\" ASC FETCH FIRST ? ROWS ONLY";
    var rows = new ArrayList<HistoryTurn>();
    try (Connection conn = dataSource.getConnection();
         PreparedStatement ps = conn.prepareStatement(sql)) {
      ps.setString(1, tenantId);
      ps.setString(2, ownerId);
      ps.setLong(3, afterCursor);
      ps.setInt(4, limit + 1);
      try (ResultSet rs = ps.executeQuery()) {
        while (rs.next()) {
          rows.add(toHistoryTurn(rs));
        }
      }
    } catch (SQLException e) {
      throw new IllegalStateException("Failed to load conversation history page", e);
    }
    var page = rows.stream().limit(limit).toList();
    return new HistoryPage(
        page,
        rows.size() > limit ? Optional.of(page.getLast().cursor()) : Optional.empty());
  }

  /** A finite, owner-scoped observation. The enclosing persona.snapshot Query captures its result. */
  public List<HistoryTurn> recentHistory(String tenantId, String ownerId, String currentRequestId, int limit) {
    if (limit < 1 || limit > 100) throw new IllegalArgumentException("History limit must be 1..100");
    String sql =
        "SELECT \"cursor\", \"event_id\", \"speaker\", \"text\", \"occurred_at\" "
            + "FROM \"approved_conversation_turn\" "
            + "WHERE \"tenant_id\" = ? AND \"owner_id\" = ? AND \"request_id\" <> ? "
            + "AND (\"status\" IS NULL OR \"status\" <> 'HISTORY_ERASED') "
            + "ORDER BY \"cursor\" DESC FETCH FIRST ? ROWS ONLY";
    var newest = new ArrayList<HistoryTurn>();
    try (Connection conn = dataSource.getConnection();
         PreparedStatement ps = conn.prepareStatement(sql)) {
      ps.setString(1, tenantId);
      ps.setString(2, ownerId);
      ps.setString(3, currentRequestId);
      ps.setInt(4, limit);
      try (ResultSet rs = ps.executeQuery()) {
        while (rs.next()) {
          newest.add(toHistoryTurn(rs));
        }
      }
    } catch (SQLException e) {
      throw new IllegalStateException("Failed to load recent conversation history", e);
    }
    var chronological = new ArrayList<HistoryTurn>(newest.size());
    for (int index = newest.size() - 1; index >= 0; index--) {
      chronological.add(newest.get(index));
    }
    return List.copyOf(chronological);
  }

  public List<HistoryTurn> allHistory(String tenantId, String ownerId) {
    String sql =
        "SELECT \"cursor\", \"event_id\", \"speaker\", \"text\", \"occurred_at\" "
            + "FROM \"approved_conversation_turn\" "
            + "WHERE \"tenant_id\" = ? AND \"owner_id\" = ? "
            + "AND (\"status\" IS NULL OR \"status\" <> 'HISTORY_ERASED') "
            + "ORDER BY \"cursor\" ASC";
    var turns = new ArrayList<HistoryTurn>();
    try (Connection conn = dataSource.getConnection();
         PreparedStatement ps = conn.prepareStatement(sql)) {
      ps.setString(1, tenantId);
      ps.setString(2, ownerId);
      try (ResultSet rs = ps.executeQuery()) {
        while (rs.next()) {
          turns.add(toHistoryTurn(rs));
        }
      }
    } catch (SQLException e) {
      throw new IllegalStateException("Failed to load conversation history", e);
    }
    return List.copyOf(turns);
  }

  public int eraseConversation(String tenantId, String ownerId) {
    String sql =
        "DELETE FROM \"approved_conversation_turn\" WHERE \"tenant_id\" = ? AND \"owner_id\" = ?";
    try (Connection conn = dataSource.getConnection();
         PreparedStatement ps = conn.prepareStatement(sql)) {
      ps.setString(1, tenantId);
      ps.setString(2, ownerId);
      return ps.executeUpdate();
    } catch (SQLException e) {
      throw new IllegalStateException("Failed to erase conversation history", e);
    }
  }

  public List<Owner> owners() {
    var latest = new LinkedHashMap<String, OwnerEntity>();
    try (Connection conn = dataSource.getConnection()) {
      try (PreparedStatement ps = conn.prepareStatement("SELECT \"owners_json\" FROM \"play_observation\"");
           ResultSet rs = ps.executeQuery()) {
        while (rs.next()) {
          for (OwnerEntity observed : SnapshotJson.readOwners(rs.getString(1))) {
            mergeOwner(latest, observed);
          }
        }
      }
      String sql =
          "SELECT \"revision_id\", \"change_request\", \"change_owner\", \"change_status\", \"change_message\", "
              + "\"owner_id\", \"persona_version\", \"name\", \"color\", \"facts_json\", \"blocked_json\" "
              + "FROM \"owner_revision\" ORDER BY \"persona_version\" ASC";
      try (PreparedStatement ps = conn.prepareStatement(sql);
           ResultSet rs = ps.executeQuery()) {
        while (rs.next()) {
          var entity = new OwnerEntity();
          entity.revisionId = rs.getString(1);
          entity.changeRequest = rs.getString(2);
          entity.changeOwner = rs.getString(3);
          entity.changeStatus = rs.getString(4);
          entity.changeMessage = rs.getString(5);
          entity.ownerId = rs.getString(6);
          entity.personaVersion = rs.getLong(7);
          entity.name = rs.getString(8);
          entity.color = rs.getString(9);
          entity.factsJson = rs.getString(10);
          entity.blockedJson = rs.getString(11);
          mergeOwner(latest, entity);
        }
      }
    } catch (SQLException e) {
      throw new IllegalStateException("Failed to load owners", e);
    }
    return latest.values().stream().map(owners::fromExternal).toList();
  }

  public List<Match> matches() {
    var latest = new LinkedHashMap<String, MatchEntity>();
    try (Connection conn = dataSource.getConnection()) {
      try (PreparedStatement ps = conn.prepareStatement("SELECT \"match_json\" FROM \"play_observation\"");
           ResultSet rs = ps.executeQuery()) {
        while (rs.next()) {
          MatchEntity observed = SnapshotJson.readMatch(rs.getString(1));
          if (observed != null) {
            mergeMatch(latest, observed);
          }
        }
      }
      String sql =
          "SELECT \"revision_id\", \"change_request\", \"change_owner\", \"change_status\", \"change_message\", "
              + "\"match_id\", \"organizer\", \"style\", \"area\", \"match_date\", \"level\", \"status\", "
              + "\"match_hour\", \"match_version\", \"cancelled\", \"played\", \"players_json\", \"teams_json\" "
              + "FROM \"match_revision\" ORDER BY \"match_version\" ASC";
      try (PreparedStatement ps = conn.prepareStatement(sql);
           ResultSet rs = ps.executeQuery()) {
        while (rs.next()) {
          var entity = new MatchEntity();
          entity.revisionId = rs.getString(1);
          entity.changeRequest = rs.getString(2);
          entity.changeOwner = rs.getString(3);
          entity.changeStatus = rs.getString(4);
          entity.changeMessage = rs.getString(5);
          entity.matchId = rs.getString(6);
          entity.organizer = rs.getString(7);
          entity.style = rs.getString(8);
          entity.area = rs.getString(9);
          entity.matchDate = rs.getString(10);
          entity.level = rs.getString(11);
          entity.status = rs.getString(12);
          entity.hour = rs.getInt(13);
          entity.matchVersion = rs.getLong(14);
          entity.cancelled = rs.getBoolean(15);
          entity.played = rs.getBoolean(16);
          entity.playersJson = rs.getString(17);
          entity.teamsJson = rs.getString(18);
          mergeMatch(latest, entity);
        }
      }
    } catch (SQLException e) {
      throw new IllegalStateException("Failed to load matches", e);
    }
    return latest.values().stream().map(matches::fromExternal).toList();
  }

  public void eraseOwnerHistory(String ownerId) {
    try (Connection conn = dataSource.getConnection()) {
      boolean previousAutoCommit = conn.getAutoCommit();
      conn.setAutoCommit(false);
      try {
        var updatedObservations = new LinkedHashMap<String, String>();
        try (PreparedStatement ps =
                 conn.prepareStatement("SELECT \"revision_id\", \"owners_json\" FROM \"play_observation\" FOR UPDATE");
             ResultSet rs = ps.executeQuery()) {
          while (rs.next()) {
            String revisionId = rs.getString(1);
            List<OwnerEntity> existing = new ArrayList<>(SnapshotJson.readOwners(rs.getString(2)));
            if (existing.removeIf(o -> ownerId.equals(o.ownerId))) {
              updatedObservations.put(revisionId, SnapshotJson.write(existing));
            }
          }
        }
        if (!updatedObservations.isEmpty()) {
          try (PreparedStatement update =
                   conn.prepareStatement("UPDATE \"play_observation\" SET \"owners_json\" = ? WHERE \"revision_id\" = ?")) {
            for (var entry : updatedObservations.entrySet()) {
              update.setString(1, entry.getValue());
              update.setString(2, entry.getKey());
              update.addBatch();
            }
            update.executeBatch();
          }
        }
        try (PreparedStatement delete =
                 conn.prepareStatement("DELETE FROM \"owner_revision\" WHERE \"owner_id\" = ?")) {
          delete.setString(1, ownerId);
          delete.executeUpdate();
        }
        conn.commit();
      } catch (SQLException e) {
        conn.rollback();
        throw e;
      } finally {
        conn.setAutoCommit(previousAutoCommit);
      }
    } catch (SQLException e) {
      throw new IllegalStateException("Failed to erase owner history for " + ownerId, e);
    }
  }

  public void clearFixtures() {
    try (Connection conn = dataSource.getConnection()) {
      boolean previousAutoCommit = conn.getAutoCommit();
      conn.setAutoCommit(false);
      try {
        for (String table :
            List.of("approved_conversation_turn", "play_observation", "owner_revision", "match_revision")) {
          try (PreparedStatement ps = conn.prepareStatement("DELETE FROM \"" + table + "\"")) {
            ps.executeUpdate();
          }
        }
        conn.commit();
      } catch (SQLException e) {
        conn.rollback();
        throw e;
      } finally {
        conn.setAutoCommit(previousAutoCommit);
      }
    } catch (SQLException e) {
      throw new IllegalStateException("Failed to clear fixtures", e);
    }
  }

  private static void mergeOwner(Map<String, OwnerEntity> latest, OwnerEntity candidate) {
    if (candidate == null || candidate.ownerId == null) return;
    latest.merge(
        candidate.ownerId,
        candidate,
        (existing, incoming) -> incoming.personaVersion >= existing.personaVersion ? incoming : existing);
  }

  private static void mergeMatch(Map<String, MatchEntity> latest, MatchEntity candidate) {
    if (candidate == null || candidate.matchId == null) return;
    latest.merge(
        candidate.matchId,
        candidate,
        (existing, incoming) -> incoming.matchVersion >= existing.matchVersion ? incoming : existing);
  }

  private static HistoryTurn toHistoryTurn(ResultSet rs) throws SQLException {
    long cursor = rs.getLong("cursor");
    ApprovedTurnEntity.syncCursor(cursor);
    return new HistoryTurn(
        cursor,
        rs.getString("event_id"),
        rs.getString("speaker"),
        rs.getString("text"),
        readInstant(rs, "occurred_at").toString());
  }

  private static Instant readInstant(ResultSet rs, String column) throws SQLException {
    Object value = rs.getObject(column);
    if (value instanceof Instant instant) return instant;
    if (value instanceof OffsetDateTime odt) return odt.toInstant();
    if (value instanceof Timestamp ts) return ts.toInstant();
    return Instant.parse(value.toString());
  }
}
