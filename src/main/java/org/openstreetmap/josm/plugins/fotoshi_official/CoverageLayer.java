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
  private final VectorDiscovery vectors;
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
  private final PhotoPositions cameraPositions = new PhotoPositions();
  private List<PhotoHit> photoHits = List.of();
  private java.util.function.BiConsumer<Place, String> photoSelection;

  private record PhotoHit(Shape shape, PhotoPositions.Pin pin) {}

  void onPhotoSelected(java.util.function.BiConsumer<Place, String> listener) {
    photoSelection = listener;
  }

  void updatePhotos(PhotoPositions.Gallery gallery) {
    cameraPositions.update(gallery);
    invalidate();
  }

  private record Hit(Shape shape, Place object, boolean marker) {}

  private final javax.swing.Timer debounce;
  private final NavigatableComponent.ZoomChangeListener zoom;
  private final MouseAdapter mouse;
  private final JPanel legend = new JPanel(new BorderLayout(0, 8));
  private final JPanel legendRows = new JPanel();
  private final JButton legendToggle = new JButton();
  private boolean legendCollapsed;
  private final ComponentAdapter legendResize =
      new ComponentAdapter() {
        @Override
        public void componentResized(ComponentEvent event) {
          positionLegend();
        }
      };

  private void positionLegend() {
    Dimension size = legend.getPreferredSize();
    legend.setBounds(14, Math.max(8, map.getHeight() - size.height - 14), size.width, size.height);
    legend.setVisible(!destroyed && isVisible() && getOpacity() > 0);
  }

  private void createLegend() {
    Color background = new Color(0xFFFFFF);
    legend.setOpaque(true);
    legend.setBackground(background);
    legend.setBorder(
        BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(new Color(0xB8B8B8)),
            BorderFactory.createEmptyBorder(10, 12, 10, 12)));
    legendToggle.setHorizontalAlignment(SwingConstants.LEFT);
    legendToggle.setFont(legendToggle.getFont().deriveFont(Font.BOLD));
    legendToggle.setForeground(new Color(0x202020));
    legendToggle.setBackground(background);
    legendToggle.setBorder(BorderFactory.createEmptyBorder(3, 0, 3, 0));
    legendToggle.setContentAreaFilled(false);
    legendToggle.setText(tr("Photographed places") + "  ▾");
    legendToggle.setToolTipText(tr("Collapse or expand the place source legend"));
    legendToggle.addActionListener(
        event -> {
          legendCollapsed = !legendCollapsed;
          legendRows.setVisible(!legendCollapsed);
          legendToggle.setText(tr("Photographed places") + (legendCollapsed ? "  ▸" : "  ▾"));
          legend.revalidate();
          positionLegend();
          map.repaint();
        });
    legendRows.setOpaque(false);
    legendRows.setLayout(new BoxLayout(legendRows, BoxLayout.Y_AXIS));
    for (var source : List.of(Place.Source.OSM, Place.Source.FOTOSHI, Place.Source.OVERTURE)) {
      Icon symbol =
          new Icon() {
            public int getIconWidth() {
              return 40;
            }

            public int getIconHeight() {
              return 26;
            }

            public void paintIcon(Component component, Graphics graphics, int x, int y) {
              Graphics2D g = (Graphics2D) graphics.create();
              g.setRenderingHint(
                  RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
              paintMarker(g, markerShape(source, x + 20, y + 13, 6), source);
              g.dispose();
            }
          };
      if (source == Place.Source.FOTOSHI) {
        JLabel unlinked = new JLabel(tr("No OSM link"));
        unlinked.setBorder(BorderFactory.createEmptyBorder(6, 0, 0, 0));
        unlinked.setForeground(new Color(0x202020));
        legendRows.add(unlinked);
      }
      String label =
          switch (source) {
            case OSM -> tr("In OpenStreetMap");
            case FOTOSHI -> tr("Fotoshi");
            default -> source.label();
          };
      JLabel row = new JLabel(label, symbol, SwingConstants.LEFT);
      row.setIconTextGap(8);
      row.setForeground(new Color(0x202020));
      legendRows.add(row);
    }
    Icon cameras =
        new Icon() {
          public int getIconWidth() {
            return 40;
          }

          public int getIconHeight() {
            return 26;
          }

          public void paintIcon(Component component, Graphics graphics, int x, int y) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            PhotoPositions.paintLegend(g, new Point(x + 10, y + 13));
            g.dispose();
          }
        };
    JLabel photos = new JLabel(tr("Photo positions"), cameras, SwingConstants.LEFT);
    photos.setIconTextGap(8);
    photos.setForeground(new Color(0x202020));
    photos.setToolTipText(
        tr("Loaded photos: pale orange. Selected: green. Arrows show recorded camera direction."));
    photos.setBorder(BorderFactory.createEmptyBorder(5, 0, 0, 0));
    legendRows.add(photos);
    JButton help = new JButton("?");
    help.setMargin(new Insets(0, 5, 0, 5));
    help.setToolTipText(tr("About photographed places"));
    help.getAccessibleContext().setAccessibleName(help.getToolTipText());
    help.addActionListener(event -> showLegendHelp());
    JPanel header = new JPanel(new BorderLayout(8, 0));
    header.setOpaque(false);
    header.add(legendToggle, BorderLayout.CENTER);
    header.add(help, BorderLayout.EAST);
    legend.add(header, BorderLayout.NORTH);
    legend.add(legendRows, BorderLayout.CENTER);
    // A real Swing child receives its own clicks and keyboard focus, rather than
    // letting clicks on the key select or edit geometry underneath it.
    map.add(legend);
    map.addComponentListener(legendResize);
    addPropertyChangeListener(event -> positionLegend());
    positionLegend();
  }

  private void showLegendHelp() {
    JPanel content = new JPanel();
    content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));
    addHelpSection(
        content,
        tr("In OpenStreetMap"),
        tr("Fotoshi has linked the photos to an OpenStreetMap object."));
    addHelpSection(
        content,
        tr("No OSM link"),
        tr(
            "These places often do not exist in OpenStreetMap yet. Some are already mapped, but the"
                + " photos are not connected."));
    addHelpSection(
        content,
        tr("1. Check the map"),
        tr("Download nearby OSM data and check for a matching object."));
    addHelpSection(
        content,
        tr("2. Add or link the place"),
        tr(
            "Click Add place to OSM… and use the dropdown to create a new object or link the place"
                + " to an existing one. Review the tags before confirming."));
    addHelpSection(
        content, tr("3. Review your edits"), tr("Your edits stay in JOSM until you upload them."));
    JOptionPane.showMessageDialog(
        map, content, tr("About photographed places"), JOptionPane.PLAIN_MESSAGE);
  }

  private static void addHelpSection(JPanel content, String heading, String explanation) {
    JLabel title = new JLabel(heading);
    title.setFont(title.getFont().deriveFont(Font.BOLD));
    title.setBorder(BorderFactory.createEmptyBorder(11, 0, 3, 0));
    content.add(title);
    JTextArea copy = PlainText.message(explanation);
    copy.setFont(copy.getFont().deriveFont(Font.PLAIN));
    copy.setColumns(38);
    copy.setLineWrap(true);
    copy.setWrapStyleWord(true);
    copy.setSize(copy.getPreferredSize().width, Short.MAX_VALUE);
    copy.setAlignmentX(Component.LEFT_ALIGNMENT);
    content.add(copy);
  }

  CoverageLayer(MapView map, Consumer<Place> selection, Consumer<String> status) {
    super(tr("Fotoshi Coverage"));
    this.map = map;
    vectors = VectorDiscovery.enabled() ? new VectorDiscovery(this::invalidate, status) : null;
    this.selection = selection;
    this.status = status;
    double opacity = Config.getPref().getDouble("fotoshi.opacity", 1.0);
    setOpacity(Double.isFinite(opacity) ? Math.max(0, Math.min(1, opacity)) : 1.0);
    setVisible(Config.getPref().getBoolean("fotoshi.visible", true));
    createLegend();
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
            var clickedPhoto =
                photoHits.stream()
                    .filter(hit -> hit.shape().contains(e.getPoint()))
                    .min(
                        Comparator.comparingDouble(
                                (PhotoHit hit) ->
                                    map.getPoint(hit.pin().photo().location())
                                        .distanceSq(e.getPoint()))
                            .thenComparingInt(
                                hit ->
                                    hit.pin().photo().id().equals(cameraPositions.selectedId())
                                        ? 0
                                        : 1));
            if (clickedPhoto.isPresent() && photoSelection != null) {
              var pin = clickedPhoto.get().pin();
              selectedFid = pin.place().fid();
              photoSelection.accept(pin.place(), pin.photo().id());
              invalidate();
              return;
            }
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
            photoHits = List.of();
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

  @Override
  public LayerPainter attachToMapView(MapViewEvent event) {
    LayerPainter painter = super.attachToMapView(event);
    return vectors == null ? painter : vectors.attach(event, painter);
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
      hits = List.of();
      photoHits = List.of();
      vectors.clear();
      invalidate();
      map.repaint();
      return;
    }
    cache.clear();
    viewport = List.of();
    debounce.restart();
  }

  private void refresh() {
    if (vectors != null || destroyed || !isVisible()) return;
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
      photoHits = List.of();
      return;
    }
    Graphics2D g = (Graphics2D) graphics.create();
    List<Hit> next = new ArrayList<>();
    List<PhotoHit> nextPhotos = new ArrayList<>();
    try {
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      // Paint selection last so neighboring markers cannot hide its focus ring.
      Map<String, VectorDiscovery.Hit> vectorHits = new LinkedHashMap<>();
      if (vectors != null)
        for (var hit : vectors.shapes(view, view.getRealBounds()))
          vectorHits.put(hit.place().fid(), hit);
      List<Place> ordered =
          new ArrayList<>(
              vectors == null
                  ? places()
                  : vectorHits.values().stream().map(VectorDiscovery.Hit::place).toList());
      ordered.sort(Comparator.comparing(p -> p.fid().equals(selectedFid)));
      var mapped =
          MappingEdits.mappedSuggestions(MainApplication.getLayerManager().getEditDataSet());
      for (Place place : ordered) {
        if (place.osmId().isBlank() && mapped.containsKey(place.fid())) continue;
        boolean selected = place.fid().equals(selectedFid);
        var vector = vectorHits.get(place.fid());
        Shape geometry = vector == null ? osmGeometry(place, view) : vector.path();
        if (geometry != null) {
          g.setColor(selected ? PhotoPositions.SELECTED : Color.WHITE);
          g.setStroke(
              new BasicStroke(selected ? 10f : 8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
          g.draw(geometry);
          g.setColor(place.source().color);
          g.setStroke(new BasicStroke(selected ? 7f : 5f));
          g.draw(geometry);
          next.add(new Hit(new BasicStroke(12).createStrokedShape(geometry), place, false));
        }
        if (vector != null && !vector.marker()) continue;
        Point point = view.getPoint(place.location());
        Shape marker = markerShape(place.source(), point.x, point.y, 15);
        paintMarker(g, marker, place.source(), selected);
        Icon icon = categoryIcon(place);
        if (icon != null) {
          // White inset keeps JOSM's multicolored preset glyphs legible on every source.
          g.setColor(Color.WHITE);
          g.fillRoundRect(point.x - 9, point.y - 9, 18, 18, 4, 4);
          Graphics2D glyph = (Graphics2D) g.create();
          double scale = Math.min(16.0 / icon.getIconWidth(), 16.0 / icon.getIconHeight());
          glyph.translate(
              point.x - icon.getIconWidth() * scale / 2,
              point.y - icon.getIconHeight() * scale / 2);
          glyph.scale(scale, scale);
          icon.paintIcon(view, glyph, 0, 0);
          glyph.dispose();
        } else {
          paintFallbackPin(g, point);
        }
        next.add(new Hit(marker, place, true));
      }
      for (var pin : cameraPositions.pins(ordered)) {
        Shape hit =
            PhotoPositions.paint(
                g,
                view.getPoint(pin.photo().location()),
                pin.photo(),
                pin.photo().id().equals(cameraPositions.selectedId()));
        nextPhotos.add(new PhotoHit(hit, pin));
      }
    } finally {
      g.dispose();
    }
    hits = List.copyOf(next);
    photoHits = List.copyOf(nextPhotos);
  }

  static void paintFallbackPin(Graphics2D g, Point point) {
    // A place without a matched preset glyph is still a place, not a camera position.
    g.setColor(Color.WHITE);
    g.fillRoundRect(point.x - 9, point.y - 9, 18, 18, 4, 4);
    Path2D.Double pin = new Path2D.Double();
    pin.moveTo(point.x, point.y + 9);
    pin.curveTo(point.x - 2, point.y + 5, point.x - 6, point.y + 1, point.x - 6, point.y - 3);
    pin.curveTo(point.x - 6, point.y - 11, point.x + 6, point.y - 11, point.x + 6, point.y - 3);
    pin.curveTo(point.x + 6, point.y + 1, point.x + 2, point.y + 5, point.x, point.y + 9);
    pin.closePath();
    g.setColor(Place.Source.OVERTURE.color);
    g.fill(pin);
    g.setColor(Color.WHITE);
    g.fillOval(point.x - 2, point.y - 5, 4, 4);
  }

  private final Map<String, Icon> categoryIcons = new HashMap<>();

  private Icon categoryIcon(Place place) {
    var data = MainApplication.getLayerManager().getEditDataSet();
    var object = place.osmId().isBlank() ? null : ReferenceTags.object(place, data);
    Map<String, String> tags = ReferenceTags.tags(place, object);
    String key = tags.toString() + "/" + (place.osmId().isBlank() ? place.category() : "OSM");
    if (categoryIcons.containsKey(key)) return categoryIcons.get(key);
    if (tags.isEmpty() && place.osmId().isBlank() && place.category().contains("/")) {
      String[] parts = place.category().split("/", 3);
      tags = Map.of(parts[0], parts[1]);
    }
    Icon icon = null;
    if (!tags.isEmpty()) {
      for (var preset :
          org.openstreetmap.josm.gui.tagging.presets.TaggingPresets.getMatchingPresets(
              null, tags, false)) {
        if (preset.getIcon() != null) {
          icon = preset.getIcon();
          break;
        }
      }
    }
    if (categoryIcons.size() >= 512) categoryIcons.clear();
    categoryIcons.put(key, icon);
    return icon;
  }

  static Shape markerShape(Place.Source source, double x, double y, double radius) {
    return switch (source) {
      case OSM -> new Ellipse2D.Double(x - radius, y - radius, radius * 2, radius * 2);
      case OVERTURE -> new Rectangle2D.Double(x - radius, y - radius, radius * 2, radius * 2);
      case FOTOSHI -> {
        Path2D.Double diamond = new Path2D.Double();
        double extent = radius + 3;
        diamond.moveTo(x, y - extent);
        diamond.lineTo(x + extent, y);
        diamond.lineTo(x, y + extent);
        diamond.lineTo(x - extent, y);
        diamond.closePath();
        yield diamond;
      }
      case UNKNOWN -> new Rectangle2D.Double(x - radius, y - radius, radius * 2, radius * 2);
    };
  }

  static Icon sourceIcon(Place.Source source) {
    return new Icon() {
      public int getIconWidth() {
        return 18;
      }

      public int getIconHeight() {
        return 18;
      }

      public void paintIcon(Component component, Graphics graphics, int x, int y) {
        Graphics2D copy = (Graphics2D) graphics.create();
        try {
          copy.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
          paintMarker(copy, markerShape(source, x + 9, y + 9, 5), source);
        } finally {
          copy.dispose();
        }
      }
    };
  }

  private static void paintMarker(Graphics2D g, Shape marker, Place.Source source) {
    paintMarker(g, marker, source, false);
  }

  private static void paintMarker(
      Graphics2D g, Shape marker, Place.Source source, boolean selected) {
    boolean suggestion = source == Place.Source.OVERTURE || source == Place.Source.FOTOSHI;
    g.setColor(suggestion ? Color.WHITE : source.color);
    g.fill(marker);
    g.setColor(selected ? PhotoPositions.SELECTED : suggestion ? source.color : Color.WHITE);
    g.setStroke(
        new BasicStroke(
            selected ? 3f : suggestion ? 2.5f : 2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
    g.draw(marker);
  }

  static boolean suggestionAdded(Place place) {
    return place.osmId().isBlank()
        && MappingEdits.target(place, MainApplication.getLayerManager().getEditDataSet()) != null;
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
    cancel();
    debounce.stop();
    worker.shutdownNow();
    if (vectors != null) vectors.destroy();
    cache.clear();
    hits = List.of();
    photoHits = List.of();
    cameraPositions.update(new PhotoPositions.Gallery(null, List.of(), null));
    map.removeMouseListener(mouse);
    map.removeComponentListener(legendResize);
    map.remove(legend);
    map.repaint();
    NavigatableComponent.removeZoomChangeListener(zoom);
    super.destroy();
  }

  @Override
  public Icon getIcon() {
    return new ImageProvider("fotoshi").setSize(ImageProvider.ImageSizes.LAYER).get();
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
