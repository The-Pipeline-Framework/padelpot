package dev.padelpot.persistence;

import java.time.Instant;
import java.util.concurrent.atomic.AtomicLong;
import org.pipelineframework.persistence.annotation.SnapshotColumn;
import org.pipelineframework.persistence.annotation.SnapshotId;
import org.pipelineframework.persistence.annotation.SnapshotTable;

/** Application-owned, immutable accepted dialogue value. Event IDs survive admission retries. */
@SnapshotTable("approved_conversation_turn")
public class ApprovedTurnEntity {
  private static final AtomicLong CURSOR_SEQUENCE = new AtomicLong(0L);

  @SnapshotId public String eventId;
  public long cursor;
  @SnapshotColumn(nullable = false) public String tenantId;
  @SnapshotColumn(nullable = false) public String ownerId;
  @SnapshotColumn(nullable = false) public String conversationId;
  @SnapshotColumn(nullable = false) public String requestId;
  @SnapshotColumn(nullable = false) public String speaker;
  @SnapshotColumn(nullable = false) public Instant occurredAt;
  @SnapshotColumn(nullable = false) public String text;
  public String ownerText;

  // The selected persistence mapping is reversible without storing model prompts or proposals.
  public String actorId, rootOwnerId, mode, matchId, style, side, lastAction, team, status;
  public String reviewKind, reviewField, reviewValue;
  @SnapshotColumn("turn_number") public int turn;
  public int reviewRound;
  @SnapshotColumn("requested_hour") public int hour;
  public long deadline, ownerVersion, organizerVersion;
  public String transcriptJson;

  public ApprovedTurnEntity() {
    this.cursor = nextCursor();
  }

  public static long nextCursor() {
    return CURSOR_SEQUENCE.incrementAndGet();
  }

  public static void syncCursor(long maxObservedCursor) {
    CURSOR_SEQUENCE.accumulateAndGet(maxObservedCursor, Math::max);
  }
}
