package dev.padelpot.persistence;

import dev.padelpot.domain.*;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.LinkedHashMap;
import org.pipelineframework.mapper.Mapper;

@ApplicationScoped
public class MatchMapper implements Mapper<Match, MatchEntity> {
  public MatchEntity toExternal(Match match) {
    var entity = new MatchEntity();
    var change = match.change();
    if (change != null) {
      entity.changeRequest = change.requestId();
      entity.changeOwner = change.ownerId();
      entity.changeStatus = change.status();
      entity.changeMessage = change.message();
    }
    entity.revisionId = match.id() + ":" + match.version();
    entity.matchId = match.id();
    entity.matchVersion = match.version();
    entity.organizer = match.organizer();
    entity.style = match.style();
    entity.area = match.area();
    entity.matchDate = match.date();
    entity.level = match.level();
    entity.status = match.status();
    entity.hour = match.hour();
    entity.cancelled = match.cancelled();
    entity.played = match.played();
    var players = new LinkedHashMap<String, String>();
    var teams = new LinkedHashMap<String, String>();
    match.players().forEach(p -> {
      players.put(p.ownerId(), p.side());
      teams.put(p.ownerId(), p.team());
    });
    entity.playersJson = SnapshotJson.write(players);
    entity.teamsJson = SnapshotJson.write(teams);
    return entity;
  }

  public Match fromExternal(MatchEntity entity) {
    var players = SnapshotJson.readStringMap(entity.playersJson);
    var teams = SnapshotJson.readStringMap(entity.teamsJson);
    return new Match(
        entity.matchId,
        entity.organizer,
        entity.style,
        entity.area,
        entity.matchDate,
        entity.level,
        entity.status,
        entity.hour,
        entity.matchVersion,
        players.entrySet().stream()
            .map(
                e ->
                    new Participation(
                        e.getKey(), e.getValue(), teams.getOrDefault(e.getKey(), "")))
            .toList(),
        entity.cancelled,
        entity.played,
        new ChangeReceipt(
            entity.changeRequest == null ? "" : entity.changeRequest,
            entity.changeOwner == null ? "" : entity.changeOwner,
            entity.changeStatus == null ? "" : entity.changeStatus,
            entity.changeMessage == null ? "" : entity.changeMessage));
  }
}
