// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import jakarta.json.Json;
import java.util.*;
import org.openstreetmap.josm.data.APIDataSet;
import org.openstreetmap.josm.data.Preferences;
import org.openstreetmap.josm.data.UndoRedoHandler;
import org.openstreetmap.josm.data.coor.LatLon;
import org.openstreetmap.josm.data.osm.*;
import org.openstreetmap.josm.data.preferences.JosmBaseDirectories;
import org.openstreetmap.josm.spi.preferences.Config;

public final class MappingEditsTest {
  private MappingEditsTest() {}

  public static void main(String[] args) throws Exception {
    Config.setPreferencesInstance(new Preferences());
    Config.setBaseDirectoriesProvider(JosmBaseDirectories.getInstance());
    org.openstreetmap.josm.data.projection.ProjectionRegistry.setProjection(
        org.openstreetmap.josm.data.projection.Projections.getProjectionByCode("EPSG:3857"));
    var treeBuilder =
        Json.createObjectBuilder()
            .add("fid", "unnamed-tree")
            .add("loc", Json.createArrayBuilder().add(8.54263948).add(47.05247013))
            .add("category", "Tree")
            .addNull("name")
            .add(
                "tags",
                Json.createObjectBuilder()
                    .add("primary", Json.createObjectBuilder().add("natural", "tree")));
    var treeJson = treeBuilder.build();
    Place unnamedTree = Place.parse(treeJson);
    check(
        unnamedTree.name().isEmpty()
            && !MappingEdits.candidate(unnamedTree, null).containsKey("name"),
        "Unnamed tree must never acquire its category as name");
    checkNearbyGeometry(unnamedTree);
    Place namedTree = Place.parse(Json.createObjectBuilder(treeJson).add("name", "Tree").build());
    check(
        "Tree".equals(MappingEdits.candidate(namedTree, null).get("name")),
        "An explicit name equal to the category is preserved");
    String id = "12345678-1234-1234-1234-123456789abc";
    var json =
        Json.createObjectBuilder()
            .add("fid", "test")
            .add("loc", Json.createArrayBuilder().add(8).add(47))
            .add("overture_id", id)
            .add("category", "Mail Drop Box")
            .add("name", "Named post box")
            .add(
                "tags",
                Json.createObjectBuilder()
                    .add("primary", Json.createObjectBuilder().add("amenity", "post_box"))
                    .add(
                        "secondary",
                        Json.createObjectBuilder()
                            .add("post_box:type", "pillar")
                            .add("amenity", "wrong")))
            .add(
                "overture",
                Json.createObjectBuilder()
                    .add("overture_id", id)
                    .add("mapping_version", 1)
                    .add(
                        "tags",
                        Json.createObjectBuilder()
                            .add("phone", "+41 12")
                            .add("brand:wikidata", "Q42")
                            .add("addr:street", "must not copy")
                            .add("name", "must not copy")
                            .add("brand", "bad;pair"))
                    .add("address_text", Json.createArrayBuilder().add("Main Street 5")))
            .build();
    Place place = Place.parse(json);
    check(
        place.tags().equals(Map.of("amenity", "post_box", "post_box:type", "pillar")),
        "All preset tags; primary wins");
    check(
        !place.presetLabel().contains("post_box:type")
            && place.presetLabel().contains("amenity=post_box"),
        "Display only preset-defining primary tags");
    check(
        place.overture().tags().equals(Map.of("phone", "+41 12", "brand:wikidata", "Q42")),
        "iD allowlist and brand validation");
    check(
        place.overture().addresses().equals(List.of("Main Street 5")),
        "Address reference retained");
    var wrong =
        Json.createObjectBuilder(json)
            .add(
                "overture",
                Json.createObjectBuilder(json.getJsonObject("overture"))
                    .add("overture_id", "wrong"))
            .build();
    check(!Place.parse(wrong).overture().available(), "Reject wrong provider identity");
    var version =
        Json.createObjectBuilder(json)
            .add(
                "overture",
                Json.createObjectBuilder(json.getJsonObject("overture")).add("mapping_version", 2))
            .build();
    check(Place.parse(version).overture().tags().isEmpty(), "Reject unknown mapping version");
    var church =
        Json.createObjectBuilder(json)
            .add("category", "Church")
            .add(
                "tags",
                Json.createObjectBuilder()
                    .add(
                        "primary",
                        Json.createObjectBuilder()
                            .add("amenity", "place_of_worship")
                            .add("religion", "christian"))
                    .add(
                        "secondary",
                        Json.createObjectBuilder()
                            .add("addr:city", "Goldau")
                            .add("wikidata", "Q29881473")
                            .add("name:en", "Sacred Heart Church")
                            .add("building", "church")))
            .build();
    check(
        Place.parse(church)
            .presetLabel()
            .equals("Church  amenity=place_of_worship  religion=christian"),
        "Church displays preset identity without addresses, names or Wikidata");
    check(
        Place.parse(church).tags().containsKey("addr:city"),
        "Display filtering retains full underlying data");
    Place grouped =
        Place.parse(
            Json.createObjectBuilder(json)
                .add("category", "Social Welfare Center")
                .add(
                    "tags",
                    Json.createObjectBuilder()
                        .add(
                            "primary",
                            Json.createObjectBuilder()
                                .add("amenity", "social_facility")
                                .add("social_facility", "welfare"))
                        .add(
                            "secondary",
                            Json.createObjectBuilder()
                                .add("name", "Welfare centre")
                                .add("addr:city", "Goldau")))
                .build());
    var review = MappingEdits.reviewGroups(grouped, null);
    check(
        review
            .getFirst()
            .equals(Map.of("amenity", "social_facility", "social_facility", "welfare")),
        "All preset-defining tags stay together at the top");
    check(
        review.get(1).containsKey("name")
            && review.stream()
                .anyMatch(group -> group.containsKey("addr:city") && !group.containsKey("name")),
        "Names and addresses have separate logical groups");
    check(
        review.getLast().containsKey("ref:gers") && review.getLast().containsKey("ref:fotoshi"),
        "References grouped last");
    Map<String, String> flattened = new TreeMap<>();
    review.forEach(flattened::putAll);
    check(
        flattened.equals(MappingEdits.candidate(grouped, null)),
        "Grouping preserves every candidate key and value");
    DataSet data = new DataSet();
    Node existing = new Node(123, 1);
    existing.setCoor(new LatLon(47, 8));
    existing.put("name", "Existing name");
    existing.put("fotoshi", "older; other");
    data.addPrimitive(existing);
    Photo photo =
        new Photo(
            "photo123",
            "mapper",
            "2026-01-01",
            "day",
            "CC-BY-4.0",
            "https://cdn.fotoshi.com/images/photo123.jpeg",
            "https://cdn.fotoshi.com/thumbnails/photo123.jpeg",
            "https://fotoshi.com/photo/photo123",
            new LatLon(47, 8));
    Place osm =
        new Place(
            "test",
            place.location(),
            "n123",
            id,
            "Test",
            "Mail Drop Box",
            1,
            Place.Source.OSM,
            List.of(photo),
            place.tags(),
            place.overture());
    MappingEdits edits = new MappingEdits();
    check("2026-01-01".equals(photo.surveyDate()), "Exact capture day");
    check(MappingEdits.canSetSurveyDate(photo, null), "Missing survey date is addable");
    check(MappingEdits.canSetSurveyDate(photo, "2025-12"), "Earlier month is replaceable");
    for (String old : List.of("2026-01-01", "2026-01-02", "2026", "2026-01", "unparseable"))
      check(
          !MappingEdits.canSetSurveyDate(photo, old),
          "Equal, newer or uncertain survey date protected");
    edits.setSurveyDate(osm, photo, data, existing, null);
    check(
        "2026-01-01".equals(existing.get("survey:date")),
        "Survey date applied to linked OSM object");
    UndoRedoHandler.getInstance().undo();
    check(!existing.hasKey("survey:date"), "Survey date Undo restores missing tag");
    existing.put("survey:date", "2025-12-31");
    edits.setSurveyDate(osm, photo, data, existing, "2025-12-31");
    check("2026-01-01".equals(existing.get("survey:date")), "Older survey date replaced");
    UndoRedoHandler.getInstance().undo();
    check("2025-12-31".equals(existing.get("survey:date")), "Undo restores older date");
    existing.remove("survey:date");
    var surveyTable = new TagReviewTable(List.of(Map.of("amenity", "cafe")));
    surveyTable.surveyDate(photo.surveyDate());
    check(!surveyTable.values().containsKey("survey:date"), "Survey date unchecked by default");
    surveyTable.setValueAt(true, 1, 0);
    check("2026-01-01".equals(surveyTable.values().get("survey:date")), "Survey date opt-in");
    for (String precision : List.of("month", "year", "unknown")) {
      Photo coarse =
          new Photo("coarse", "tester", "2026-01-01", precision, "", "", "", "", null, null);
      check(coarse.surveyDate().isEmpty(), "Coarse date not offered");
    }
    Photo invalidDate =
        new Photo("invalid", "tester", "2026-02-30", "day", "", "", "", "", null, null);
    check(invalidDate.surveyDate().isEmpty(), "Invalid date not offered");
    Place flowerbed =
        new Place(
            "plant-regression",
            place.location(),
            "",
            "",
            "Desert marigold",
            "Flowerbed",
            1,
            Place.Source.FOTOSHI,
            List.of(),
            Map.of("landuse", "flowerbed"));
    var corrected = new TagReviewTable(MappingEdits.reviewGroups(flowerbed, photo));
    for (int i = 0; i < corrected.getRowCount(); i++) {
      if ("landuse".equals(corrected.getValueAt(i, 1))) corrected.setValueAt(false, i, 0);
    }
    corrected.addTag();
    int newRow = corrected.getRowCount() - 1;
    corrected.setValueAt("natural", newRow, 1);
    corrected.setValueAt("plant", newRow, 2);
    var plantTags = corrected.values();
    check(!plantTags.containsKey("landuse"), "Unchecked flowerbed excluded");
    check(
        MappingEdits.supports(
            plantTags, org.openstreetmap.josm.gui.tagging.presets.TaggingPresetType.NODE),
        "Corrected geometry supports point");
    check(
        !MappingEdits.supports(
            plantTags, org.openstreetmap.josm.gui.tagging.presets.TaggingPresetType.CLOSEDWAY),
        "Corrected geometry excludes area");
    Node plant = edits.create(flowerbed, photo, data, plantTags);
    check(
        "plant".equals(plant.get("natural")) && !plant.hasKey("landuse"),
        "The correction creates a plant node");
    check("older; other".equals(existing.get("fotoshi")), "Existing photo tag preserved");
    UndoRedoHandler.getInstance().undo();
    check(!data.containsNode(plant), "Plant creation undoable");
    check(MappingEdits.target(osm, data) == existing, "Typed linked object only");
    check(MappingEdits.target(osm, new DataSet()) == null, "Never edit different layer");
    check(
        PhotoEvidence.matches(osm, existing)
            && !PhotoEvidence.matches(place, existing)
            && !PhotoEvidence.matches(osm, new Way(123, 1))
            && !PhotoEvidence.matches(osm, new Node(124, 1)),
        "Photo evidence comparison requires the same linked type and ID");
    var shelterEvidence = new PhotoEvidence.Observation("shelter", "visible");
    check(!shelterEvidence.agrees(existing.get("shelter")), "Missing shelter needs review");
    edits.apply(existing, Map.of("shelter", "yes"), false);
    check(shelterEvidence.agrees(existing.get("shelter")), "Live edit suppresses shelter prompt");
    UndoRedoHandler.getInstance().undo();
    check(!shelterEvidence.agrees(existing.get("shelter")), "Undo restores shelter prompt");
    UndoRedoHandler.getInstance().redo();
    check(shelterEvidence.agrees(existing.get("shelter")), "Redo suppresses shelter prompt");
    UndoRedoHandler.getInstance().undo();
    try {
      edits.attach(osm, photo, data, "fotoshi");
      throw new AssertionError("Existing photo reference changed automatically");
    } catch (IllegalArgumentException expected) {
      check(
          existing.get("fotoshi").equals("older; other"),
          "Conflict preserves exact original value");
    }
    existing.remove("fotoshi");
    edits.attach(osm, photo, data, "fotoshi");
    check(existing.get("fotoshi").equals("photo123"), "Canonical photo key receives ID");
    int count = UndoRedoHandler.getInstance().getUndoCommands().size();
    edits.attach(osm, photo, data, "fotoshi");
    check(
        UndoRedoHandler.getInstance().getUndoCommands().size() == count,
        "No duplicate tag or undo command");
    UndoRedoHandler.getInstance().undo();
    check(!existing.hasKey("fotoshi"), "Native Undo restores missing photo tag");
    edits.apply(existing, Map.of("phone", "+41 12"), true);
    var source = new HashMap<String, String>();
    source.put("source", "survey");
    edits.checkUpload(new APIDataSet(data));
    edits.modifyChangesetTags(source);
    check(
        source.get("source").equals("survey;Fotoshi;Overture Maps"),
        "Explicit edits carry source attribution");
    UndoRedoHandler.getInstance().undo();
    source.clear();
    edits.checkUpload(new APIDataSet(data));
    edits.modifyChangesetTags(source);
    check(source.isEmpty(), "Undone suggestions do not attribute later uploads");
    edits.attach(osm, photo, data, "ref:fotoshi");
    check(existing.get("ref:fotoshi").equals("test"), "Place ID independent of photo ID");
    check(MappingEdits.target(place, data) == existing, "Explicit local link used");
    UndoRedoHandler.getInstance().undo();
    check(MappingEdits.target(place, data) == null, "Undo invalidates local association");
    existing.put("fotoshi:feature", "legacy-feature-fid");
    check(
        MappingEdits.mappedSuggestions(data).get("legacy-feature-fid") == existing,
        "Previous feature key remains readable");
    existing.remove("fotoshi:feature");
    existing.put("fotoshi:place", "legacy-fid");
    check(
        MappingEdits.mappedSuggestions(data).get("legacy-fid") == existing,
        "Legacy feature references remain readable");
    existing.remove("fotoshi:place");
    check(MappingEdits.referenceCount("a;b;;a; c ") == 3, "Count actual distinct references");
    existing.put("fotoshi", "old-a;old-b");
    for (boolean replace : List.of(false, true)) {
      try {
        edits.attach(osm, photo, data, "fotoshi", existing, "old-a;old-b", replace);
        throw new AssertionError("Photo overwrite/list action accepted");
      } catch (IllegalArgumentException expected) {
        check(
            existing.get("fotoshi").equals("old-a;old-b"), "Both choices preserve existing photos");
      }
    }
    try {
      edits.attach(osm, photo, data, "fotoshi", existing, "stale", true);
      throw new AssertionError("Stale overwrite accepted");
    } catch (IllegalArgumentException expected) {
      check(
          existing.get("fotoshi").equals("old-a;old-b"),
          "Stale decision leaves current tags intact");
    }
    Node created = edits.create(place, photo, data);
    check(
        created.get("amenity").equals("post_box")
            && created.get("post_box:type").equals("pillar")
            && created.get("fotoshi").equals(photo.id()),
        "Created point has full preset and viewed photo");
    check(
        created.get("ref:gers").equals(id) && !created.hasKey("addr:street"),
        "Only allowed Overture suggestions applied");
    check(MappingEdits.target(place, data) == created, "New point association");
    UndoRedoHandler.getInstance().undo();
    check(
        MappingEdits.target(place, data) == null && !data.containsNode(created),
        "Undo creation removes object");
    Node reviewed =
        edits.create(place, photo, data, Map.of("amenity", "post_box", "name", "Edited name"));
    check(
        reviewed.get("name").equals("Edited name")
            && !reviewed.hasKey("ref:fotoshi")
            && !reviewed.hasKey("fotoshi")
            && !reviewed.hasKey("ref:gers"),
        "Edited tags and unchecked references are honored exactly");
    check(
        MappingEdits.target(place, data) == reviewed,
        "Local association works without reference tags");
    UndoRedoHandler.getInstance().undo();
    check(
        MappingEdits.target(place, data) == null,
        "Undo restores suggestion without reference tags");
    UndoRedoHandler.getInstance().redo();
    check(MappingEdits.target(place, data) == reviewed, "Redo hides suggestion again");
    UndoRedoHandler.getInstance().undo();
    Map<String, String> originalExisting = Map.copyOf(existing.getKeys());
    try {
      edits.addToExisting(
          place, data, existing, Map.of("fotoshi", photo.id(), "name", "Unaccepted"));
      throw new AssertionError("Add-to-map overwrote existing photo reference");
    } catch (IllegalArgumentException expected) {
      check(
          existing.getKeys().equals(originalExisting),
          "Photo conflict prevents every part of edit");
    }

    edits.addToExisting(place, data, existing, Map.of("name", "Reviewed existing"));
    check(
        MappingEdits.target(place, data) == existing
            && existing.get("name").equals("Reviewed existing"),
        "Reviewed existing object explicitly associates even without reference tag");
    UndoRedoHandler.getInstance().undo();
    check(
        MappingEdits.target(place, data) == null && existing.getKeys().equals(originalExisting),
        "Undo restores existing object and suggestion together");
    Place ugp =
        new Place(
            "ugp-test",
            place.location(),
            "",
            "",
            "Bench",
            "Bench",
            1,
            Place.Source.FOTOSHI,
            List.of(),
            Map.of("amenity", "bench"));
    Node ugpNode = edits.create(ugp, null, data, Map.of("amenity", "bench"));
    check(
        MappingEdits.target(ugp, data) == ugpNode,
        "Fotoshi contributor place uses same mapping flow");
    UndoRedoHandler.getInstance().undo();
    check(MappingEdits.target(ugp, data) == null, "UGP Undo restores suggestion");
    javax.swing.SwingUtilities.invokeAndWait(
        () -> {
          TagReviewTable table = new TagReviewTable(MappingEdits.reviewGroups(place, photo));
          int nameRow = -1;
          for (int row = 0; row < table.getRowCount(); row++) {
            String key = String.valueOf(table.getValueAt(row, 1));
            check(Boolean.TRUE.equals(table.getValueAt(row, 0)), "All tag rows default checked");
            if (key.equals("name")) nameRow = row;
            if (key.equals("ref:gers")) table.setValueAt(false, row, 0);
          }
          table.setValueAt("Edited table name", nameRow, 2);
          var selected = table.values();
          check(
              selected.get("name").equals("Edited table name") && !selected.containsKey("ref:gers"),
              "Table returns only checked rows with edits");
          table.setValueAt("", nameRow, 2);
          try {
            table.values();
            throw new AssertionError("Blank row accepted");
          } catch (IllegalArgumentException expected) {
          }
          table.setValueAt("fixed", nameRow, 2);
          table.setValueAt("amenity", nameRow, 1);
          try {
            table.values();
            throw new AssertionError("Duplicate key accepted");
          } catch (IllegalArgumentException expected) {
          }
        });
    java.util.List<String> requests = new ArrayList<>();
    byte[] body =
        Json.createObjectBuilder()
            .add("version", "osm_overlay_v1")
            .add("place", json)
            .add("pagination", Json.createObjectBuilder().addNull("next_cursor"))
            .build()
            .toString()
            .getBytes(java.nio.charset.StandardCharsets.UTF_8);
    GalleryLoader loader =
        new GalleryLoader(
            url -> {
              requests.add(url);
              if (url.contains("include=")) throw new Network.HttpFailure(400, "unsupported");
              return body;
            });
    loader.load(place, "");
    loader.load(place, "page2");
    check(
        requests.size() == 5
            && requests.get(0).endsWith("?include=overture_tags,suggested_tags,photo_evidence")
            && requests.get(1).endsWith("?include=overture_tags,suggested_tags")
            && requests.get(2).endsWith("?include=overture_tags")
            && requests.get(3).endsWith("/test")
            && requests.get(4).endsWith("?cursor=page2"),
        "Negotiate once; old server retains pagination without repeated probes");
    requests.clear();
    GalleryLoader limited =
        new GalleryLoader(
            url -> {
              requests.add(url);
              throw new Network.HttpFailure(429, "quota");
            });
    try {
      limited.load(place, "");
      throw new AssertionError("429 swallowed");
    } catch (Network.HttpFailure expected) {
      check(expected.status == 429 && requests.size() == 1, "No retry after rate limit");
    }
    requests.clear();
    GalleryLoader extras =
        new GalleryLoader(
            url -> {
              requests.add(url);
              return body;
            });
    check(
        extras.load(place, "abc").place().overture().available()
            && requests
                .getFirst()
                .endsWith("?cursor=abc&include=overture_tags,suggested_tags,photo_evidence"),
        "Provider attributes and page cursor coexist");
    System.out.println(
        "MAPPING_EDITS_TEST_PASS: full preset, source identity/allowlist, exact association,"
            + " preserved IDs, creation, Undo and upload attribution");
  }

  private static void checkNearbyGeometry(Place place) {
    LatLon origin = place.location();
    DataSet data = new DataSet();
    Node a = new Node(new LatLon(origin.lat() + 0.0001, origin.lon() - 0.001));
    Node b = new Node(new LatLon(origin.lat() + 0.0001, origin.lon() + 0.005));
    Node c = new Node(new LatLon(origin.lat() + 0.005, origin.lon() + 0.005));
    Node d = new Node(new LatLon(origin.lat() + 0.005, origin.lon() - 0.001));
    for (Node node : List.of(a, b, c, d)) data.addPrimitive(node);
    Way building = new Way();
    building.setNodes(List.of(a, b, c, d, a));
    building.put("building", "yes");
    data.addPrimitive(building);
    Way path = new Way();
    path.setNodes(List.of(a, b));
    path.put("highway", "path");
    data.addPrimitive(path);
    Way distant = new Way();
    distant.setNodes(List.of(c, d));
    distant.put("highway", "path");
    data.addPrimitive(distant);
    var candidates = MappingEdits.nearby(place, data);
    check(
        candidates.containsAll(List.of(building, path)) && !candidates.contains(distant),
        "Nearby uses segments and area edges even when bounding-box centers are distant");
  }

  private static void check(boolean value, String message) {
    if (!value) throw new AssertionError(message);
  }
}
