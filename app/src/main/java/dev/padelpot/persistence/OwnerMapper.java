package dev.padelpot.persistence;

import dev.padelpot.domain.*;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.*;
import org.pipelineframework.mapper.Mapper;

@ApplicationScoped
public class OwnerMapper implements Mapper<Owner, OwnerEntity> {
  public OwnerEntity toExternal(Owner owner) {
    var entity = new OwnerEntity();
    var change = owner.change();
    if (change != null) {
      entity.changeRequest = change.requestId();
      entity.changeOwner = change.ownerId();
      entity.changeStatus = change.status();
      entity.changeMessage = change.message();
    }
    entity.revisionId = owner.id() + ":" + owner.version();
    entity.ownerId = owner.id();
    entity.personaVersion = owner.version();
    entity.name = owner.name();
    entity.color = owner.color();
    var facts = new LinkedHashMap<String, OwnerEntity.StoredFact>();
    owner
        .facts()
        .forEach(
            f ->
                facts.put(
                    f.field(), new OwnerEntity.StoredFact(f.value(), f.source(), f.disclosure())));
    entity.factsJson = SnapshotJson.write(facts);
    entity.blockedJson = SnapshotJson.write(owner.blocked());
    return entity;
  }

  public Owner fromExternal(OwnerEntity entity) {
    var facts = SnapshotJson.readFactMap(entity.factsJson);
    var blocked = SnapshotJson.readStringList(entity.blockedJson);
    return new Owner(
        entity.ownerId,
        entity.name,
        entity.color,
        entity.personaVersion,
        facts.entrySet().stream()
            .map(
                e ->
                    new PersonaFact(
                        e.getKey(),
                        e.getValue().value,
                        e.getValue().source,
                        e.getValue().disclosure))
            .toList(),
        List.copyOf(blocked),
        new ChangeReceipt(
            entity.changeRequest == null ? "" : entity.changeRequest,
            entity.changeOwner == null ? "" : entity.changeOwner,
            entity.changeStatus == null ? "" : entity.changeStatus,
            entity.changeMessage == null ? "" : entity.changeMessage));
  }
}
