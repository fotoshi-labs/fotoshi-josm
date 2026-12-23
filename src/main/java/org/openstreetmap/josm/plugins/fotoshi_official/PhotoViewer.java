// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import static org.openstreetmap.josm.tools.I18n.tr;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.List;
import java.util.concurrent.*;
import javax.imageio.*;
import javax.imageio.stream.ImageInputStream;
import javax.swing.*;
import org.openstreetmap.josm.data.osm.OsmPrimitive;
import org.openstreetmap.josm.gui.MainApplication;
import org.openstreetmap.josm.tools.ImageProvider;

/** One reusable native viewer; no full-resolution/disk cache and no implicit tag edits. */
final class PhotoViewer {
  private JDialog dialog;
  private final ViewerDock dock;
  private final PresetLabel category = new PresetLabel();
  private final PhotoTagLookup taggedLookup = new PhotoTagLookup();
  private final JComboBox<String> taggedPhotos = new JComboBox<>();
  private OsmPrimitive taggedTarget;
  private List<String> taggedIds = List.of();
  private boolean configuringTaggedPhotos;
  private boolean resolvingTaggedPhoto;
  private final MappingPanel mapping =
      new MappingPanel(() -> this.selectedPlace, () -> this.selectedPhoto);
  private FullPhotoView fullPhoto;
  private final JButton cancelCrop = new ViewerButton(tr("Cancel"));
  private boolean cropping;
  private final Icon addedCheck = new ImageProvider("misc/green_check").setSize(14, 14).get();
  private final JButton detail = new ViewerButton(tr("Load more detail"));
  private final JButton enlarge = new ViewerButton(tr("Enlarge photo"));
  private final JButton dockButton = new ViewerButton(tr("Dock viewer"));
  private final JToggleButton simplifyMap = new ViewerToggleButton();
  final PhotoCanvas canvas = new PhotoCanvas();
  private final JLabel title = PlainText.label();
  private final JLabel osmStatus = PlainText.label();
  private final JTextField credit = new JTextField();
  private final JButton photographer = new JButton();
  private final JLabel notice = new JLabel(tr("Select a photographed object on the map"));
  private final JTextField gers = new JTextField();
  private final JLabel galleryCount = new JLabel(" ");
  private final GalleryFilterButton photoFilter = new GalleryFilterButton();
  private final JLabel filterStatus = PlainText.label();
  private final ExecutorService filterWorker =
      Executors.newSingleThreadExecutor(
          r -> {
            Thread thread = new Thread(r, "fotoshi-gallery-filter");
            thread.setDaemon(true);
            return thread;
          });
  private Future<?> pendingFilter;
  private long filterGeneration;
  private GalleryLoader.Complete completeGallery;
  private java.util.Set<String> appliedFilters = java.util.Set.of();
  private final JButton zoomPlace = new ViewerButton(tr("Zoom to place")),
      zoomPhoto = new ViewerButton(tr("Zoom to photo"));
  private final JPanel strip = new JPanel(new ThumbnailLayout());
  private final JButton
      ocr =
          new ViewerButton(tr("Extract text")) {
            @Override
            protected Color fill() {
              return cropping ? new Color(0xFFAD60) : super.fill();
            }
          },
      report = new ViewerButton(tr("Report…")),
      open = new ViewerButton(tr("Open on Fotoshi web"));
  private final ExecutorService worker =
      new ThreadPoolExecutor(
          1,
          1,
          0,
          TimeUnit.MILLISECONDS,
          new ArrayBlockingQueue<>(8),
          r -> {
            Thread t = new Thread(r, "fotoshi-photo");
            t.setDaemon(true);
            return t;
          },
          new ThreadPoolExecutor.DiscardOldestPolicy());
  private final ExecutorService thumbnails =
      new ThreadPoolExecutor(
          2,
          2,
          0,
          TimeUnit.MILLISECONDS,
          new ArrayBlockingQueue<>(10),
          r -> {
            Thread t = new Thread(r, "fotoshi-thumbnail");
            t.setDaemon(true);
            return t;
          },
          new ThreadPoolExecutor.DiscardOldestPolicy());
  private final ReviewPanel reviewPanel = new ReviewPanel(this::photo, this::selectedPlaceId);
  private final GalleryLoader loader = new GalleryLoader();
  private long galleryEpoch;
  private Future<?> pending;
  private long generation;
  private boolean disposed;
  private Runnable retry;
  private final JButton reload = new ViewerButton(tr("Reload"));
  private Photo selectedPhoto;
  private String selectedId;
  private String selectedWebsite;
  private Place selectedPlace;
  private List<Photo> gallery = List.of();
  private int galleryStart;
  private int galleryOffset;
  private String currentCursor = "";
  private String nextCursor = "";
  private final GalleryHistory history = new GalleryHistory();
  private final ExecutorService textWorker =
      new ThreadPoolExecutor(
          1,
          1,
          0,
          TimeUnit.MILLISECONDS,
          new ArrayBlockingQueue<>(1),
          r -> {
            Thread thread = new Thread(r, "fotoshi-text");
            thread.setDaemon(true);
            return thread;
          },
          new ThreadPoolExecutor.DiscardOldestPolicy());
  private Future<?> pendingText;
  private long textGeneration;
  private OcrTextPanel textResult;
  private JDialog textDialog;
  private java.util.function.Consumer<PhotoPositions.Gallery> photoPositions = update -> {};

  void onPhotoPositions(java.util.function.Consumer<PhotoPositions.Gallery> listener) {
    photoPositions = listener;
  }

  PhotoPositions.Gallery photoPositions() {
    return new PhotoPositions.Gallery(selectedPlace, gallery, selectedId);
  }

  boolean cancelTaggedSelection() {
    boolean wasTagged = taggedTarget != null;
    if (resolvingTaggedPhoto || wasTagged && selectedPhoto == null) cancel();
    taggedTarget = null;
    taggedIds = List.of();
    taggedPhotos.setVisible(false);
    return wasTagged;
  }

  void taggedPhotos(OsmPrimitive target, List<String> ids) {
    if (target == taggedTarget && ids.equals(taggedIds)) return;
    cancelTaggedSelection();
    taggedTarget = target;
    taggedIds = List.copyOf(ids);
    configuringTaggedPhotos = true;
    taggedPhotos.setModel(new DefaultComboBoxModel<>(ids.toArray(String[]::new)));
    taggedPhotos.setVisible(ids.size() > 1);
    configuringTaggedPhotos = false;
    lookupTaggedPhoto(ids.getFirst());
  }

  private void lookupTaggedPhoto(String photoId) {
    if (taggedTarget == null || !taggedIds.contains(photoId)) return;
    taggedPhotos.setToolTipText(tr("Tagged photos") + " | " + photoId);
    if (selectedPlace != null && gallery.stream().anyMatch(photo -> photo.id().equals(photoId))) {
      openPhoto(selectedPlace, photoId);
      mapping.refresh();
      return;
    }
    cancel();
    cancelText();
    filterGeneration++;
    galleryEpoch++;
    if (pendingFilter != null) pendingFilter.cancel(true);
    completeGallery = null;
    selectedPlace = null;
    selectedPhoto = null;
    selectedId = null;
    selectedWebsite = null;
    gallery = List.of();
    photoPositions.accept(photoPositions());
    strip.removeAll();
    strip.revalidate();
    strip.repaint();
    mapping.setVisible(false);
    title.setText(tr("Photographed objects"));
    title.setVisible(true);
    notice.setVisible(false);
    category.setText("");
    osmStatus.setVisible(false);
    credit.setText(" ");
    photographer.setVisible(false);
    galleryCount.setText(" ");
    open.setEnabled(false);
    report.setEnabled(false);
    zoomPlace.setEnabled(false);
    zoomPhoto.setEnabled(false);
    photoFilter.configure(PhotoFilters.bundled(), false);
    filterStatus.setVisible(false);
    reload.setVisible(false);
    canvas.setPlaceholder(tr("Loading this place''s photos…"));
    show();
    long request = generation;
    resolvingTaggedPhoto = true;
    retry =
        () -> {
          taggedLookup.forget(photoId);
          lookupTaggedPhoto(photoId);
        };
    pending =
        worker.submit(
            () -> {
              try {
                var place = taggedLookup.resolve(photoId);
                SwingUtilities.invokeLater(
                    () -> {
                      if (disposed || request != generation) return;
                      resolvingTaggedPhoto = false;
                      if (place.isPresent()) openPhoto(place.get(), photoId);
                      else error(request, tr("Tagged photo unavailable"));
                    });
              } catch (Exception failure) {
                SwingUtilities.invokeLater(
                    () -> {
                      if (disposed || request != generation) return;
                      resolvingTaggedPhoto = false;
                      error(
                          request,
                          tr("This place''s photos are unavailable. Use Reload when ready."));
                    });
              }
            });
  }

  void photo(Place place, String photoId) {
    boolean wasTagged = cancelTaggedSelection();
    if (wasTagged
        && selectedPlace != null
        && selectedPlace.fid().equals(place.fid())
        && !gallery.isEmpty()) {
      mapping.setVisible(true);
      mapping.refresh();
    }
    openPhoto(place, photoId);
  }

  private void openPhoto(Place place, String photoId) {
    if (selectedPlace != null && selectedPlace.fid().equals(place.fid())) {
      for (Photo photo : gallery)
        if (photo.id().equals(photoId)) {
          if (!photoId.equals(selectedId)) {
            int start = (gallery.indexOf(photo) / 5) * 5;
            if (start != galleryStart) {
              galleryStart = start;
              galleryPage();
            }
            display(photo);
          }
          show();
          return;
        }
    }
    history.reset();
    loadPlace(place, photoId, "", 0, 0);
  }

  PhotoViewer() {
    mapping.onRefresh(
        target -> {
          refreshReferenceHeading();
          refreshOsmStatus(target);
          if (taggedTarget != null)
            mapping.setVisible(target == taggedTarget && !gallery.isEmpty());
        });
    title.setText(tr("Photographed objects"));
    JPanel content = new ViewerContent(canvas);
    content.setBorder(BorderFactory.createEmptyBorder(14, 14, 14, 14));
    JPanel heading = new JPanel();
    heading.setLayout(new BoxLayout(heading, BoxLayout.Y_AXIS));
    title.setFont(title.getFont().deriveFont(Font.BOLD, 14));
    title.setAlignmentX(Component.LEFT_ALIGNMENT);
    notice.setAlignmentX(Component.LEFT_ALIGNMENT);
    category.setAlignmentX(Component.LEFT_ALIGNMENT);
    JLabel brand = new JLabel(tr("Fotoshi | Place Photos"));
    brand.setIcon(new org.openstreetmap.josm.tools.ImageProvider("fotoshi").setSize(18, 18).get());
    brand.setIconTextGap(8);
    brand.setFont(brand.getFont().deriveFont(Font.BOLD));
    brand.setAlignmentX(Component.LEFT_ALIGNMENT);
    brand.setBorder(
        BorderFactory.createCompoundBorder(
            BorderFactory.createMatteBorder(0, 0, 2, 0, new Color(0xFF7900)),
            BorderFactory.createEmptyBorder(0, 0, 8, 0)));
    brand.setMaximumSize(new Dimension(Integer.MAX_VALUE, brand.getPreferredSize().height));
    JPanel modes = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
    JToggleButton exploreMode = new ViewerToggleButton();
    exploreMode.setText(tr("Explore"));
    exploreMode.setIcon(
        new org.openstreetmap.josm.tools.ImageProvider("dialogs/search").setSize(16, 16).get());
    JToggleButton reviewMode = new ViewerToggleButton();
    reviewMode.setText(tr("Review"));
    reviewMode.setIcon(
        new org.openstreetmap.josm.tools.ImageProvider("dialogs/validator").setSize(16, 16).get());
    ButtonGroup modeGroup = new ButtonGroup();
    modeGroup.add(exploreMode);
    modeGroup.add(reviewMode);
    exploreMode.setSelected(true);
    modes.add(exploreMode);
    modes.add(reviewMode);
    JPanel header = new JPanel(new BorderLayout());
    header.setAlignmentX(Component.LEFT_ALIGNMENT);
    header.add(brand, BorderLayout.CENTER);
    header.add(modes, BorderLayout.EAST);
    heading.add(header);
    canvas.showWelcome(reviewMode::doClick);
    Component brandGap = Box.createVerticalStrut(6);
    heading.add(brandGap);
    heading.add(title);
    category.setEditable(false);
    category.setOpaque(false);
    heading.add(category);
    osmStatus.setAlignmentX(Component.LEFT_ALIGNMENT);
    osmStatus.setBorder(BorderFactory.createEmptyBorder(2, 5, 2, 5));
    osmStatus.setVisible(false);
    heading.add(osmStatus);
    heading.add(notice);
    taggedPhotos.setAlignmentX(Component.LEFT_ALIGNMENT);
    taggedPhotos.setMaximumSize(
        new Dimension(Integer.MAX_VALUE, taggedPhotos.getPreferredSize().height));
    taggedPhotos.setRenderer(
        new DefaultListCellRenderer() {
          @Override
          public Component getListCellRendererComponent(
              JList<?> list, Object value, int index, boolean selected, boolean focus) {
            int position = index < 0 ? taggedPhotos.getSelectedIndex() : index;
            String label =
                position < 0
                    ? tr("Tagged photos")
                    : index < 0
                        ? tr("Tagged photos")
                            + " "
                            + (position + 1)
                            + "/"
                            + taggedPhotos.getItemCount()
                        : tr("Photo {0} of {1}", position + 1, taggedPhotos.getItemCount())
                            + " | "
                            + value;
            return super.getListCellRendererComponent(list, label, index, selected, focus);
          }
        });
    taggedPhotos.setToolTipText(tr("Tagged photos"));
    taggedPhotos.getAccessibleContext().setAccessibleName(tr("Tagged photos"));
    taggedPhotos.setVisible(false);
    taggedPhotos.addActionListener(
        e -> {
          if (!configuringTaggedPhotos && taggedPhotos.getSelectedItem() instanceof String id)
            lookupTaggedPhoto(id);
        });
    heading.add(taggedPhotos);
    notice.setVisible(false);
    gers.setAlignmentX(Component.LEFT_ALIGNMENT);
    gers.setEditable(false);
    gers.setOpaque(false);
    gers.setBorder(null);
    gers.setFont(
        notice.getFont().deriveFont(Font.PLAIN, Math.max(10f, notice.getFont().getSize2D() - 1f)));
    gers.setMaximumSize(new Dimension(Integer.MAX_VALUE, gers.getPreferredSize().height));
    gers.setVisible(false);

    content.add(heading, BorderLayout.NORTH);
    content.add(canvas, BorderLayout.CENTER);
    JPanel bottom = new JPanel(new BorderLayout(0, 8));
    JPanel galleryPanel = new JPanel(new BorderLayout(0, 3));
    credit.setEditable(false);
    credit.setOpaque(false);
    credit.setBorder(null);
    credit.setFont(
        notice.getFont().deriveFont(Font.PLAIN, Math.max(10f, notice.getFont().getSize2D() - 1f)));
    credit.setHorizontalAlignment(JTextField.LEFT);
    photographer.putClientProperty("html.disable", true);
    photographer.setContentAreaFilled(false);
    photographer.setBorder(BorderFactory.createEmptyBorder());
    photographer.setFont(
        credit
            .getFont()
            .deriveFont(
                java.util.Map.of(
                    java.awt.font.TextAttribute.UNDERLINE,
                    java.awt.font.TextAttribute.UNDERLINE_ON)));
    photographer.setForeground(new Color(0x2767AC));
    photographer.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    photographer.setVisible(false);
    photographer.addActionListener(
        e -> {
          if (selectedPhoto != null && !selectedPhoto.profileUrl().isEmpty())
            org.openstreetmap.josm.tools.OpenBrowser.displayUrl(selectedPhoto.profileUrl());
        });
    JPanel attribution = new JPanel(new BorderLayout(3, 0));
    attribution.add(photographer, BorderLayout.WEST);
    attribution.add(credit, BorderLayout.CENTER);
    JPanel creditRow = new JPanel(new BorderLayout(8, 0));
    creditRow.add(attribution, BorderLayout.CENTER);
    galleryCount.setFont(credit.getFont());
    galleryCount.setIcon(new GalleryFilterButton.CameraIcon());
    JPanel galleryTools = new JPanel(new FlowLayout(FlowLayout.RIGHT, 5, 0));
    galleryTools.add(galleryCount);
    canvas.setOverlayAction(photoFilter);
    photoFilter.onChange(this::filterGallery);
    creditRow.add(galleryTools, BorderLayout.EAST);
    galleryPanel.add(creditRow, BorderLayout.NORTH);
    galleryPanel.add(strip, BorderLayout.CENTER);
    filterStatus.setVisible(false);
    galleryPanel.add(filterStatus, BorderLayout.SOUTH);

    bottom.add(galleryPanel, BorderLayout.NORTH);
    enlarge.setEnabled(false);
    enlarge.setIcon(new org.openstreetmap.josm.tools.ImageProvider("fullscreen").get());
    enlarge.setToolTipText(
        tr("View this photo full-screen; double-click the photo to open, Esc to return"));
    enlarge.addActionListener(e -> enlargePhoto());
    canvas.onEnlarge(this::enlargePhoto);
    detail.setEnabled(false);
    detail.addActionListener(e -> loadDetail());
    mapping.onEvidence((p, id) -> photo(p, id));
    reload.setVisible(false);
    reload.setToolTipText(tr("Reload this place''s photo data after a loading failure"));
    reload.addActionListener(
        e -> {
          if (retry != null) retry.run();
        });
    var wireframe = MainApplication.getMenu().wireFrameToggleAction;
    simplifyMap.setAction(wireframe);
    simplifyMap.setIcon(null);
    wireframe.addButtonModel(simplifyMap.getModel());
    String shortcut = wireframe.getShortcut().getKeyText();
    simplifyMap.setText(
        shortcut.isBlank() ? tr("Simplify map") : tr("Simplify map ({0})", shortcut));
    simplifyMap.setToolTipText(
        tr(
            "Toggle JOSM Wireframe View: hide styled fills and map icons; keep Fotoshi coverage"
                + " visible"));
    // Reuse the native shortcut while this modeless photo window has focus too.
    var key = wireframe.getShortcut().getKeyStroke();
    if (key != null) {
      content
          .getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
          .put(key, "fotoshi-wireframe");
      content.getActionMap().put("fotoshi-wireframe", wireframe);
    }
    JPanel controls = new JPanel(new BorderLayout(0, 6));
    JPanel top = new JPanel(new BorderLayout(0, 6));
    cancelCrop.setVisible(false);
    top.add(new ViewerActions(3, enlarge, detail, cancelCrop, ocr), BorderLayout.NORTH);
    top.add(new ViewerActions(2, zoomPlace, zoomPhoto), BorderLayout.CENTER);
    controls.add(top, BorderLayout.NORTH);
    controls.add(mapping, BorderLayout.CENTER);
    JPanel last = new JPanel(new BorderLayout(0, 6));
    last.add(new ViewerActions(2, report, open), BorderLayout.NORTH);
    last.add(new ViewerActions(2, simplifyMap, dockButton, reload), BorderLayout.CENTER);
    controls.add(last, BorderLayout.SOUTH);
    bottom.add(controls, BorderLayout.SOUTH);
    content.add(bottom, BorderLayout.SOUTH);
    zoomPlace.setEnabled(false);
    zoomPhoto.setEnabled(false);
    zoomPlace.setToolTipText(
        tr("Fit the loaded OSM line or polygon; otherwise centre on the place"));
    zoomPhoto.setToolTipText(
        tr("Centre on this photo''s recorded location; positional accuracy varies"));
    zoomPlace.addActionListener(
        e -> {
          if (selectedPlace != null) ZoomActions.place(selectedPlace);
        });
    zoomPhoto.addActionListener(
        e -> {
          if (selectedPhoto != null) ZoomActions.point(selectedPhoto.location());
        });
    JScrollPane scroll = new JScrollPane(content);
    scroll.setBorder(null);
    scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
    reviewPanel.setMinimumSize(new Dimension(156, 0));
    reviewPanel.setPreferredSize(new Dimension(204, 0));
    JPanel workspace = new JPanel(new BorderLayout());
    workspace.add(scroll);
    dock = new ViewerDock(workspace);
    exploreMode.addActionListener(
        e -> {
          if (selectedPlace == null) canvas.showWelcome(reviewMode::doClick);
          workspace.removeAll();
          workspace.add(scroll);
          workspace.revalidate();
          workspace.repaint();
        });
    reviewMode.addActionListener(
        e -> {
          if (reviewPanel.isShowing()) return;
          JDialog window = dock.window();
          if (window != null && window.getWidth() < 680) {
            Rectangle screen = window.getGraphicsConfiguration().getBounds();
            int width = Math.min(680, screen.width);
            window.setBounds(
                Math.max(screen.x, Math.min(window.getX(), screen.x + screen.width - width)),
                window.getY(),
                width,
                window.getHeight());
          }
          workspace.removeAll();
          scroll.setMinimumSize(new Dimension(180, 0));
          JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, scroll, reviewPanel);
          split.setBorder(null);
          split.setResizeWeight(1);
          workspace.add(split);
          workspace.revalidate();
          workspace.repaint();
          SwingUtilities.invokeLater(
              () -> {
                if (split.isShowing())
                  split.setDividerLocation(
                      Math.max(180, split.getWidth() - split.getDividerSize() - 204));
              });
          reviewPanel.showQueue();
          if (selectedPlace == null) canvas.showWelcome(null);
        });
    dockButton.addActionListener(e -> dock.dockViewer());
    dockButton.setToolTipText(
        tr("Move photos into JOSM’s side panel. Use its title bar to detach again."));
    content.addHierarchyListener(
        e -> {
          boolean floating = SwingUtilities.getWindowAncestor(content) instanceof JDialog;
          dockButton.setVisible(floating);
          // The native dock title already carries our logo and name.
          brand.setVisible(floating);
          brandGap.setVisible(floating);
        });
    ocr.setEnabled(false);
    report.setEnabled(false);
    open.setEnabled(false);
    ocr.setIcon(new ImageProvider("presets/misc/note_annotation").setSize(16, 16).get());
    ocr.addActionListener(
        e -> {
          if (cropping) extractText();
          else if (canvas.hasImage()) setCropMode(true);
        });
    cancelCrop.addActionListener(e -> setCropMode(false));
    canvas.onCropChanged(() -> ocr.setEnabled(cropping && canvas.crop() != null));
    report.setToolTipText(tr("Open the selected photo or place with its report dialog on Fotoshi"));
    report.addActionListener(
        e -> {
          String photoId = selectedId, website = selectedWebsite;
          Place reportPlace = selectedPlace;
          JPopupMenu choices = new JPopupMenu();
          JMenuItem photo = new JMenuItem(tr("Report photo…"));
          photo.setEnabled(photoId != null && website != null && !website.isBlank());
          photo.addActionListener(
              event ->
                  org.openstreetmap.josm.tools.OpenBrowser.displayUrl(
                      ReportLinks.photo(website, photoId)));
          choices.add(photo);
          JMenuItem place = new JMenuItem(tr("Report place…"));
          place.setEnabled(reportPlace != null);
          place.addActionListener(
              event ->
                  org.openstreetmap.josm.tools.OpenBrowser.displayUrl(
                      ReportLinks.place(reportPlace.fid())));
          choices.add(place);
          choices.show(report, 0, report.getHeight());
        });
    open.setToolTipText(tr("Open the selected photo on Fotoshi"));
    open.addActionListener(
        e -> {
          if (selectedWebsite != null && !selectedWebsite.isBlank())
            org.openstreetmap.josm.tools.OpenBrowser.displayUrl(selectedWebsite);
        });
  }

  private void enlargePhoto() {
    if (!canvas.hasImage()) return;
    if (fullPhoto != null) fullPhoto.dispose();
    fullPhoto =
        new FullPhotoView(
            canvas, canvas.image(), selectedPhoto == null ? "" : selectedPhoto.compactMetadata());
    fullPhoto.setVisible(true);
  }

  void show() {
    dock.open();
    dialog = dock.window();
  }

  private void sourceDetails(Place place) {
    notice.setVisible(false);
    gers.setVisible(false);
  }

  void message(String message) {
    notice.setText(message);
    notice.setVisible(true);
  }

  String selectedPlaceId() {
    return selectedPlace == null ? "" : selectedPlace.fid();
  }

  String displayedPhotoId() {
    return selectedId;
  }

  private Place headingPlace;
  private org.openstreetmap.josm.data.osm.OsmPrimitive headingObject;
  private java.util.Map<String, String> headingTags = java.util.Map.of();

  private void refreshOsmStatus(org.openstreetmap.josm.data.osm.OsmPrimitive target) {
    osmStatus.setVisible(selectedPlace != null);
    if (selectedPlace == null) return;
    String id = selectedPlace.osmId();
    boolean unlinked = id.isBlank() && target == null;
    boolean added = id.isBlank() && target != null && target.isNew();
    osmStatus.setIcon(added ? addedCheck : null);
    if (unlinked) {
      osmStatus.setText(tr("No OSM link"));
    } else if (added) {
      osmStatus.setText(tr("Added in JOSM"));
    } else {
      osmStatus.setText(tr("OSM {0}", id.isBlank() ? target.getPrimitiveId() : id));
    }
    osmStatus.setOpaque(unlinked);
    osmStatus.setBackground(new Color(0xFFF1D6));
    osmStatus.setForeground(
        unlinked
            ? new Color(0x693B0B)
            : added
                ? (UIManager.getColor("Label.foreground").getRed() > 140
                    ? new Color(0x8ADD90)
                    : new Color(0x267134))
                : UIManager.getColor("Label.foreground"));
  }

  private void refreshReferenceHeading() {
    if (selectedPlace == null) return;
    var object =
        ReferenceTags.object(selectedPlace, MainApplication.getLayerManager().getEditDataSet());
    var tags = ReferenceTags.tags(selectedPlace, object);
    if (headingPlace == selectedPlace && headingObject == object && headingTags.equals(tags))
      return;
    headingPlace = selectedPlace;
    headingObject = object;
    headingTags = java.util.Map.copyOf(tags);
    Place display = ReferenceTags.display(selectedPlace, object);
    title.setText(display.name());
    title.setVisible(!display.name().isBlank() && !display.name().equals(display.category()));
    title.setToolTipText(PlainText.tooltip(display.name()));
    String identities =
        (!selectedPlace.osmId().isBlank()
                ? "OSM " + selectedPlace.osmId() + " · "
                : selectedPlace.sourceLabel() + " · ")
            + "Fotoshi "
            + selectedPlace.fid()
            + (selectedPlace.overtureId().isBlank() ? "" : " · GERS " + selectedPlace.overtureId());
    String source =
        selectedPlace.source() == Place.Source.OSM
            ? selectedPlace.sourceLabel()
            : selectedPlace.source() == Place.Source.OVERTURE ? tr("Overture") : tr("Fotoshi");
    category.place(display, tr("Source: {0}", source));
    category.setToolTipText(PlainText.tooltip(identities));
  }

  void place(Place place) {
    cancelTaggedSelection();
    history.reset();
    loadPlace(place, null, "", 0, 0);
  }

  private static Photo firstLinkedPhoto(Place place, List<Photo> gallery) {
    var object =
        place.osmId().isEmpty()
            ? null
            : ReferenceTags.object(place, MainApplication.getLayerManager().getEditDataSet());
    if (object != null)
      for (String key : List.of("fotoshi", "fotoshi:photo", "image:fotoshi")) {
        String links = object.get(key);
        if (links != null)
          for (String link : links.split(";"))
            for (Photo photo : gallery) if (photo.id().equals(link.strip())) return photo;
      }
    return gallery.getFirst();
  }

  private void loadPlace(Place place, String preferredPhotoId) {
    loadPlace(place, preferredPhotoId, currentCursor, galleryOffset, galleryStart);
  }

  private void loadPlace(
      Place place, String preferredPhotoId, String cursor, int offset, int start) {
    cancel();
    cancelText();
    filterGeneration++;
    if (pendingFilter != null) pendingFilter.cancel(true);
    completeGallery = null;
    photoFilter.configure(PhotoFilters.bundled(), false);
    filterStatus.setVisible(false);
    ocr.setEnabled(false);
    currentCursor = cursor;
    nextCursor = "";
    galleryOffset = offset;
    long request = generation;
    galleryEpoch++;
    reload.setVisible(false);
    selectedPlace = place;
    if (VectorDiscovery.enabled()) mapping.setVisible(false);
    reviewPanel.selectionChanged();
    selectedPhoto = null;
    zoomPlace.setEnabled(true);
    zoomPhoto.setEnabled(false);
    galleryCount.setText(" ");
    selectedId = null;
    selectedWebsite = null;
    gallery = List.of();
    photoPositions.accept(photoPositions());
    galleryStart = 0;
    strip.removeAll();
    strip.revalidate();
    strip.repaint();
    open.setEnabled(false);
    report.setEnabled(true);
    refreshReferenceHeading();
    mapping.refresh();
    title.setForeground(UIManager.getColor("Label.foreground"));
    credit.setText(" ");
    photographer.setVisible(false);
    credit.setToolTipText(null);
    canvas.setPlaceholder(tr("Loading this place''s photos…"));
    sourceDetails(place);
    show();
    retry =
        taggedTarget != null && preferredPhotoId != null
            ? () -> {
              taggedLookup.forget(preferredPhotoId);
              lookupTaggedPhoto(preferredPhotoId);
            }
            : () -> loadPlace(place, preferredPhotoId);
    pending =
        worker.submit(
            () -> {
              try {
                GalleryPage page = loader.load(place, cursor);
                Place detail = page.place();
                SwingUtilities.invokeLater(
                    () -> {
                      if (disposed || request != generation) return;
                      selectedPlace = detail;
                      taggedLookup.remember(detail);
                      if (VectorDiscovery.enabled())
                        mapping.setVisible(
                            !detail.photos().isEmpty()
                                && (taggedTarget == null
                                    || MappingEdits.target(
                                            detail,
                                            MainApplication.getLayerManager().getEditDataSet())
                                        == taggedTarget));
                      photoFilter.configure(
                          page.filters() == null ? PhotoFilters.bundled() : page.filters(),
                          page.filters() != null);
                      photoFilter.setToolTipText(
                          page.filters() == null
                              ? tr("Photo filters unavailable from this API")
                              : tr("Filter photos"));
                      appliedFilters = photoFilter.selection();
                      gallery = detail.photos();
                      refreshReferenceHeading();
                      mapping.refresh();
                      if (detail.photos().isEmpty()) {
                        photoCount(0, 0);
                        canvas.setPlaceholder(tr("No available public photos for this place"));
                        sourceDetails(detail);
                        return;
                      }
                      nextCursor = page.nextCursor();
                      Photo chosen =
                          preferredPhotoId == null
                              ? (cursor.isEmpty() && start == 0
                                  ? firstLinkedPhoto(detail, gallery)
                                  : gallery.get(Math.min(start, gallery.size() - 1)))
                              : gallery.stream()
                                  .filter(photo -> photo.id().equals(preferredPhotoId))
                                  .findFirst()
                                  .orElse(null);
                      if (preferredPhotoId != null
                          && chosen == null
                          && !nextCursor.isEmpty()
                          && history.size() < 10
                          && !history.contains(nextCursor)) {
                        history.next(cursor, nextCursor, gallery.size());
                        loadPlace(detail, preferredPhotoId, nextCursor, offset + gallery.size(), 0);
                        return;
                      }
                      photoPositions.accept(photoPositions());
                      galleryStart =
                          chosen == null
                              ? Math.min(start, Math.max(0, gallery.size() - 1))
                              : (gallery.indexOf(chosen) / 5) * 5;
                      galleryPage();
                      if (chosen != null) display(chosen);
                      else {
                        canvas.setPlaceholder(
                            tr("The selected photo was not found in these gallery pages."));
                        sourceDetails(detail);
                      }
                    });
              } catch (Exception e) {
                error(request, tr("This place''s photos are unavailable. Use Reload when ready."));
              }
            });
  }

  private void filterGallery(java.util.Set<String> selected) {
    if (selectedPlace == null) return;
    long epoch = ++filterGeneration;
    if (pendingFilter != null) pendingFilter.cancel(true);
    if (completeGallery != null) {
      applyFilter(selected);
      return;
    }
    Place place = selectedPlace;
    var requestedOptions = photoFilter.options();
    filterStatus.setText(tr("Loading all photos for filtering…"));
    filterStatus.setVisible(true);
    pendingFilter =
        filterWorker.submit(
            () -> {
              try {
                GalleryLoader.Complete result = loader.complete(place);
                if (!result.filters().equals(requestedOptions))
                  throw new java.io.IOException("Photo filter manifest changed");
                SwingUtilities.invokeLater(
                    () -> {
                      if (disposed
                          || epoch != filterGeneration
                          || !place.fid().equals(selectedPlaceId())) return;
                      completeGallery = result;
                      applyFilter(selected);
                    });
              } catch (Exception error) {
                SwingUtilities.invokeLater(
                    () -> {
                      if (disposed || epoch != filterGeneration) return;
                      photoFilter.selection(appliedFilters);
                      photoFilter.closePopup();
                      filterStatus.setText(
                          tr(
                              "Could not load the complete gallery. Photo filters were not"
                                  + " changed."));
                      filterStatus.setVisible(true);
                    });
              }
            });
  }

  private void applyFilter(java.util.Set<String> selected) {
    appliedFilters = java.util.Set.copyOf(selected);
    photoFilter.selection(selected);
    gallery =
        completeGallery.photos().stream()
            .filter(p -> PhotoFilters.matches(p, completeGallery.filters(), selected))
            .toList();
    currentCursor = "";
    nextCursor = "";
    galleryOffset = 0;
    galleryStart = 0;
    history.reset();
    galleryEpoch++;
    filterStatus.setVisible(false);
    Photo chosen =
        gallery.stream()
            .filter(p -> p.id().equals(selectedId))
            .findFirst()
            .orElse(gallery.isEmpty() ? null : gallery.getFirst());
    if (chosen == null) {
      cancel();
      cancelText();
      selectedPhoto = null;
      selectedId = null;
      selectedWebsite = null;
      ocr.setEnabled(false);
      zoomPhoto.setEnabled(false);
      open.setEnabled(false);
      photographer.setVisible(false);
      credit.setText(" ");
      canvas.setPlaceholder(tr("No photos match these filters"));
      mapping.refresh();
    }
    photoPositions.accept(photoPositions());
    galleryPage();
    if (chosen != null) display(chosen);
  }

  private void updatePhotoCount() {
    if (selectedPhoto == null || selectedPlace == null) return;
    int index = gallery.indexOf(selectedPhoto);
    if (index < 0) return;
    int total =
        completeGallery == null
            ? Math.max(selectedPlace.photoCount(), galleryOffset + gallery.size())
            : gallery.size();
    photoCount(galleryOffset + index + 1, total);
  }

  private void photoCount(int position, int total) {
    galleryCount.setText(position + "/" + total);
    String accessible = tr("Photo {0} of {1}", position, total);
    galleryCount.setToolTipText(accessible);
    galleryCount.getAccessibleContext().setAccessibleName(accessible);
  }

  private void cancel() {
    resolvingTaggedPhoto = false;
    if (fullPhoto != null) {
      fullPhoto.dispose();
      fullPhoto = null;
    }
    enlarge.setEnabled(false);
    detail.setEnabled(false);
    generation++;
    if (pending != null) pending.cancel(true);
  }

  private void galleryPage() {
    strip.removeAll();
    if (galleryStart > 0 || galleryOffset > 0) {
      JButton previous = new JButton("‹");
      previous.setToolTipText(tr("Previous thumbnails"));
      previous.getAccessibleContext().setAccessibleName(tr("Previous thumbnails"));
      previous.setPreferredSize(new Dimension(28, 58));
      previous.setMargin(new Insets(2, 0, 2, 0));
      previous.setFont(previous.getFont().deriveFont(18f));
      previous.addActionListener(
          e -> {
            if (galleryStart > 0) {
              galleryStart = Math.max(0, galleryStart - 5);
              galleryPage();
            } else {
              GalleryHistory.Page previousPage = history.previous(currentCursor);
              if (previousPage != null)
                loadPlace(
                    selectedPlace,
                    null,
                    previousPage.cursor(),
                    previousPage.offset(),
                    Integer.MAX_VALUE);
            }
          });
      strip.add(previous);
    }
    for (int i = galleryStart; i < Math.min(galleryStart + 5, gallery.size()); i++) {
      Photo photo = gallery.get(i);
      JButton button = new JButton(Integer.toString(galleryOffset + i + 1));
      button.setPreferredSize(new Dimension(72, 58));
      button.setMargin(new Insets(3, 3, 3, 3));
      button.getAccessibleContext().setAccessibleName(tr("Photo {0}", galleryOffset + i + 1));
      button.putClientProperty("fotoshi.photo", photo.id());
      button.setBorder(
          BorderFactory.createLineBorder(
              photo.id().equals(selectedId) ? PhotoPositions.SELECTED : new Color(0xAAAAAA),
              photo.id().equals(selectedId) ? 3 : 1));
      button.setToolTipText(PlainText.tooltip(photo.creator() + " · " + photo.captured()));
      button.addActionListener(e -> display(photo));
      strip.add(button);
      String fid = selectedPlace.fid();
      int start = galleryStart;
      long epoch = galleryEpoch;
      thumbnails.submit(
          () -> {
            try {
              BufferedImage thumbnail =
                  decodeImage(Network.get(photo.thumbnailUrl(), null, 500_000));
              BufferedImage scaled = new BufferedImage(64, 48, BufferedImage.TYPE_INT_RGB);
              Graphics2D g = scaled.createGraphics();
              try {
                g.setColor(new Color(32, 35, 37));
                g.fillRect(0, 0, 64, 48);
                g.setRenderingHint(
                    RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                var frame =
                    PhotoCanvas.imageBounds(64, 48, thumbnail.getWidth(), thumbnail.getHeight());
                g.drawImage(
                    thumbnail,
                    (int) frame.x,
                    (int) frame.y,
                    (int) frame.width,
                    (int) frame.height,
                    null);
              } finally {
                g.dispose();
                thumbnail.flush();
              }
              SwingUtilities.invokeLater(
                  () -> {
                    if (disposed
                        || epoch != galleryEpoch
                        || !fid.equals(selectedPlaceId())
                        || start != galleryStart) {
                      scaled.flush();
                      return;
                    }
                    button.setText("");
                    button.setIcon(new ImageIcon(scaled));
                  });
            } catch (Exception ignored) {
              /* Numbered photo button remains usable. */
            }
          });
    }
    if (galleryStart + 5 < gallery.size() || !nextCursor.isEmpty()) {
      JButton next = new JButton("›");
      next.setToolTipText(tr("Next thumbnails"));
      next.getAccessibleContext().setAccessibleName(tr("Next thumbnails"));
      next.setPreferredSize(new Dimension(28, 58));
      next.setMargin(new Insets(2, 0, 2, 0));
      next.setFont(next.getFont().deriveFont(18f));
      next.addActionListener(
          e -> {
            if (galleryStart + 5 < gallery.size()) {
              galleryStart += 5;
              galleryPage();
            } else {
              GalleryHistory.Page nextPage =
                  history.next(currentCursor, nextCursor, gallery.size());
              loadPlace(selectedPlace, null, nextPage.cursor(), nextPage.offset(), 0);
            }
          });
      strip.add(next);
    }
    int total =
        completeGallery == null
            ? Math.max(selectedPlace.photoCount(), gallery.size())
            : gallery.size();
    photoCount(gallery.isEmpty() ? 0 : galleryOffset + galleryStart + 1, total);
    if (selectedPhoto != null) updatePhotoCount();
    strip.revalidate();
    strip.repaint();
  }

  private void photoCredit(Photo photo) {
    String metadata = photo.compactMetadata();
    boolean linked = !photo.profileUrl().isEmpty();
    photographer.setVisible(linked);
    photographer.setText(linked ? "@" + photo.username().trim().replaceFirst("^@", "") : "");
    photographer.setToolTipText(linked ? photo.profileUrl() : null);
    credit.setText(linked ? metadata.substring(metadata.indexOf(" | ")) : metadata);
    updatePhotoCount();
    credit.setToolTipText(PlainText.tooltip(photo.license()));
  }

  private void display(Photo photo) {
    cancel();
    cancelText();
    ocr.setEnabled(false);
    long request = generation;
    reload.setVisible(false);
    Place place = selectedPlace;
    retry =
        () -> {
          if (completeGallery != null) display(photo);
          else loadPlace(place, photo.id());
        };
    selectedPhoto = photo;
    zoomPhoto.setEnabled(photo.location() != null);
    selectedId = photo.id();
    photoPositions.accept(photoPositions());
    selectedWebsite = photo.websiteUrl();
    open.setEnabled(!selectedWebsite.isBlank());
    canvas.setPlaceholder(tr("Loading public photo rendition…"));
    photoCredit(photo);
    sourceDetails(selectedPlace);
    mapping.refresh();
    for (Component component : strip.getComponents())
      if (component instanceof JButton button
          && button.getClientProperty("fotoshi.photo") instanceof String id)
        button.setBorder(
            BorderFactory.createLineBorder(
                id.equals(photo.id()) ? PhotoPositions.SELECTED : new Color(0xAAAAAA),
                id.equals(photo.id()) ? 3 : 1));
    pending =
        worker.submit(
            () -> {
              try {
                BufferedImage image =
                    decodeImage(
                        Network.get(MediaGrant.mediumUrl(photo.imageUrl()), null, 5_000_000));
                SwingUtilities.invokeLater(
                    () -> {
                      if (disposed || request != generation) {
                        image.flush();
                        return;
                      }
                      canvas.setImage(image);
                      enlarge.setEnabled(true);
                      detail.setEnabled(MediaGrant.detailFilename(photo.imageUrl()) != null);
                      ocr.setEnabled(true);
                    });
              } catch (Exception e) {
                error(request, tr("Public image unavailable. Use Reload to try again."));
              }
            });
  }

  private void loadDetail() {
    Photo photo = selectedPhoto;
    if (photo == null || !canvas.hasImage() || cropping) return;
    detail.setEnabled(false);
    long request = generation;
    pending =
        worker.submit(
            () -> {
              try {
                String url = MediaGrant.issue(photo.imageUrl());
                BufferedImage image =
                    decodeImage(Network.get(url, null, 5_000_000), MediaGrant.DETAIL_WIDTH);
                SwingUtilities.invokeLater(
                    () -> {
                      if (disposed || request != generation) {
                        image.flush();
                        return;
                      }
                      if (fullPhoto != null) {
                        fullPhoto.dispose();
                        fullPhoto = null;
                      }
                      cancelText();
                      canvas.setImage(image);
                      ocr.setEnabled(true);
                    });
              } catch (Exception error) {
                SwingUtilities.invokeLater(
                    () -> {
                      if (!disposed && request == generation) {
                        detail.setEnabled(true);
                        message(
                            tr("More detail unavailable. The current photo is still displayed."));
                      }
                    });
              }
            });
  }

  private void clearTextResult() {
    if (textResult != null) {
      textResult.close();
      textResult = null;
    }
    if (textDialog != null) {
      textDialog.dispose();
      textDialog = null;
    }
  }

  private void setCropMode(boolean enabled) {
    cropping = enabled;
    canvas.setCropMode(enabled);
    cancelCrop.setVisible(enabled);
    enlarge.setVisible(!enabled);
    detail.setVisible(!enabled);
    ocr.setEnabled(!enabled && canvas.hasImage());
    ocr.repaint();
  }

  private void cancelText() {
    setCropMode(false);
    clearTextResult();
    textGeneration++;
    if (pendingText != null) pendingText.cancel(true);
    ((ThreadPoolExecutor) textWorker).getQueue().clear();
    ocr.setText(tr("Extract text"));
  }

  private void extractText() {
    var crop = canvas.crop();
    if (crop == null || selectedId == null || !canvas.hasImage()) return;
    setCropMode(false);
    clearTextResult();
    String photoId = selectedId;
    long request = ++textGeneration;
    ocr.setEnabled(false);
    ocr.setText(tr("Extracting…"));
    pendingText =
        textWorker.submit(
            () -> {
              try {
                TextExtraction.Result result = TextExtraction.extract(photoId, crop);
                SwingUtilities.invokeLater(
                    () -> {
                      if (disposed || request != textGeneration || !photoId.equals(selectedId))
                        return;
                      ocr.setText(tr("Extract text"));
                      ocr.setEnabled(true);
                      showTextResult(result);
                    });
              } catch (Exception error) {
                SwingUtilities.invokeLater(
                    () -> {
                      if (disposed || request != textGeneration) return;
                      ocr.setText(tr("Extract text"));
                      ocr.setEnabled(true);
                      message(
                          tr(
                              "Text extraction failed: {0}. Try again when ready.",
                              error.getMessage()));
                    });
              }
            });
  }

  void showTextResult(TextExtraction.Result result) {
    clearTextResult();
    OcrTextPanel panel = new OcrTextPanel(result.text(), result.unreadable());
    textResult = panel;
    String done = tr("Done");
    String redo = tr("Redo");
    JOptionPane option =
        new JOptionPane(
            panel,
            JOptionPane.PLAIN_MESSAGE,
            JOptionPane.DEFAULT_OPTION,
            null,
            new Object[] {done, redo},
            done);
    String photoId = selectedId;
    JDialog window = option.createDialog(canvas, tr("Extracted text"));
    textDialog = window;
    window.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
    window.addWindowListener(
        new java.awt.event.WindowAdapter() {
          @Override
          public void windowClosed(java.awt.event.WindowEvent event) {
            panel.close();
            if (textResult == panel) {
              textResult = null;
              textDialog = null;
            }
          }
        });
    window.setVisible(true);
    boolean redraw =
        redo.equals(option.getValue())
            && !disposed
            && photoId != null
            && photoId.equals(selectedId)
            && canvas.hasImage();
    if (textDialog == window) clearTextResult();
    if (redraw) setCropMode(true);
  }

  static BufferedImage decodeImage(byte[] bytes) throws IOException {
    return decodeImage(bytes, 1600);
  }

  private static BufferedImage decodeImage(byte[] bytes, int maxEdge) throws IOException {
    try (ImageInputStream stream =
        ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
      var readers = ImageIO.getImageReaders(stream);
      if (!readers.hasNext()) throw new IOException("Unsupported image");
      ImageReader reader = readers.next();
      try {
        reader.setInput(stream);
        int width = reader.getWidth(0), height = reader.getHeight(0);
        if ((long) width * height > 100_000_000 || width > 20000 || height > 20000)
          throw new IOException("Image dimensions too large");
        var parameters = reader.getDefaultReadParam();
        int subsample = Math.max(1, (int) Math.ceil(Math.max(width, height) / (double) maxEdge));
        parameters.setSourceSubsampling(subsample, subsample, 0, 0);
        return reader.read(0, parameters);
      } finally {
        reader.dispose();
      }
    }
  }

  private void error(long request, String message) {
    SwingUtilities.invokeLater(
        () -> {
          if (!disposed && request == generation) {
            canvas.setPlaceholder(message);
            message(message);
            reload.setVisible(true);
          }
        });
  }

  void destroy() {
    reviewPanel.close();
    MainApplication.getMenu().wireFrameToggleAction.removeButtonModel(simplifyMap.getModel());
    simplifyMap.setAction(null);
    photoPositions.accept(new PhotoPositions.Gallery(null, List.of(), null));
    disposed = true;
    cancel();
    cancelText();
    textWorker.shutdownNow();
    worker.shutdownNow();
    filterGeneration++;
    if (pendingFilter != null) pendingFilter.cancel(true);
    photoFilter.closePopup();
    filterWorker.shutdownNow();
    thumbnails.shutdownNow();
    canvas.setImage(null);
    mapping.close();
    if (MainApplication.getMap() != null) MainApplication.getMap().removeToggleDialog(dock);
    dock.destroy();
  }
}
