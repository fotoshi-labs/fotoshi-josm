// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import static org.openstreetmap.josm.tools.I18n.tr;

import java.util.*;
import org.openstreetmap.josm.actions.upload.UploadHook;
import org.openstreetmap.josm.command.*;
import org.openstreetmap.josm.data.APIDataSet;
import org.openstreetmap.josm.data.UndoRedoHandler;
import org.openstreetmap.josm.data.osm.*;
import org.openstreetmap.josm.data.projection.ProjectionRegistry;
import org.openstreetmap.josm.gui.tagging.presets.*;
import org.openstreetmap.josm.tools.Geometry;

/**
 * Explicit editor commands only. Never downloads, invokes upload, or guesses an OSM association.
 */
final class MappingEdits implements UploadHook {
  private record Evidence(
      OsmPrimitive primitive,
      Map<String, String> tags,
      org.openstreetmap.josm.data.coor.LatLon location,
      boolean overture) {}

  private static final Map<OsmPrimitive, Set<String>> LOCAL =
      Collections.synchronizedMap(new WeakHashMap<>());

  private static void repaintMap() {
    if (org.openstreetmap.josm.gui.MainApplication.getMap() != null)
      org.openstreetmap.josm.gui.MainApplication.getMap().mapView.repaint();
  }

  private static final class Association extends Command {
    private final OsmPrimitive primitive;
    private final String fid;
    private Set<String> previous;

    Association(DataSet data, OsmPrimitive primitive, String fid) {
      super(data);
      this.primitive = primitive;
      this.fid = fid;
    }

    @Override
    public boolean executeCommand() {
      previous = LOCAL.get(primitive);
      Set<String> next = new HashSet<>(previous == null ? Set.of() : previous);
      next.add(fid);
      LOCAL.put(primitive, Set.copyOf(next));
      repaintMap();
      return true;
    }

    @Override
    public void undoCommand() {
      if (previous == null) LOCAL.remove(primitive);
      else LOCAL.put(primitive, previous);
      repaintMap();
    }

    @Override
    public void fillModifiedData(
        Collection<OsmPrimitive> modified,
        Collection<OsmPrimitive> deleted,
        Collection<OsmPrimitive> added) {}

    @Override
    public Collection<? extends OsmPrimitive> getParticipatingPrimitives() {
      return List.of(primitive);
    }

    @Override
    public String getDescriptionText() {
      return tr("Add to map");
    }
  }

  private final List<Evidence> evidence = new java.util.concurrent.CopyOnWriteArrayList<>();
  private volatile boolean usedFotoshi, usedOverture;

  static boolean editable(DataSet data) {
    return data != null && !data.isLocked();
  }

  static OsmPrimitive target(Place place, DataSet data) {
    if (place == null || !editable(data)) return null;
    OsmPrimitive result = null;
    if (!place.osmId().isBlank())
      result = data.getPrimitiveById(SimplePrimitiveId.fromString(place.osmId()));
    else result = mappedSuggestions(data).get(place.fid());
    return result != null && result.isUsable() ? result : null;
  }

  /** One pass per map frame, rather than scanning all OSM primitives for every marker. */
  static Map<String, OsmPrimitive> mappedSuggestions(DataSet data) {
    if (data == null) return Map.of();
    Map<String, OsmPrimitive> result = new HashMap<>();
    Set<String> ambiguous = new HashSet<>();
    for (OsmPrimitive primitive : data.allPrimitives()) {
      if (!primitive.isUsable()) continue;
      Set<String> fids = new HashSet<>(LOCAL.getOrDefault(primitive, Set.of()));
      for (String key : List.of("ref:fotoshi", "fotoshi:feature", "fotoshi:place"))
        for (String fid : Optional.ofNullable(primitive.get(key)).orElse("").split(";"))
          if (!fid.isBlank()) fids.add(fid.trim());
      for (String fid : fids) if (result.putIfAbsent(fid, primitive) != null) ambiguous.add(fid);
    }
    ambiguous.forEach(result::remove);
    return result;
  }

  static boolean hasId(OsmPrimitive target, String key, String id) {
    return target != null
        && Arrays.stream(Optional.ofNullable(target.get(key)).orElse("").split(";"))
            .map(String::trim)
            .anyMatch(id::equals);
  }

  static int referenceCount(String value) {
    return value == null
        ? 0
        : (int)
            Arrays.stream(value.split(";"))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .distinct()
                .count();
  }

  static String appended(String previous, String id) {
    if (previous == null || previous.isBlank()) return id;
    if (Arrays.stream(previous.split(";")).map(String::trim).anyMatch(id::equals)) return previous;
    return previous + ";" + id;
  }

  static Map<String, String> candidate(Place place, Photo photo) {
    Map<String, String> suggestions =
        new TreeMap<>(place.overture().suggestions(place.overtureId()));
    if (place.tags().keySet().stream()
        .anyMatch(
            k ->
                k.equals("brand")
                    || k.equals("brand:wikidata")
                    || k.equals("nobrand")
                    || k.startsWith("not:brand"))) {
      suggestions.remove("brand");
      suggestions.remove("brand:wikidata");
    }
    suggestions.putAll(place.tags());
    if (!place.name().isBlank() && !place.suggestions().nameSource().equals("inferred_ocr"))
      suggestions.putIfAbsent("name", place.name());
    // Record only a photo the user is actually viewing, not an unreviewed page of images.
    if (photo != null) suggestions.put("fotoshi", photo.id());
    suggestions.put("ref:fotoshi", place.fid());
    return Collections.unmodifiableMap(suggestions);
  }

  /** Presentation-only groups; candidate values and edit semantics remain unchanged. */
  static List<Map<String, String>> reviewGroups(Place place, Photo photo) {
    Map<Integer, Map<String, String>> groups = new TreeMap<>();
    candidate(place, photo)
        .forEach(
            (key, value) -> {
              int group;
              if (place.definingTags().containsKey(key)) group = 0;
              else if (key.equals("name") || key.startsWith("name:")) group = 1;
              else if (key.equals("brand") || key.startsWith("brand:")) group = 2;
              else if (key.startsWith("addr:")) group = 3;
              else if (key.startsWith("contact:")
                  || Set.of("phone", "email", "website").contains(key)) group = 4;
              else if (key.startsWith("ref:")
                  || key.startsWith("fotoshi:")
                  || key.startsWith("image:")) group = 6;
              else group = 5;
              groups.computeIfAbsent(group, ignored -> new TreeMap<>()).put(key, value);
            });
    return List.copyOf(groups.values());
  }

  private static final double NEARBY_METRES = 30;

  static List<OsmPrimitive> nearby(Place place, DataSet data) {
    return nearby(place, data, place.tags());
  }

  static List<OsmPrimitive> nearby(Place place, DataSet data, Map<String, String> tags) {
    var location = place.location();
    var point = new Node(location);
    double latitudeRadius = NEARBY_METRES / 110_000;
    double north = Math.min(90, location.lat() + latitudeRadius);
    double south = Math.max(-90, location.lat() - latitudeRadius);
    double longitudeRadius =
        latitudeRadius / Math.cos(Math.toRadians(Math.max(Math.abs(north), Math.abs(south))));
    double west = location.lon() - longitudeRadius;
    double east = location.lon() + longitudeRadius;
    Set<OsmPrimitive> candidates = new LinkedHashSet<>();
    candidates.addAll(
        data.searchPrimitives(new BBox(Math.max(-180, west), south, Math.min(180, east), north)));
    if (west < -180)
      candidates.addAll(
          data.searchPrimitives(new BBox(Math.min(180, west + 360), south, 180, north)));
    if (east > 180)
      candidates.addAll(
          data.searchPrimitives(new BBox(-180, south, Math.max(-180, east - 360), north)));
    Map<OsmPrimitive, Double> distances = new LinkedHashMap<>();
    for (OsmPrimitive object : candidates) {
      if (!object.isUsable()
          || data.isSelected(object)
          || !object.hasKeys()
          || !supports(tags, TaggingPresetType.forPrimitive(object))) continue;
      double distance = geometryDistance(point, object);
      if (distance <= NEARBY_METRES) distances.put(object, distance);
    }
    return distances.entrySet().stream()
        .sorted(Map.Entry.comparingByValue())
        .map(Map.Entry::getKey)
        .toList();
  }

  private static double geometryDistance(Node point, OsmPrimitive object) {
    if (object instanceof Node node) return point.getCoor().greatCircleDistance(node);
    if (object instanceof Way way) {
      if (way.isArea()
          && !way.hasIncompleteNodes()
          && org.openstreetmap.josm.gui.mappaint.ElemStyles.hasAreaElemStyle(way, false)
          && Geometry.nodeInsidePolygon(point, way.getNodes())) return 0;
      return distanceToWay(point, way);
    }
    if (object instanceof Relation relation) {
      if (relation.isMultipolygon()
          && !relation.hasIncompleteMembers()
          && Geometry.isNodeInsideMultiPolygon(point, relation, Way::isUsable)) return 0;
      return relation.getMemberPrimitives().stream()
          .filter(OsmPrimitive::isUsable)
          .filter(member -> !(member instanceof Relation))
          .mapToDouble(
              member ->
                  member instanceof Way way
                      ? distanceToWay(point, way)
                      : point.getCoor().greatCircleDistance((Node) member))
          .min()
          .orElse(Double.POSITIVE_INFINITY);
    }
    return Double.POSITIVE_INFINITY;
  }

  private static double distanceToWay(Node point, Way way) {
    if (way.hasIncompleteNodes()) return Double.POSITIVE_INFINITY;
    var projection = ProjectionRegistry.getProjection();
    var center = point.getEastNorth();
    double distance = Double.POSITIVE_INFINITY;
    for (int i = 1; i < way.getNodesCount(); i++) {
      var closest =
          Geometry.closestPointToSegment(
              way.getNode(i - 1).getEastNorth(), way.getNode(i).getEastNorth(), center);
      distance =
          Math.min(
              distance, point.getCoor().greatCircleDistance(projection.eastNorth2latlon(closest)));
    }
    return distance;
  }

  static boolean supports(Place place, OsmPrimitive primitive) {
    return supports(place, TaggingPresetType.forPrimitive(primitive));
  }

  static boolean supports(Place place, TaggingPresetType type) {
    return supports(place.tags(), type);
  }

  static boolean supports(Map<String, String> tags, TaggingPresetType type) {
    if ("plant".equals(tags.get("natural"))) return type == TaggingPresetType.NODE;
    var presets = TaggingPresets.getMatchingPresets(null, tags, false);
    return presets.isEmpty() || presets.stream().anyMatch(p -> p.typeMatches(Set.of(type)));
  }

  void attach(Place place, Photo photo, DataSet data, String key) {
    OsmPrimitive target = target(place, data);
    attach(place, photo, data, key, target, target == null ? null : target.get(key), false);
  }

  void attach(
      Place place,
      Photo photo,
      DataSet data,
      String key,
      OsmPrimitive expectedTarget,
      String expectedValue,
      boolean replace) {
    OsmPrimitive target = target(place, data);
    if (target == null)
      throw new IllegalArgumentException(
          tr("Load the linked OSM object into an editable data layer first."));
    if (target != expectedTarget || !Objects.equals(target.get(key), expectedValue))
      throw new IllegalArgumentException(
          tr("The OSM reference changed. Review it again before editing."));
    String id =
        key.equals("fotoshi") && photo != null
            ? photo.id()
            : key.equals("ref:fotoshi") ? place.fid() : "";
    if (id.isBlank() || hasId(target, key, id)) return;
    if (key.equals("fotoshi") && photoConflict(target, id))
      throw new IllegalArgumentException(photoConflictMessage());
    apply(
        target,
        Map.of(key, key.equals("fotoshi") ? id : replace ? id : appended(target.get(key), id)),
        false);
  }

  static boolean canSetSurveyDate(Photo photo, String previous) {
    if (photo == null || photo.surveyDate().isEmpty()) return false;
    if (previous == null || previous.isBlank()) return true;
    try {
      java.time.LocalDate last =
          switch (previous.length()) {
            case 4 -> java.time.Year.parse(previous).atMonth(12).atEndOfMonth();
            case 7 -> java.time.YearMonth.parse(previous).atEndOfMonth();
            default -> java.time.LocalDate.parse(previous);
          };
      return last.isBefore(java.time.LocalDate.parse(photo.surveyDate()));
    } catch (java.time.DateTimeException invalid) {
      // Unrecognized existing dates should be resolved manually in the Tags panel.
      return false;
    }
  }

  void setSurveyDate(
      Place place, Photo photo, DataSet data, OsmPrimitive expectedTarget, String expectedValue) {
    OsmPrimitive target = target(place, data);
    if (target == null
        || target != expectedTarget
        || !Objects.equals(target.get("survey:date"), expectedValue))
      throw new IllegalArgumentException(
          tr("The OSM reference changed. Review it again before editing."));
    if (canSetSurveyDate(photo, expectedValue))
      apply(target, Map.of("survey:date", photo.surveyDate()), false);
  }

  static boolean photoConflict(OsmPrimitive target, String id) {
    return target.hasKey("fotoshi") && !hasId(target, "fotoshi", id);
  }

  static String photoConflictMessage() {
    return tr(
        "This object already has a Fotoshi photo tag. Please manually choose whether to overwrite"
            + " or expand it in the JOSM Tags panel.");
  }

  void apply(OsmPrimitive target, Map<String, String> values, boolean overture) {
    if (!editable(target.getDataSet()) || !target.isUsable())
      throw new IllegalArgumentException(tr("The OSM object is no longer editable."));
    if (values.containsKey("fotoshi")
        && target.hasKey("fotoshi")
        && !Objects.equals(values.get("fotoshi"), target.get("fotoshi")))
      throw new IllegalArgumentException(photoConflictMessage());
    Map<String, String> changed = new TreeMap<>();
    values.forEach(
        (key, value) -> {
          if (!Objects.equals(value, target.get(key))) changed.put(key, value);
        });
    if (changed.isEmpty()) return;
    validateTags(changed);
    UndoRedoHandler.getInstance().add(new ChangePropertyCommand(List.of(target), changed));
    evidence.add(new Evidence(target, Map.copyOf(changed), null, overture));
  }

  Node create(Place place, Photo photo, DataSet data) {
    return create(place, photo, data, candidate(place, photo));
  }

  static void validateTags(Map<String, String> tags) {
    if (tags.entrySet().stream()
        .anyMatch(e -> e.getKey().length() > 255 || e.getValue().length() > 255))
      throw new IllegalArgumentException(tr("An OSM tag would exceed 255 characters."));
    if (tags.entrySet().stream()
        .anyMatch(
            e ->
                e.getKey().isBlank()
                    || e.getValue().isBlank()
                    || e.getKey().chars().anyMatch(Character::isISOControl)
                    || e.getValue().chars().anyMatch(Character::isISOControl)))
      throw new IllegalArgumentException(
          tr("Tag keys and values must be non-empty and contain no control characters."));
  }

  Node create(Place place, Photo photo, DataSet data, Map<String, String> reviewed) {
    if (!editable(data) || !place.osmId().isBlank() || target(place, data) != null)
      throw new IllegalArgumentException(
          tr("This place already has an OSM object, or the layer is not editable."));
    Node node = new Node(place.location());
    if (!supports(reviewed, TaggingPresetType.NODE))
      throw new IllegalArgumentException(
          tr(
              "This preset needs a line or area. Draw and select that object, then add the place to"
                  + " it."));
    Map<String, String> tags = Map.copyOf(reviewed);
    validateTags(tags);
    if (tags.isEmpty()) throw new IllegalArgumentException(tr("Select at least one tag."));
    node.setKeys(tags);
    UndoRedoHandler.getInstance()
        .add(
            new SequenceCommand(
                tr("Add to map"),
                List.of(new AddCommand(data, node), new Association(data, node, place.fid()))));
    evidence.add(new Evidence(node, tags, place.location(), !place.overtureId().isBlank()));
    data.setSelected(node);
    return node;
  }

  void addToExisting(
      Place place, DataSet data, OsmPrimitive primitive, Map<String, String> reviewed) {
    if (!editable(data)
        || primitive.getDataSet() != data
        || !primitive.isUsable()
        || target(place, data) != null)
      throw new IllegalArgumentException(tr("The OSM object is no longer editable."));
    Map<String, String> tags = new TreeMap<>(reviewed);
    if (tags.containsKey("fotoshi") && primitive.hasKey("fotoshi")) {
      if (photoConflict(primitive, tags.get("fotoshi")))
        throw new IllegalArgumentException(photoConflictMessage());
      tags.put("fotoshi", primitive.get("fotoshi"));
    }
    for (String key : List.of("ref:fotoshi"))
      if (tags.containsKey(key)) tags.put(key, appended(primitive.get(key), tags.get(key)));
    validateTags(tags);
    if (tags.isEmpty()) throw new IllegalArgumentException(tr("Select at least one tag."));
    UndoRedoHandler.getInstance()
        .add(
            new SequenceCommand(
                tr("Add to map"),
                List.of(
                    new ChangePropertyCommand(List.of(primitive), tags),
                    new Association(data, primitive, place.fid()))));
    evidence.add(new Evidence(primitive, Map.copyOf(tags), null, !place.overtureId().isBlank()));
    data.setSelected(primitive);
  }

  @Override
  public boolean checkUpload(APIDataSet upload) {
    usedFotoshi = false;
    usedOverture = false;
    Set<OsmPrimitive> live = new HashSet<>(upload.getPrimitives());
    for (Evidence item : evidence)
      if (live.contains(item.primitive()) && !item.primitive().isDeleted()) {
        boolean remains =
            item.tags().entrySet().stream()
                    .anyMatch(e -> Objects.equals(item.primitive().get(e.getKey()), e.getValue()))
                || item.location() != null
                    && item.primitive() instanceof Node node
                    && item.location().equals(node.getCoor());
        if (remains) {
          usedFotoshi = true;
          usedOverture |= item.overture();
        }
      }
    return true;
  }

  @Override
  public void modifyChangesetTags(Map<String, String> tags) {
    if (usedFotoshi) tags.put("source", appended(tags.get("source"), "Fotoshi"));
    if (usedOverture) tags.put("source", appended(tags.get("source"), "Overture Maps"));
  }
}
