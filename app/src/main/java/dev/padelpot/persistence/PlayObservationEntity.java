package dev.padelpot.persistence;

import org.pipelineframework.persistence.annotation.SnapshotId;
import org.pipelineframework.persistence.annotation.SnapshotTable;

@SnapshotTable("play_observation")
public class PlayObservationEntity {
  @SnapshotId public String revisionId;
  public String matchJson;
  public String ownersJson;
}
