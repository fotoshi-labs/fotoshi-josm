// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import jakarta.json.*;
import java.util.*;
import javax.swing.*;
import org.openstreetmap.josm.data.coor.LatLon;
import org.openstreetmap.josm.data.osm.*;

public final class SuggestionsTest {
  private SuggestionsTest() {}

  static JsonObject row(String key, String value, String version, String photo) {
    return Json.createObjectBuilder()
        .add("key", key)
        .add("value", value)
        .add("mapping_version", version)
        .add("run_id", "fixture-review")
        .add(
            "evidence",
            Json.createArrayBuilder()
                .add(Json.createObjectBuilder().add("photo_id", photo).add("text", value)))
        .build();
  }

  public static void main(String[] args) throws Exception {
    org.openstreetmap.josm.spi.preferences.Config.setPreferencesInstance(
        new org.openstreetmap.josm.data.Preferences());
    org.openstreetmap.josm.spi.preferences.Config.setBaseDirectoriesProvider(
        org.openstreetmap.josm.data.preferences.JosmBaseDirectories.getInstance());
    var photo = PhotoPositionsTest.photo("public-photo", new LatLon(47, 8), 0.0);
    var rows =
        Json.createArrayBuilder()
            .add(row("name", "名前 Café", "fpi_osm_attributes_v3", photo.id()))
            .add(row("phone", "+41415251011", "fpi_osm_attributes_v2", photo.id()))
            .add(row("opening_hours", "Mon-Fri 9-5pm", "fpi_osm_attributes_v2", photo.id()))
            .add(
                row("addr:full", "Bahnhofstrasse 26, Brunnen", "fpi_osm_attributes_v2", photo.id()))
            .add(row("bench", "yes", "fpi_osm_attributes_v1", "deleted-photo"))
            .add(row("brand", "Invented", "fpi_osm_attributes_v3", photo.id()))
            .add(row("name", "Unknown version", "unknown", photo.id()));
    var parsed =
        FotoshiSuggestions.parse(
            Json.createObjectBuilder()
                .add("tags_suggested", rows)
                .add("name_source", "inferred_ocr")
                .build(),
            List.of(photo));
    check(
        parsed.items().size() == 4,
        "Bounded safe rows only; missing photo/unknown contract/unsupported brand omitted");
    check(parsed.items().get(0).value().equals("名前 Café"), "Original script preserved");
    check(
        parsed.items().stream().anyMatch(FotoshiSuggestions.Item::reference),
        "Address is reference only");
    check(
        parsed.items().stream().anyMatch(FotoshiSuggestions.Item::hours),
        "Unformatted hours remain copy/format reference");
    check(
        !FotoshiSuggestions.valid("name", "A name", "fpi_osm_attributes_v2"),
        "Old backend contract cannot masquerade as verified name feed");
    check(
        FotoshiSuggestions.parse(
                Json.createObjectBuilder().add("name", "Imported name").build(), List.of(photo))
            .items()
            .isEmpty(),
        "Display name never creates a suggestion");
    check(
        FotoshiSuggestions.parse(
                Json.createObjectBuilder()
                    .add(
                        "tags_suggested",
                        Json.createArrayBuilder()
                            .add(row("phone", "+41415251011", "fpi_osm_attributes_v2", photo.id())))
                    .build(),
                List.of())
            .items()
            .isEmpty(),
        "Private/deleted/non-page evidence cannot create suggestion");
    check(
        FotoshiSuggestions.parse(
                Json.createObjectBuilder()
                    .add(
                        "tags_suggested",
                        Json.createArrayBuilder()
                            .add(row("name", "First name", "fpi_osm_attributes_v3", photo.id()))
                            .add(
                                row(
                                    "name",
                                    "Conflicting name",
                                    "fpi_osm_attributes_v3",
                                    photo.id())))
                    .build(),
                List.of(photo))
            .items()
            .isEmpty(),
        "Conflicting names are omitted, never first-wins");
    DataSet data = new DataSet();
    Node named = new Node(123, 1);
    named.setCoor(new LatLon(47, 8));
    data.addPrimitive(named);
    MappingEdits edits = new MappingEdits();
    edits.apply(named, Map.of("name", "名前 Café"), false);
    check(named.get("name").equals("名前 Café"), "Missing OSM name accepts explicit suggestion");
    int commands =
        org.openstreetmap.josm.data.UndoRedoHandler.getInstance().getUndoCommands().size();
    edits.apply(named, Map.of("name", "名前 Café"), false);
    check(
        org.openstreetmap.josm.data.UndoRedoHandler.getInstance().getUndoCommands().size()
            == commands,
        "Identical name creates no edit");
    org.openstreetmap.josm.data.UndoRedoHandler.getInstance().undo();
    check(!named.hasKey("name"), "Undo removes the explicitly added name");
    Node target = new Node();
    target.put("contact:phone", "+41 41 525 10 11");
    var phone = parsed.items().get(1);
    var resolved = FotoshiSuggestions.forTarget(phone, target);
    check(
        resolved.key().equals("contact:phone")
            && resolved.value().equals(target.get("contact:phone")),
        "Equivalent contacts reuse native alias and become already present");
    Place place =
        new Place(
            "new-place",
            photo.location(),
            "",
            "",
            "Inferred display name",
            "Cafe",
            1,
            Place.Source.FOTOSHI,
            List.of(photo),
            Map.of("amenity", "cafe"),
            OvertureData.empty(),
            Map.of("amenity", "cafe"),
            parsed);
    check(
        !MappingEdits.candidate(place, photo).containsKey("name"),
        "Inferred display name is never silently included");
    SwingUtilities.invokeAndWait(
        () -> {
          TagReviewTable table = new TagReviewTable(MappingEdits.reviewGroups(place, photo));
          int base = table.getRowCount();
          table.suggestions(parsed);
          check(
              table.getRowCount() == base + 2,
              "New POI gets actionable name/contact candidates, not address/raw-hours writes");
          for (int i = base; i < table.getRowCount(); i++)
            check(Boolean.FALSE.equals(table.getValueAt(i, 0)), "Suggested rows default unchecked");
          check(!table.values().containsKey("name"), "Unchecked suggested name is omitted");
          table.setValueAt(true, base, 0);
          check(table.values().get("name").equals("名前 Café"), "Explicit acceptance includes name");
        });
    System.out.println(
        "SUGGESTIONS_TEST_PASS: version/evidence gating, original-script name, copy-only"
            + " address/hours, native contacts and opt-in new-POI tags");
  }

  private static void check(boolean value, String text) {
    if (!value) throw new AssertionError(text);
  }
}
