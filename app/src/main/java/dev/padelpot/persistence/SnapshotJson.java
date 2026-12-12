package dev.padelpot.persistence;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/** Compact Jackson 3 helper for flat JSON snapshot columns in PadelPot. */
final class SnapshotJson {
  private static final ObjectMapper MAPPER = new ObjectMapper();
  private static final TypeReference<List<String>> STRING_LIST = new TypeReference<>() {};
  private static final TypeReference<LinkedHashMap<String, String>> STRING_MAP = new TypeReference<>() {};
  private static final TypeReference<LinkedHashMap<String, OwnerEntity.StoredFact>> FACT_MAP =
      new TypeReference<>() {};
  private static final TypeReference<List<OwnerEntity>> OWNER_LIST = new TypeReference<>() {};

  private SnapshotJson() {}

  static String write(Object value) {
    return value == null ? null : MAPPER.writeValueAsString(value);
  }

  static List<String> readStringList(String json) {
    if (json == null || json.isBlank()) return List.of();
    return MAPPER.readValue(json, STRING_LIST);
  }

  static Map<String, String> readStringMap(String json) {
    if (json == null || json.isBlank()) return Map.of();
    return MAPPER.readValue(json, STRING_MAP);
  }

  static Map<String, OwnerEntity.StoredFact> readFactMap(String json) {
    if (json == null || json.isBlank()) return Map.of();
    return MAPPER.readValue(json, FACT_MAP);
  }

  static MatchEntity readMatch(String json) {
    if (json == null || json.isBlank()) return null;
    return MAPPER.readValue(json, MatchEntity.class);
  }

  static List<OwnerEntity> readOwners(String json) {
    if (json == null || json.isBlank()) return List.of();
    return MAPPER.readValue(json, OWNER_LIST);
  }
}
