package dev.padelpot.persistence;

import org.pipelineframework.persistence.annotation.SnapshotId;
import org.pipelineframework.persistence.annotation.SnapshotTable;

/** A versioned persistence representation; never passed to a business step or an agent. */
@SnapshotTable("owner_revision")
public class OwnerEntity {
  @SnapshotId public String revisionId;
  public String changeRequest;
  public String changeOwner;
  public String changeStatus;
  public String changeMessage;
  public String ownerId;
  public long personaVersion;
  public String name, color;
  public String factsJson;
  public String blockedJson;

  public static class StoredFact {
    public String value;
    public String source, disclosure;

    public StoredFact() {}

    public StoredFact(String value, String source, String disclosure) {
      this.value = value;
      this.source = source;
      this.disclosure = disclosure;
    }
  }
}
