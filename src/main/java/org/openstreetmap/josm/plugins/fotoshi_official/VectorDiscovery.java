// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import static org.openstreetmap.josm.tools.I18n.tr;

import java.awt.Graphics2D;
import java.awt.geom.Path2D;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Consumer;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import org.openstreetmap.josm.data.Bounds;
import org.openstreetmap.josm.data.coor.LatLon;
import org.openstreetmap.josm.data.imagery.ImageryInfo;
import org.openstreetmap.josm.data.imagery.ImageryInfo.ImageryType;
import org.openstreetmap.josm.data.imagery.vectortile.mapbox.MVTTile;
import org.openstreetmap.josm.data.osm.Relation;
import org.openstreetmap.josm.data.osm.Way;
import org.openstreetmap.josm.data.vector.*;
import org.openstreetmap.josm.gui.MainApplication;
import org.openstreetmap.josm.gui.MapView;
import org.openstreetmap.josm.gui.layer.MapViewGraphics;
import org.openstreetmap.josm.gui.layer.MapViewPaintable.LayerPainter;
import org.openstreetmap.josm.gui.layer.MapViewPaintable.MapViewEvent;
import org.openstreetmap.josm.gui.layer.imagery.MVTLayer;

/** Native tile scheduling and decoding with Fotoshi's existing marker and selection UI. */
final class VectorDiscovery {
  static final String HOST = "https://tiles.fotoshi.com/";
  private final Map<CoverageTile.Key, List<Feature>> loaded =
      new LinkedHashMap<>(32, .75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<CoverageTile.Key, List<Feature>> entry) {
          return size() > 128;
        }
      };
  static final String SHARED_TILEJSON = HOST + "static-styles/editor-coverage/tilejson.json";
  private static final String DISCOVERY_PROPERTY = "fotoshi.explore.discovery";
  private static final String TILEJSON_PROPERTY = "fotoshi.explore.tilejson";
  private final String tileJson;
  private final Runnable repaint;
  private final Consumer<String> status;
  private List<Feed> feeds = List.of();
  private List<LayerPainter> painters = List.of();
  private MapViewEvent attached;
  private SwingWorker<Path, Void> loading;
  private Path localStyle;
  private boolean destroyed;
  private boolean zoomedOut;

  private record Feature(Place place, boolean marker) {}

  record Hit(Place place, Path2D path, boolean marker) {}

  static boolean enabled() {
    return !"json".equalsIgnoreCase(System.getProperty(DISCOVERY_PROPERTY, ""));
  }

  VectorDiscovery(Runnable repaint, Consumer<String> status) {
    this.repaint = repaint;
    this.status = status;
    tileJson = System.getProperty(TILEJSON_PROPERTY, SHARED_TILEJSON);
  }

  LayerPainter attach(MapViewEvent event, LayerPainter overlay) {
    attached = event;
    painters = feeds.stream().map(feed -> feed.attachToMapView(event)).toList();
    loadMetadata();
    return new LayerPainter() {
      @Override
      public void paint(MapViewGraphics graphics) {
        boolean wide = !withinTileBudget(event.getMapView().getRealBounds());
        if (zoomedOut != wide) {
          zoomedOut = wide;
          status.accept(
              wide
                  ? tr("Zoom in to load photographed objects (maximum 12 tiles).")
                  : tr("Places ready · select a photographed place"));
        }
        if (!wide) painters.forEach(painter -> painter.paint(graphics));
        overlay.paint(graphics);
      }

      @Override
      public void detachFromMapView(MapViewEvent detach) {
        attached = null;
        painters.forEach(painter -> painter.detachFromMapView(detach));
        painters = List.of();
        overlay.detachFromMapView(detach);
      }
    };
  }

  private void loadMetadata() {
    if (tileJson.isEmpty() || !feeds.isEmpty() || loading != null || attached == null) return;
    status.accept(tr("Loading photographed places…"));
    loading =
        new SwingWorker<>() {
          @Override
          protected Path doInBackground() throws Exception {
            return EditorTileJson.loadStyle(tileJson, 14);
          }

          @Override
          protected void done() {
            if (destroyed || isCancelled()) return;
            loading = null;
            try {
              localStyle = get();
              var feed =
                  new Feed(
                      "editor", info("Fotoshi editor coverage", localStyle.toString(), 14), true);
              feeds = List.of(feed);
              if (attached != null)
                painters = feeds.stream().map(source -> source.attachToMapView(attached)).toList();
              repaint.run();
            } catch (InterruptedException e) {
              Thread.currentThread().interrupt();
            } catch (java.util.concurrent.ExecutionException | RuntimeException e) {
              status.accept(tr("Some place tiles unavailable · Retry to try again"));
              org.openstreetmap.josm.tools.Logging.warn(e);
            }
          }
        };
    loading.execute();
  }

  private static boolean withinTileBudget(Bounds bounds) {
    int width = CoverageTile.x(bounds.getMaxLon(), 14) - CoverageTile.x(bounds.getMinLon(), 14) + 1;
    int height =
        CoverageTile.y(bounds.getMinLat(), 14) - CoverageTile.y(bounds.getMaxLat(), 14) + 1;
    return !bounds.crosses180thMeridian() && (long) width * height <= 12;
  }

  private List<Feature> visible(Bounds bounds) {
    if (!withinTileBudget(bounds)) return List.of();
    int zoom = 14;
    int minX = CoverageTile.x(bounds.getMinLon(), zoom);
    int maxX = CoverageTile.x(bounds.getMaxLon(), zoom);
    int minY = CoverageTile.y(bounds.getMaxLat(), zoom);
    int maxY = CoverageTile.y(bounds.getMinLat(), zoom);
    List<Feature> result = new ArrayList<>();
    loaded.forEach(
        (key, features) -> {
          boolean inLongitude =
              bounds.crosses180thMeridian()
                  ? key.x() >= minX || key.x() <= maxX
                  : key.x() >= minX && key.x() <= maxX;
          if (key.z() != zoom || !inLongitude || key.y() < minY || key.y() > maxY) return;
          result.addAll(features);
        });
    return result;
  }

  List<Place> places(Bounds bounds) {
    Map<String, Place> places = new LinkedHashMap<>();
    for (var feature : visible(bounds)) {
      if (feature.marker()) places.put(feature.place().fid(), feature.place());
    }
    return List.copyOf(places.values());
  }

  List<Hit> shapes(MapView map, Bounds bounds) {
    Map<String, Path2D> paths = new LinkedHashMap<>();
    Map<String, Place> places = new LinkedHashMap<>();
    Set<String> markers = new HashSet<>();
    var data = MainApplication.getLayerManager().getEditDataSet();
    Set<String> resolved = new HashSet<>();
    var features = visible(bounds);
    Set<String> canonical = new HashSet<>();
    for (var feature : features) if (feature.marker()) canonical.add(feature.place().fid());
    for (var feature : features) {
      var place = feature.place();
      if (feature.marker()) {
        places.put(place.fid(), place);
        markers.add(place.fid());
      }
      if (!feature.marker() && canonical.contains(place.fid())) continue;
      if (place.osmId().isEmpty() || !resolved.add(place.fid())) continue;
      var segments =
          nativePaths(
              data == null
                  ? null
                  : data.getPrimitiveById(
                      org.openstreetmap.josm.data.osm.SimplePrimitiveId.fromString(place.osmId())));
      if (segments.isEmpty()) continue;
      if (!feature.marker())
        place =
            new Place(
                place.fid(),
                segments.getFirst().getFirst(),
                place.osmId(),
                "",
                "",
                "",
                0,
                Place.Source.OSM,
                List.of(),
                Map.of());
      places.putIfAbsent(place.fid(), place);
      var path = paths.computeIfAbsent(place.fid(), ignored -> new Path2D.Double());
      for (List<LatLon> points : segments) {
        var start = map.getPoint2D(points.getFirst());
        path.moveTo(start.getX(), start.getY());
        for (int i = 1; i < points.size(); i++) {
          var point = map.getPoint2D(points.get(i));
          path.lineTo(point.getX(), point.getY());
        }
      }
    }
    return places.values().stream()
        .map(place -> new Hit(place, paths.get(place.fid()), markers.contains(place.fid())))
        .toList();
  }

  void clear() {
    var keys = List.copyOf(loaded.keySet());
    loaded.clear();
    feeds.forEach(feed -> feed.refreshTiles(keys));
    loadMetadata();
  }

  void destroy() {
    destroyed = true;
    if (loading != null) loading.cancel(true);
    if (localStyle != null) {
      try {
        java.nio.file.Files.deleteIfExists(localStyle);
      } catch (java.io.IOException e) {
        org.openstreetmap.josm.tools.Logging.debug(e);
      }
    }
    loaded.clear();
    feeds.forEach(MVTLayer::destroy);
  }

  private final class Feed extends MVTLayer {
    private final String layer;
    private final boolean editor;

    Feed(String layer, ImageryInfo info, boolean editor) {
      super(info);
      this.layer = layer;
      this.editor = editor;
    }

    @Override
    public void paint(Graphics2D graphics, MapView map, Bounds bounds) {
      // TileSourcePainter schedules the native requests. CoverageLayer paints and hit-tests
      // the resulting fragments so JOSM selection stays keyed by Fotoshi ID across tiles.
    }

    void refreshTiles(List<CoverageTile.Key> keys) {
      if (tileLoader instanceof org.openstreetmap.josm.data.imagery.TMSCachedTileLoader loader)
        loader.cancelOutstandingTasks();
      for (var key : keys) {
        if (!layer.equals(key.kind())) continue;
        var tile = tileCache.getTile(tileSource, key.x(), key.y(), key.z());
        if (tile != null
            && tileLoader.createTileLoaderJob(tile)
                instanceof org.openstreetmap.josm.data.imagery.TMSCachedTileLoaderJob job)
          MVTLayer.getCache().remove(job.getCacheKey());
      }
      clearTileCache();
      if (!zoomedOut) loadAllTiles(true);
    }

    @Override
    public void finishedLoading(MVTTile tile) {
      var key = new CoverageTile.Key(tile.getZoom(), tile.getXtile(), tile.getYtile(), layer);
      List<Feature> records = new ArrayList<>();
      for (var primitive : tile.getData().getAllPrimitives()) {
        var record = sharedFeature(primitive);
        if (record != null) records.add(record);
      }
      SwingUtilities.invokeLater(
          () -> {
            if (destroyed || tileCache.getTile(tileSource, key.x(), key.y(), key.z()) != tile)
              return;
            loaded.put(key, List.copyOf(records));
            if (editor && !zoomedOut)
              status.accept(tr("Places ready · select a photographed place"));
            repaint.run();
          });
    }
  }

  private static Feature sharedFeature(VectorPrimitive primitive) {
    if (!(primitive instanceof VectorNode node)) return null;
    String fid = primitive.get("fid");
    if (fid == null || !fid.matches("[A-Za-z0-9_-]{1,128}")) return null;
    boolean marker = "coverage".equals(primitive.getLayer());
    if (marker
        ? !"true".equals(primitive.get("editor_eligible"))
        : !"coverage_refs".equals(primitive.getLayer())) return null;
    var source =
        marker
            ? switch (Objects.toString(primitive.get("editor_source"), "")) {
              case "osm" -> Place.Source.OSM;
              case "fotoshi" -> Place.Source.FOTOSHI;
              case "overture" -> Place.Source.OVERTURE;
              default -> Place.Source.UNKNOWN;
            }
            : Place.Source.OSM;
    if (source == Place.Source.UNKNOWN) return null;
    String osmId =
        source == Place.Source.OSM
            ? CoverageTile.typedOsmId(
                Objects.toString(
                    primitive.get("editor_osm_id"), Objects.toString(primitive.get("osm_id"), "")),
                Objects.toString(
                    primitive.get("editor_osm_type"),
                    Objects.toString(primitive.get("osm_type"), "")))
            : "";
    if (source == Place.Source.OSM && osmId.isEmpty()) return null;
    // The reference point is an MVT carrier. Only downloaded OSM geometry can position it.
    LatLon position = marker ? node.getCoor() : null;
    if (marker && (position == null || !position.isValid())) return null;
    return new Feature(
        new Place(
            fid,
            position,
            osmId,
            Objects.toString(primitive.get("overture_id"), ""),
            Objects.toString(primitive.get("name"), ""),
            Objects.toString(primitive.get("category"), ""),
            marker ? 1 : 0,
            source,
            List.of(),
            Map.of()),
        marker);
  }

  private static List<List<LatLon>> nativePaths(
      org.openstreetmap.josm.data.osm.OsmPrimitive object) {
    if (object == null || !object.isUsable()) return List.of();
    if (object instanceof Way way) {
      var points = nativePath(way);
      return points.isEmpty() ? List.of() : List.of(points);
    }
    if (!(object instanceof Relation relation)) return List.of();
    boolean building = relation.hasTag("type", "building");
    if (!building && !relation.hasTag("type", "multipolygon")) return List.of();
    // Highlights are strokes. Drawing each complete member preserves split rings and inner edges.
    return relation.getMembers().stream()
        .filter(
            member ->
                member.isWay()
                    && (building
                        ? "outline".equals(member.getRole())
                        : Set.of("", "outer", "inner").contains(member.getRole())))
        .map(member -> nativePath(member.getWay()))
        .filter(points -> !points.isEmpty())
        .toList();
  }

  private static List<LatLon> nativePath(Way way) {
    if (!way.isUsable() || way.hasIncompleteNodes()) return List.of();
    var points = way.getNodes().stream().map(node -> node.getCoor()).toList();
    return points.size() < 2 || points.stream().anyMatch(point -> point == null || !point.isValid())
        ? List.of()
        : points;
  }

  private static ImageryInfo info(String title, String url, int minZoom) {
    var info = new ImageryInfo(title, url);
    info.setSourceType(ImageryType.MVT);
    info.setDefaultMinZoom(minZoom);
    info.setDefaultMaxZoom(14);
    info.setOverlay(true);
    return info;
  }
}
