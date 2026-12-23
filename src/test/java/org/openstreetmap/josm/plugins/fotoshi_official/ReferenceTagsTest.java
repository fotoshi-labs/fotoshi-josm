// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import jakarta.json.Json;
import java.util.List;
import java.util.Map;
import org.openstreetmap.josm.data.Preferences;
import org.openstreetmap.josm.data.coor.LatLon;
import org.openstreetmap.josm.data.osm.*;
import org.openstreetmap.josm.gui.tagging.presets.*;
import org.openstreetmap.josm.gui.tagging.presets.items.Key;
import org.openstreetmap.josm.spi.preferences.Config;

public final class ReferenceTagsTest {
  private ReferenceTagsTest() {}

  public static void main(String[] args) {
    Config.setPreferencesInstance(new Preferences());
    Place api =
        Place.parse(
            Json.createObjectBuilder()
                .add("fid", "fixture")
                .add("loc", Json.createArrayBuilder().add(8).add(47))
                .add("osm_id", "123")
                .add("osm_type", "n")
                .add("name", "Stale API name")
                .add("category", "Stale API category")
                .add(
                    "tags",
                    Json.createObjectBuilder()
                        .add("primary", Json.createObjectBuilder().add("amenity", "church")))
                .build());
    check(api.tags().isEmpty() && api.definingTags().isEmpty(), "Reject API copies of OSM tags");
    var suggestions =
        new FotoshiSuggestions(
            List.of(
                new FotoshiSuggestions.Item(
                    "shelter",
                    "yes",
                    "fpi_osm_attributes_v2",
                    List.of(new FotoshiSuggestions.Evidence("photo", "Sign evidence")))),
            "ready",
            "");
    Place place =
        new Place(
            api.fid(),
            api.location(),
            api.osmId(),
            "",
            api.name(),
            api.category(),
            0,
            api.source(),
            List.of(),
            Map.of("amenity", "church"),
            OvertureData.empty(),
            Map.of("amenity", "church"),
            suggestions);
    DataSet data = new DataSet();
    Node object = new Node(123, 1);
    object.setCoor(new LatLon(47, 8));
    object.put("name", "Local name");
    object.put("amenity", "cafe");
    object.put("addr:street", "Street");
    object.put("wikidata", "Q123");
    data.addPrimitive(object);
    TaggingPresets.addTaggingPresets(List.of(preset("Cafe", "cafe"), preset("Library", "library")));
    check(ReferenceTags.object(place, data) == object, "Exact OSM reference, no proximity match");
    Place display = ReferenceTags.display(place, object);
    check(display.name().equals("Local name"), "Name from local OSM object");
    check(display.tags().equals(object.getKeys()), "All source attributes from local OSM object");
    check(
        display.category().equals("Cafe")
            && display.definingTags().equals(Map.of("amenity", "cafe")),
        "Local preset/category without unrelated address or Wikidata fields");
    check(
        display.suggestions() == suggestions, "Independent suggestions remain separate and intact");
    object.put("name", "Unuploaded correction");
    object.put("amenity", "library");
    display = ReferenceTags.display(place, object);
    check(
        display.name().equals("Unuploaded correction") && display.category().equals("Library"),
        "Pending local edits supersede cached API values");
    display = ReferenceTags.display(place, ReferenceTags.object(place, new DataSet()));
    check(
        display.tags().isEmpty()
            && display.definingTags().isEmpty()
            && !display.name().equals("Stale API name"),
        "Missing OSM object never falls back to API attributes");
    check(display.suggestions() == suggestions, "Missing OSM object does not remove suggestions");
    data.lock();
    check(
        ReferenceTags.object(place, data) == object,
        "Read-only dataset still supplies source attributes");
    Place newPlace =
        new Place(
            "new",
            new LatLon(47, 8),
            "",
            "",
            "User-created place",
            "Bench",
            0,
            Place.Source.FOTOSHI,
            List.of(),
            Map.of("amenity", "bench"));
    check(
        ReferenceTags.display(newPlace, null) == newPlace,
        "Unmapped provider source remains available");
    System.out.println(
        "REFERENCE_TAGS_TEST_PASS: local OSM tags/name/preset, pending edits, missing/read-only"
            + " objects and separate suggestions");
  }

  private static TaggingPreset preset(String name, String value) {
    TaggingPreset preset = new TaggingPreset();
    preset.name = name;
    Key key = new Key();
    key.key = "amenity";
    key.value = value;
    preset.data.add(key);
    return preset;
  }

  private static void check(boolean condition, String message) {
    if (!condition) throw new AssertionError(message);
  }
}
