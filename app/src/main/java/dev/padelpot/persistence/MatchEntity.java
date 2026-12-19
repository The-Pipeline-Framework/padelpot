package dev.padelpot.persistence;

import org.pipelineframework.persistence.annotation.SnapshotColumn;
import org.pipelineframework.persistence.annotation.SnapshotId;
import org.pipelineframework.persistence.annotation.SnapshotTable;

@SnapshotTable("match_revision")
public class MatchEntity {
  @SnapshotId public String revisionId;
  public String changeRequest;
  public String changeOwner;
  public String changeStatus;
  public String changeMessage;
  public String matchId, organizer, style, area, matchDate, level, status;

  @SnapshotColumn("match_hour")
  public int hour;

  public long matchVersion;
  public boolean cancelled, played;
  public String playersJson;
  public String teamsJson;
}
