// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import static org.openstreetmap.josm.tools.I18n.tr;

import jakarta.json.Json;
import jakarta.json.JsonObject;
import java.awt.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.List;
import javax.swing.*;
import org.openstreetmap.josm.data.Bounds;
import org.openstreetmap.josm.data.osm.DataSet;
import org.openstreetmap.josm.data.osm.OsmPrimitive;
import org.openstreetmap.josm.gui.MainApplication;
import org.openstreetmap.josm.spi.preferences.Config;
import org.openstreetmap.josm.tools.ImageProvider;

final class ReviewPanel extends JPanel {
  private static final long serialVersionUID = 1L;
  private static final String PREFIX = "fotoshi.review.";

  private record Suggestion(String key, String value, String photoId) {}

  private record Entry(Place place, String photoId, String revision, List<Suggestion> tags) {
    @Override
    public String toString() {
      return place.name().isBlank() ? place.category() : place.name();
    }
  }

  private final JCheckBox missing = new JCheckBox(tr("Places to add"), true);
  private final JCheckBox tags = new JCheckBox(tr("Tag suggestions"), true);
  private final JCheckBox reviewed = new JCheckBox(tr("Show reviewed"));
  private final JTextField username = new JTextField(6);
  private final JTextArea contributorStatus = new JTextArea();
  private String appliedContributor = "";
  private final JComboBox<String> order =
      new JComboBox<>(new String[] {tr("Nearest"), tr("Most recently captured"), tr("Random")});
  private final DefaultListModel<Entry> model = new DefaultListModel<>();
  private final JList<Entry> list = new JList<>(model);
  private final JScrollPane queue = new JScrollPane(list);
  private final JTextArea status = new JTextArea();
  private final JButton refresh = new JButton(tr("Rescan area"));
  private final JButton resume = new JButton(tr("Start review"));
  private final JButton previous = new JButton(tr("Previous"));
  private final JButton skip = new JButton(tr("Skip"));
  private final JButton done = new JButton(tr("Mark reviewed & next"));
  private final JButton undo = new JButton(tr("Undo review"));
  private final JButton retrySkipped = new JButton(tr("Review skipped"));
  private final JPanel queueControls = new JPanel(new GridLayout(0, 1));
  private final JPanel actions = new JPanel();
  private final JPanel navigation = new JPanel(new GridLayout(1, 2, 4, 0));
  private final transient Set<String> skipped = new HashSet<>();
  private final transient Deque<Entry> history = new ArrayDeque<>();
  private transient List<Entry> entries = List.of();
  private transient Entry active, lastReviewed;
  private String lastReviewKey;
  private transient SwingWorker<Void, Entry> scan;
  private transient org.openstreetmap.josm.data.coor.LatLon origin;
  private final transient java.util.function.BiConsumer<Place, String> showPhoto;
  private final transient java.util.function.Supplier<String> selectedPlace;
  private final transient Map<String, Icon> previews = new LinkedHashMap<>();
  private transient SwingWorker<Icon, Void> previewLoad;
  private final javax.swing.Timer previewTimer =
      new javax.swing.Timer(100, e -> loadVisiblePreview());
  private int failures;
  private int checked;
  private int shuffleSeed;
  private transient DataSet reviewData;
  private transient Map<String, OsmPrimitive> mapped = Map.of();
  private boolean scanned;
  private transient DataSet scannedData;
  private transient List<Bounds> scannedBounds = List.of();

  ReviewPanel(
      java.util.function.BiConsumer<Place, String> showPhoto,
      java.util.function.Supplier<String> selectedPlace) {
    super(new BorderLayout(0, 4));
    this.showPhoto = showPhoto;
    this.selectedPlace = selectedPlace;
    status.setEditable(false);
    status.setFocusable(false);
    status.setOpaque(false);
    status.setLineWrap(true);
    status.setWrapStyleWord(true);
    setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
    JPanel filters = new JPanel(new GridLayout(0, 1, 0, 4));
    filters.add(missing);
    filters.add(tags);
    filters.add(reviewed);
    JPanel options = new JPanel(new GridLayout(0, 1, 0, 4));
    JLabel user = new JLabel(tr("User"));
    user.setLabelFor(username);
    options.add(user);
    JPanel contributor = new JPanel(new BorderLayout(4, 0));
    JButton apply = new JButton(tr("Apply"));
    contributor.add(username, BorderLayout.CENTER);
    contributor.add(apply, BorderLayout.EAST);
    options.add(contributor);
    contributorStatus.setEditable(false);
    contributorStatus.setOpaque(false);
    contributorStatus.setLineWrap(true);
    contributorStatus.setWrapStyleWord(true);
    contributorStatus.setFont(user.getFont());
    options.add(contributorStatus);
    apply.addActionListener(
        e -> {
          String next = enteredContributor();
          if (next.equalsIgnoreCase(appliedContributor)) return;
          appliedContributor = next;
          username.setText(appliedContributor);
          close();
          entries = List.of();
          scanned = false;
          update();
          scan();
        });
    username.addActionListener(e -> apply.doClick());
    order.setSelectedIndex(1);
    options.add(order);
    JPanel toolbar = new JPanel();
    toolbar.setLayout(new BoxLayout(toolbar, BoxLayout.Y_AXIS));
    toolbar.add(refresh);
    toolbar.add(retrySkipped);
    queueControls.setLayout(new BoxLayout(queueControls, BoxLayout.Y_AXIS));
    queueControls.add(filters);
    queueControls.add(options);
    queueControls.add(toolbar);
    queueControls.setVisible(false);
    JToggleButton filterButton = new JToggleButton(tr("Filters"));
    filterButton.addActionListener(e -> queueControls.setVisible(filterButton.isSelected()));
    JPanel header = new JPanel(new BorderLayout(4, 4));
    header.add(new JLabel(tr("Review queue")), BorderLayout.CENTER);
    header.add(filterButton, BorderLayout.EAST);
    JPanel top = new JPanel(new BorderLayout(0, 4));
    top.add(header, BorderLayout.NORTH);
    top.add(queueControls, BorderLayout.CENTER);
    status.setFont(username.getFont());
    top.add(status, BorderLayout.SOUTH);
    add(top, BorderLayout.NORTH);
    add(queue, BorderLayout.CENTER);
    queue.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
    actions.setLayout(new BoxLayout(actions, BoxLayout.Y_AXIS));
    navigation.add(previous);
    navigation.add(skip);
    for (JComponent control : List.of(resume, done, navigation, undo)) {
      control.setAlignmentX(Component.LEFT_ALIGNMENT);
      control.setMaximumSize(new Dimension(Integer.MAX_VALUE, control.getPreferredSize().height));
      actions.add(control);
    }
    add(actions, BorderLayout.SOUTH);
    list.setVisibleRowCount(5);
    list.setFixedCellWidth(150);
    list.setFixedCellHeight(55);
    list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
    JLabel name = new JLabel();
    JLabel detail = new JLabel();
    JLabel preview = new JLabel();
    name.putClientProperty("html.disable", true);
    detail.putClientProperty("html.disable", true);
    name.setFont(name.getFont().deriveFont(Font.BOLD));
    detail.setFont(detail.getFont().deriveFont(Font.PLAIN, 10f));
    preview.setPreferredSize(new Dimension(42, 40));
    JPanel row = new JPanel(new BorderLayout(6, 0));
    JPanel text = new JPanel(new GridLayout(2, 1));
    text.setOpaque(false);
    text.add(name);
    text.add(detail);
    row.add(preview, BorderLayout.WEST);
    row.add(text, BorderLayout.CENTER);
    row.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));
    list.setCellRenderer(
        (rows, entry, index, selected, focus) -> {
          boolean current = active != null && active.place().fid().equals(entry.place().fid());
          row.setBackground(
              current
                  ? new Color(0xDDF2D5)
                  : selected ? rows.getSelectionBackground() : rows.getBackground());
          Color foreground =
              current
                  ? new Color(0x234820)
                  : selected ? rows.getSelectionForeground() : rows.getForeground();
          name.setForeground(foreground);
          detail.setForeground(foreground);
          name.setText(entry.toString());
          detail.setText(entry.place().category());
          preview.setIcon(previews.get(entry.photoId()));
          return row;
        });
    previewTimer.setRepeats(false);
    queue.getViewport().addChangeListener(e -> previewTimer.restart());
    done.setIcon(checkIcon());
    refresh.addActionListener(
        e -> {
          if (scan != null) {
            scan.cancel(true);
            return;
          }
          scan();
        });
    resume.addActionListener(
        e -> {
          Entry selected = list.getSelectedValue();
          String last = Config.getPref().get(PREFIX + "last", "");
          if (selected == null)
            selected =
                pending().stream()
                    .filter(item -> item.place().fid().equals(last))
                    .findFirst()
                    .orElse(null);
          if (selected == null) advance();
          else open(selected);
        });
    previous.addActionListener(
        e -> {
          if (!history.isEmpty()) open(history.pop());
        });
    skip.addActionListener(e -> finish(false));
    done.addActionListener(e -> finish(true));
    undo.addActionListener(
        e -> {
          if (lastReviewed == null) return;
          Config.getPref().put(lastReviewKey, null);
          Entry restore = lastReviewed;
          lastReviewed = null;
          open(restore);
        });
    retrySkipped.addActionListener(
        e -> {
          skipped.clear();
          update();
        });
    for (var control : List.of(missing, tags, reviewed)) control.addActionListener(e -> update());
    order.addActionListener(e -> update());
    username
        .getDocument()
        .addDocumentListener(
            new javax.swing.event.DocumentListener() {
              public void insertUpdate(javax.swing.event.DocumentEvent e) {
                updateContributorStatus();
              }

              public void removeUpdate(javax.swing.event.DocumentEvent e) {
                updateContributorStatus();
              }

              public void changedUpdate(javax.swing.event.DocumentEvent e) {
                updateContributorStatus();
              }
            });
    list.getInputMap().put(KeyStroke.getKeyStroke("ENTER"), "review");
    list.getActionMap()
        .put(
            "review",
            new AbstractAction() {
              @Override
              public void actionPerformed(java.awt.event.ActionEvent e) {
                Entry entry = list.getSelectedValue();
                if (entry != null) open(entry);
              }
            });
    list.addMouseListener(
        new java.awt.event.MouseAdapter() {
          @Override
          public void mouseClicked(java.awt.event.MouseEvent e) {
            int index = list.locationToIndex(e.getPoint());
            if (index >= 0 && list.getCellBounds(index, index).contains(e.getPoint())) {
              open(model.get(index));
            }
          }
        });
    update();
  }

  private static Icon checkIcon() {
    return new ImageProvider("misc/green_check").setSize(16, 16).get();
  }

  private static List<CoverageLayer> layers() {
    return MainApplication.getLayerManager().getLayersOfType(CoverageLayer.class);
  }

  private void scan() {
    if (scan != null || MainApplication.getMap() == null) return;
    var data = MainApplication.getLayerManager().getEditDataSet();
    var map = MainApplication.getMap().mapView;
    if (data == null || data.getDataSourceBounds().isEmpty()) {
      status.setText(tr("Download OSM data first."));
      return;
    }
    var bounds = ReviewBounds.regions(data.getDataSourceBounds());
    if (bounds.isEmpty() || ReviewBounds.exceedsLimit(bounds)) {
      entries = List.of();
      active = null;
      scanned = false;
      update();
      status.setText(
          bounds.isEmpty()
              ? tr("Download OSM data first.")
              : tr("Review area too large. Use a smaller OSM layer."));
      return;
    }
    scannedData = data;
    scannedBounds = bounds;
    origin = map.getRealBounds().getCenter();
    checked = 0;
    failures = 0;
    shuffleSeed = java.util.concurrent.ThreadLocalRandom.current().nextInt();
    skipped.clear();
    history.clear();
    active = null;
    entries = List.of();
    String contributor = appliedContributor;
    scan =
        new SwingWorker<>() {
          private int failed;

          @Override
          protected Void doInBackground() {
            JsonObject cursor = null;
            Set<JsonObject> seenCursors = new HashSet<>();
            Set<String> seenPlaces = new HashSet<>();
            do {
              try {
                var page = load(bounds, contributor, cursor);
                if (isCancelled()) break;
                for (Entry entry : page.entries()) {
                  if (seenPlaces.add(entry.place().fid())) publish(entry);
                }
                cursor = page.cursor();
                if (cursor != null && !seenCursors.add(cursor))
                  throw new java.io.IOException("Repeated review cursor");
                firePropertyChange("checked", null, seenPlaces.size());
              } catch (java.io.IOException | IllegalArgumentException e) {
                failed++;
                break;
              }
            } while (cursor != null && !isCancelled());
            return null;
          }

          @Override
          protected void process(List<Entry> batch) {
            if (scan != this) return;
            var loaded = new ArrayList<>(entries);
            loaded.addAll(batch);
            entries = List.copyOf(loaded);
            update();
          }

          @Override
          protected void done() {
            if (scan != this) return;
            try {
              get();
              failures = failed;
            } catch (java.util.concurrent.CancellationException e) {
              failures = 1;
            } catch (java.util.concurrent.ExecutionException e) {
              failures = 1;
            } catch (InterruptedException e) {
              Thread.currentThread().interrupt();
            } finally {
              scan = null;
              scanned = true;
              update();
            }
          }
        };
    scan.addPropertyChangeListener(
        e -> {
          if ("checked".equals(e.getPropertyName()) && scan == e.getSource()) {
            checked = (Integer) e.getNewValue();
            update();
          }
        });
    update();
    scan.execute();
  }

  private record Page(List<Entry> entries, JsonObject cursor) {}

  private static Page load(List<Bounds> bounds, String contributor, JsonObject cursor)
      throws java.io.IOException {
    var regions = Json.createArrayBuilder();
    for (Bounds area : bounds)
      regions.add(
          Json.createArrayBuilder()
              .add(area.getMinLon())
              .add(area.getMinLat())
              .add(area.getMaxLon())
              .add(area.getMaxLat()));
    var request = Json.createObjectBuilder().add("regions", regions).add("username", contributor);
    if (cursor != null) request.add("cursor", cursor);
    byte[] body = request.build().toString().getBytes(StandardCharsets.UTF_8);
    var response = Place.read(Network.post(Place.BASE + "/review", body, 2_000_000));
    var rows = response.getJsonArray("places");
    if (rows == null || rows.size() > 32 || !response.containsKey("next_cursor"))
      throw new java.io.IOException("Invalid review response");
    List<Entry> result = new ArrayList<>();
    for (var row : rows.getValuesAs(jakarta.json.JsonObject.class)) {
      Place place = Place.parse(row.getJsonObject("place"));
      String photoId = row.getString("photo_id");
      String revision = row.getString("revision");
      if (!place.fid().equals(row.getString("fid"))
          || !photoId.matches("[A-Za-z0-9_-]{1,100}")
          || !revision.matches("[0-9a-f]{64}"))
        throw new java.io.IOException("Invalid review identity");
      List<Suggestion> suggestions = new ArrayList<>();
      for (var tag : row.getJsonArray("tags").getValuesAs(jakarta.json.JsonObject.class)) {
        String evidence = tag.getString("photo_id");
        if (evidence.matches("[A-Za-z0-9_-]{1,100}"))
          suggestions.add(new Suggestion(tag.getString("key"), tag.getString("value"), evidence));
      }
      result.add(new Entry(place, photoId, revision, List.copyOf(suggestions)));
    }
    return new Page(
        result, response.isNull("next_cursor") ? null : response.getJsonObject("next_cursor"));
  }

  private static OsmPrimitive linkedObject(Place place, DataSet data) {
    if (data == null || place.osmId().isBlank()) return null;
    var object =
        data.getPrimitiveById(
            org.openstreetmap.josm.data.osm.SimplePrimitiveId.fromString(place.osmId()));
    return object != null && object.isUsable() ? object : null;
  }

  private static Map<String, OsmPrimitive> mappedPlaces(DataSet data) {
    if (data == null) return Map.of();
    Map<String, OsmPrimitive> mapped = new HashMap<>();
    Set<String> ambiguous = new HashSet<>();
    for (var object : data.allPrimitives()) {
      if (!object.isUsable()) continue;
      for (String key : List.of("ref:fotoshi", "fotoshi:feature", "fotoshi:place")) {
        String value = object.get(key);
        if (value == null) continue;
        for (String id : value.split(";")) {
          String fid = id.strip();
          if (fid.isEmpty()) continue;
          var previous = mapped.putIfAbsent(fid, object);
          if (previous != null && previous != object) ambiguous.add(fid);
        }
      }
    }
    ambiguous.forEach(mapped::remove);
    return mapped;
  }

  private OsmPrimitive localObject(Place place) {
    return place.osmId().isBlank() ? mapped.get(place.fid()) : linkedObject(place, reviewData);
  }

  private void loadVisiblePreview() {
    if (!isShowing() || previewLoad != null) return;
    int first = list.getFirstVisibleIndex();
    int last = list.getLastVisibleIndex();
    if (first < 0 || last < first) return;
    for (int index = first; index <= last && index < model.size(); index++) {
      String id = model.get(index).photoId();
      if (previews.containsKey(id)) continue;
      previewLoad =
          new SwingWorker<>() {
            @Override
            protected Icon doInBackground() throws Exception {
              String url = Photo.publicUrl("https://cdn.fotoshi.com/thumbnails/" + id + ".jpeg");
              var image = PhotoViewer.decodeImage(Network.get(url, null, 500_000));
              var frame = PhotoCanvas.imageBounds(42, 40, image.getWidth(), image.getHeight());
              var scaled =
                  new java.awt.image.BufferedImage(
                      42, 40, java.awt.image.BufferedImage.TYPE_INT_ARGB);
              var graphics = scaled.createGraphics();
              try {
                graphics.setRenderingHint(
                    RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                graphics.drawImage(
                    image,
                    (int) frame.x,
                    (int) frame.y,
                    (int) frame.width,
                    (int) frame.height,
                    null);
              } finally {
                graphics.dispose();
                image.flush();
              }
              return new ImageIcon(scaled);
            }

            @Override
            protected void done() {
              if (previewLoad != this) return;
              previewLoad = null;
              Icon icon = null;
              try {
                icon = get();
              } catch (java.util.concurrent.ExecutionException
                  | java.util.concurrent.CancellationException e) {
                // Leave the slot empty if the public thumbnail is unavailable.
              } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
              }
              previews.put(id, icon);
              if (previews.size() > 128) previews.remove(previews.keySet().iterator().next());
              list.repaint();
              previewTimer.restart();
            }
          };
      previewLoad.execute();
      return;
    }
  }

  private boolean eligible(Entry entry) {
    var object = localObject(entry.place());
    if (object == null) return missing.isSelected() && entry.place().osmId().isBlank();
    return tags.isSelected()
        && entry.tags().stream()
            .anyMatch(item -> !Objects.equals(object.get(item.key()), item.value()));
  }

  private String enteredContributor() {
    return username.getText().strip().replaceFirst("^@", "");
  }

  private void updateContributorStatus() {
    String message;
    if (!enteredContributor().equalsIgnoreCase(appliedContributor))
      message = tr("Press Apply or Enter to use this filter.");
    else if (appliedContributor.isEmpty()) message = tr("All users");
    else {
      long matches = entries.size();
      String name = "@" + appliedContributor;
      if (matches > 0) message = tr("{0} applied. Matching places checked: {1}", name, matches);
      else if (scan != null || !scanned) message = tr("{0} applied. Waiting for results.", name);
      else if (failures > 0)
        message = tr("No matches for {0} in checked places. Scan incomplete.", name);
      else message = tr("No matches for {0} in this area.", name);
    }
    contributorStatus.setText(message);
  }

  private String reviewKey(Entry entry) {
    String handle = appliedContributor.toLowerCase(Locale.ROOT);
    return PREFIX
        + entry.place().fid()
        + (handle.isEmpty()
            ? ""
            : "."
                + Base64.getUrlEncoder()
                    .withoutPadding()
                    .encodeToString(handle.getBytes(StandardCharsets.UTF_8)));
  }

  private boolean isReviewed(Entry entry) {
    String fingerprint = entry.revision();
    return Config.getPref().get(PREFIX + entry.place().fid(), "").equals(fingerprint)
        || Config.getPref().get(reviewKey(entry), "").equals(fingerprint);
  }

  private List<Entry> pending() {
    reviewData = MainApplication.getLayerManager().getEditDataSet();
    mapped = mappedPlaces(reviewData);
    var stream =
        entries.stream()
            .filter(this::eligible)
            .filter(entry -> !isReviewed(entry) && !skipped.contains(entry.place().fid()));
    if (order.getSelectedIndex() == 0 && origin != null)
      stream =
          stream.sorted(
              Comparator.comparingDouble(
                  entry -> origin.greatCircleDistance(entry.place().location())));
    else if (order.getSelectedIndex() == 2)
      stream =
          stream.sorted(
              Comparator.comparingLong(
                  entry ->
                      new SplittableRandom(shuffleSeed ^ entry.place().fid().hashCode())
                          .nextLong()));
    return stream.toList();
  }

  private void open(Entry entry) {
    var layer = layers().stream().filter(CoverageLayer::isVisible).findFirst().orElse(null);
    if (layer == null || MainApplication.getMap() == null) return;
    active = entry;
    Config.getPref().put(PREFIX + "last", entry.place().fid());
    var object = linkedObject(entry.place(), MainApplication.getLayerManager().getEditDataSet());
    String photoId =
        object == null
            ? entry.photoId()
            : entry.tags().stream()
                .filter(item -> !Objects.equals(object.get(item.key()), item.value()))
                .map(Suggestion::photoId)
                .findFirst()
                .orElse(entry.photoId());
    layer.highlight(entry.place());
    showPhoto.accept(entry.place(), photoId);
    ZoomActions.place(entry.place());
    update();
    list.ensureIndexIsVisible(model.indexOf(entry));
  }

  private void advance() {
    var next = pending();
    if (next.isEmpty()) {
      active = null;
      update();
    } else open(next.getFirst());
  }

  private void finish(boolean mark) {
    if (active == null || !active.place().fid().equals(selectedPlace.get())) return;
    history.push(active);
    if (mark) {
      lastReviewKey = reviewKey(active);
      Config.getPref().put(lastReviewKey, active.revision());
      lastReviewed = active;
    } else skipped.add(active.place().fid());
    advance();
  }

  private void update() {
    boolean inPlace = active != null;
    resume.setVisible(!inPlace);
    navigation.setVisible(inPlace);
    previous.setEnabled(!history.isEmpty());
    done.setVisible(inPlace);
    done.setEnabled(inPlace && !isReviewed(active));
    undo.setVisible(lastReviewed != null);
    refresh.setText(scan == null ? tr("Rescan area") : tr("Stop scan"));
    retrySkipped.setVisible(!skipped.isEmpty());
    List<Entry> pending = pending();
    String last = Config.getPref().get(PREFIX + "last", "");
    resume.setText(
        pending.stream().anyMatch(entry -> entry.place().fid().equals(last))
            ? tr("Resume review")
            : tr("Start review"));
    resume.setEnabled(!pending.isEmpty());
    Entry selected = list.getSelectedValue();
    model.clear();
    pending.forEach(model::addElement);
    if (reviewed.isSelected()) entries.stream().filter(this::isReviewed).forEach(model::addElement);
    if (inPlace && !model.contains(active)) model.add(0, active);
    if (inPlace) list.setSelectedValue(active, false);
    else if (selected != null) list.setSelectedValue(selected, false);
    status.setText(
        scan != null
            ? tr("Scanning… {0} checked", checked)
            : !scanned
                ? tr("Waiting for places…")
                : failures > 0
                    ? tr("Scan incomplete. {0} pending", pending.size())
                    : tr("{0} pending, {1} skipped", pending.size(), skipped.size()));
    previewTimer.restart();
    updateContributorStatus();
    revalidate();
  }

  void selectionChanged() {
    if (active != null && !active.place().fid().equals(selectedPlace.get())) {
      active = null;
      update();
    }
  }

  void showQueue() {
    update();
    setVisible(true);
    var data = MainApplication.getLayerManager().getEditDataSet();
    if (scan == null
        && (!scanned
            || data == null
            || scannedData != data
            || !scannedBounds.equals(ReviewBounds.regions(data.getDataSourceBounds())))) scan();
  }

  void close() {
    previewTimer.stop();
    var loading = previewLoad;
    previewLoad = null;
    if (loading != null) loading.cancel(true);
    var running = scan;
    scan = null;
    if (running != null) running.cancel(true);
  }
}
