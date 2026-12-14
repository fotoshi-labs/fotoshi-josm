// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import static org.openstreetmap.josm.tools.I18n.tr;

import java.awt.*;
import java.awt.event.*;
import java.awt.geom.*;
import java.util.*;
import java.util.List;
import java.util.concurrent.*;
import java.util.function.Consumer;
import javax.swing.*;
import org.openstreetmap.josm.data.Bounds;
import org.openstreetmap.josm.data.osm.visitor.BoundingXYVisitor;
import org.openstreetmap.josm.gui.*;
import org.openstreetmap.josm.gui.dialogs.LayerListDialog;
import org.openstreetmap.josm.gui.layer.Layer;
import org.openstreetmap.josm.spi.preferences.Config;
import org.openstreetmap.josm.tools.ImageProvider;

final class CoverageLayer extends Layer {
  private final MapView map;
  private final Consumer<Place> selection;
  private final Consumer<String> status;
  private final Map<CoverageTile.Key, List<Place>> cache =
      new LinkedHashMap<>(32, .75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<CoverageTile.Key, List<Place>> e) {
          return size() > 32;
        }
      };
  private final ExecutorService worker =
      Executors.newSingleThreadExecutor(
          r -> {
            Thread thread = new Thread(r, "fotoshi-coverage");
            thread.setDaemon(true);
            return thread;
          });
  private Future<?> pending;
  private long generation;
  private boolean destroyed;
  private List<CoverageTile.Key> viewport = List.of();
  private List<Hit> hits = List.of();

  private record Hit(Shape shape, Place object, boolean marker) {}

  private final javax.swing.Timer debounce;
  private final NavigatableComponent.ZoomChangeListener zoom;
  private final MouseAdapter mouse;

  CoverageLayer(MapView map, Consumer<Place> selection, Consumer<String> status) {
    super(tr("Fotoshi Coverage"));
    this.map = map;
    this.selection = selection;
    this.status = status;
    vectors = VectorDiscovery.enabled() ? new VectorDiscovery(this::invalidate, status) : null;
    double opacity = Config.getPref().getDouble("fotoshi.opacity", .55);
    setOpacity(Double.isFinite(opacity) ? Math.max(0, Math.min(1, opacity)) : .55);
    setVisible(Config.getPref().getBoolean("fotoshi.visible", true));
    debounce = new javax.swing.Timer(400, e -> refresh());
    debounce.setRepeats(false);
    zoom =
        () -> {
          if (!destroyed && isVisible()) debounce.restart();
        };
    NavigatableComponent.addZoomChangeListener(zoom);
    mouse =
        new MouseAdapter() {
          @Override
          public void mouseClicked(MouseEvent e) {
            // Do not consume editor clicks, drags, middle/right clicks or modified gestures.
            if (e.getButton() != MouseEvent.BUTTON1
                || e.getClickCount() != 1
                || e.isAltDown()
                || e.isControlDown()
                || e.isShiftDown()) return;
            if (!isVisible() || getOpacity() <= 0 || destroyed) return;
            hits.stream()
                .filter(hit -> hit.shape.contains(e.getPoint()))
                .min(
                    Comparator.comparingInt((Hit hit) -> hit.marker ? 0 : 1)
                        .thenComparingDouble(
                            hit -> map.getPoint(hit.object.location()).distanceSq(e.getPoint())))
                .ifPresent(hit -> select(hit.object));
          }
        };
    map.addMouseListener(mouse);
    addPropertyChangeListener(
        e -> {
          if (OPACITY_PROP.equals(e.getPropertyName()))
            Config.getPref().putDouble("fotoshi.opacity", getOpacity());
          if (VISIBLE_PROP.equals(e.getPropertyName())) {
            Config.getPref().putBoolean("fotoshi.visible", isVisible());
            cancel();
            hits = List.of();
            viewport = List.of();
            if (isVisible()) debounce.restart();
          }
          invalidate();
        });
    debounce.restart();
  }

  private void cancel() {
    generation++;
    if (pending != null) pending.cancel(true);
  }

  private final VectorDiscovery vectors;

  @Override
  public LayerPainter attachToMapView(MapViewEvent event) {
    LayerPainter overlay = super.attachToMapView(event);
    return vectors == null ? overlay : vectors.attach(event, overlay);
  }

  Place forOsm(String osmId) {
    if (destroyed || !isVisible() || getOpacity() <= 0) return null;
    return places().stream()
        .filter(place -> place.osmId().equals(osmId))
        .findFirst()
        .orElseGet(
            () ->
                hits.stream()
                    .map(Hit::object)
                    .filter(place -> place.osmId().equals(osmId))
                    .findFirst()
                    .orElse(null));
  }

  List<Place> places() {
    if (vectors != null) return vectors.places(map.getRealBounds());
    Map<String, Place> unique = new LinkedHashMap<>();
    for (var key : viewport)
      for (var place : cache.getOrDefault(key, List.of())) unique.putIfAbsent(place.fid(), place);
    return List.copyOf(unique.values());
  }

  private String selectedFid;

  void select(Place place) {
    highlight(place);
    selection.accept(place);
  }

  void highlight(Place place) {
    selectedFid = place.fid();
    invalidate();
  }

  void retry() {
    if (vectors != null) {
      vectors.clear();
      invalidate();
      return;
    }
    cache.clear();
    viewport = List.of();
    debounce.restart();
  }

  private void refresh() {
    if (vectors != null) return;
    if (destroyed || !isVisible()) return;
    Bounds bounds = map.getRealBounds();
    // Fixed object-coverage zoom avoids overview camera markers and unbounded world fetches.
    int z = 15,
        minX = CoverageTile.x(bounds.getMinLon(), z),
        maxX = CoverageTile.x(bounds.getMaxLon(), z);
    int minY = CoverageTile.y(bounds.getMaxLat(), z), maxY = CoverageTile.y(bounds.getMinLat(), z);
    if (bounds.crosses180thMeridian() || (long) (maxX - minX + 1) * (maxY - minY + 1) > 12) {
      cancel();
      viewport = List.of();
      hits = List.of();
      invalidate();
      status.accept(tr("Zoom in to load photographed objects (maximum 12 tiles)."));
      return;
    }
    List<CoverageTile.Key> keys = new ArrayList<>();
    for (int x = minX; x <= maxX; x++)
      for (int y = minY; y <= maxY; y++) keys.add(new CoverageTile.Key(z, x, y, "places"));
    if (keys.equals(viewport)) return;
    cancel();
    viewport = List.copyOf(keys);
    long request = generation;
    List<CoverageTile.Key> missing = keys.stream().filter(k -> !cache.containsKey(k)).toList();
    invalidate();
    if (missing.isEmpty()) {
      status.accept(tr("Places ready · select a photographed place"));
      return;
    }
    status.accept(tr("Loading photographed places…"));
    pending =
        worker.submit(
            () -> {
              int failures = 0;
              for (CoverageTile.Key key : missing) {
                if (Thread.currentThread().isInterrupted()) return;
                List<Place> objects;
                try {
                  byte[] bytes =
                      Network.get(
                          Place.BASE + "/tiles/" + key.z() + "/" + key.x() + "/" + key.y(),
                          null,
                          2_000_000);
                  objects = Place.tile(bytes);
                } catch (Exception e) {
                  objects = List.of();
                  failures++;
                }
                var loaded = objects;
                SwingUtilities.invokeLater(
                    () -> {
                      if (destroyed || request != generation || !isVisible()) return;
                      cache.put(key, loaded);
                      invalidate();
                    });
              }
              int failed = failures;
              SwingUtilities.invokeLater(
                  () -> {
                    if (!destroyed && request == generation)
                      status.accept(
                          failed == 0
                              ? tr("Places ready · select a photographed place")
                              : tr("Some place tiles unavailable · Retry to try again"));
                  });
            });
  }

  @Override
  public void paint(Graphics2D graphics, MapView view, Bounds bounds) {
    if (!isVisible() || destroyed || getOpacity() <= 0) {
      hits = List.of();
      return;
    }
    Graphics2D g = (Graphics2D) graphics.create();
    List<Hit> next = new ArrayList<>();
    try {
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      Map<String, VectorDiscovery.Hit> vectorHits = new LinkedHashMap<>();
      if (vectors != null)
        for (var hit : vectors.shapes(view, view.getRealBounds()))
          vectorHits.put(hit.place().fid(), hit);
      var visible =
          vectors == null
              ? places()
              : vectorHits.values().stream().map(VectorDiscovery.Hit::place).toList();
      for (Place place : visible) {
        boolean selected = place.fid().equals(selectedFid);
        var hit = vectorHits.get(place.fid());
        Shape geometry = hit == null ? osmGeometry(place, view) : hit.path();
        g.setColor(place.source().color);
        if (geometry != null) {
          g.setStroke(new BasicStroke(selected ? 4f : 2.5f));
          g.draw(geometry);
          next.add(new Hit(new BasicStroke(10).createStrokedShape(geometry), place, false));
          if (hit == null) continue;
        }
        if (hit != null && !hit.marker()) continue;
        Point point = view.getPoint(place.location());
        boolean candidate = place.source() != Place.Source.OSM;
        Shape marker =
            candidate
                ? new RoundRectangle2D.Double(point.x - 8, point.y - 8, 16, 16, 5, 5)
                : new Ellipse2D.Double(point.x - 5, point.y - 5, 10, 10);
        g.setColor(selected ? new Color(0x57F21E) : new Color(250, 249, 246));
        g.fill(marker);
        g.setColor(place.source().color);
        g.setStroke(
            candidate
                ? new BasicStroke(
                    2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 10, new float[] {4, 3}, 0)
                : new BasicStroke(2));
        g.draw(marker);
        if (candidate) {
          g.setStroke(new BasicStroke(1.5f));
          g.drawLine(point.x - 3, point.y, point.x + 3, point.y);
          g.drawLine(point.x, point.y - 3, point.x, point.y + 3);
        }
        next.add(new Hit(new Rectangle2D.Double(point.x - 11, point.y - 11, 22, 22), place, true));
      }
      var sources = List.of(Place.Source.OSM, Place.Source.FOTOSHI, Place.Source.OVERTURE);
      // TRANSLATORS: Origin of the mapped place/feature, not the photographer or photo licence.
      String legendTitle = tr("Place source");
      Font normal = g.getFont(), bold = normal.deriveFont(Font.BOLD);
      int width = Math.max(170, g.getFontMetrics(bold).stringWidth(legendTitle) + 24);
      for (var source : sources)
        width = Math.max(width, g.getFontMetrics(normal).stringWidth(source.label()) + 50);
      int legendY = view.getHeight() - 104;
      // The key is interface text; keep it readable while native opacity fades the data geometry.
      g.setComposite(AlphaComposite.SrcOver);
      g.setColor(new Color(250, 249, 246, 245));
      g.fillRoundRect(12, legendY, width, 90, 8, 8);
      g.setColor(Color.DARK_GRAY);
      g.setFont(bold);
      g.drawString(legendTitle, 22, legendY + 18);
      g.setFont(normal);
      int line = legendY + 40;
      for (var source : sources) {
        g.setColor(source.color);
        g.fillRect(22, line - 8, 10, 10);
        g.setColor(Color.DARK_GRAY);
        g.drawString(source.label(), 40, line);
        line += 19;
      }
    } finally {
      g.dispose();
    }
    hits = List.copyOf(next);
  }

  private static Shape osmGeometry(Place place, MapView view) {
    if (place.osmId().isBlank()) return null;
    var data = MainApplication.getLayerManager().getEditDataSet();
    if (data == null) return null;
    var type =
        switch (place.osmId().charAt(0)) {
          case 'n' -> org.openstreetmap.josm.data.osm.OsmPrimitiveType.NODE;
          case 'w' -> org.openstreetmap.josm.data.osm.OsmPrimitiveType.WAY;
          default -> org.openstreetmap.josm.data.osm.OsmPrimitiveType.RELATION;
        };
    var primitive = data.getPrimitiveById(Long.parseLong(place.osmId().substring(1)), type);
    Path2D.Double path = new Path2D.Double();
    if (primitive instanceof org.openstreetmap.josm.data.osm.Way way) appendWay(path, way, view);
    if (primitive instanceof org.openstreetmap.josm.data.osm.Relation relation)
      for (var member : relation.getMembers())
        if (member.isWay()) appendWay(path, member.getWay(), view);
    return path.getCurrentPoint() == null ? null : path;
  }

  private static void appendWay(
      Path2D.Double path, org.openstreetmap.josm.data.osm.Way way, MapView view) {
    if (way.isIncomplete() || way.hasIncompleteNodes()) return;
    boolean first = true;
    for (var node : way.getNodes()) {
      Point p = view.getPoint(node);
      if (first) {
        path.moveTo(p.x, p.y);
        first = false;
      } else path.lineTo(p.x, p.y);
    }
  }

  @Override
  public synchronized void destroy() {
    destroyed = true;
    if (vectors != null) vectors.destroy();
    cancel();
    debounce.stop();
    worker.shutdownNow();
    cache.clear();
    hits = List.of();
    map.removeMouseListener(mouse);
    NavigatableComponent.removeZoomChangeListener(zoom);
    super.destroy();
  }

  @Override
  public Icon getIcon() {
    return ImageProvider.get("dialogs", "geoimage");
  }

  @Override
  public String getToolTipText() {
    return tr("Photographed places · OpenStreetMap / Fotoshi contributors / Overture Maps");
  }

  @Override
  public void mergeFrom(Layer other) {}

  @Override
  public boolean isMergable(Layer other) {
    return false;
  }

  @Override
  public void visitBoundingBox(BoundingXYVisitor visitor) {}

  @Override
  public Object getInfoComponent() {
    return tr("Fotoshi photographed places. Use native layer visibility and opacity controls.");
  }

  @Override
  public Action[] getMenuEntries() {
    return new Action[] {
      LayerListDialog.getInstance().createShowHideLayerAction(),
      new AbstractAction(tr("Retry coverage")) {
        private static final long serialVersionUID = 1L;

        @Override
        public void actionPerformed(ActionEvent event) {
          retry();
        }
      },
      LayerListDialog.getInstance().createDeleteLayerAction()
    };
  }
}
