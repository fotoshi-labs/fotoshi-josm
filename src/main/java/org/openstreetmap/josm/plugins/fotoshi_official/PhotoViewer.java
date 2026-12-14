// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import static org.openstreetmap.josm.tools.I18n.tr;
import static org.openstreetmap.josm.tools.I18n.trn;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.List;
import java.util.concurrent.*;
import javax.imageio.*;
import javax.imageio.stream.ImageInputStream;
import javax.swing.*;
import org.openstreetmap.josm.gui.MainApplication;

/** One reusable native viewer; no full-resolution/disk cache and no implicit tag edits. */
final class PhotoViewer {
  private final JDialog dialog =
      new JDialog((Frame) MainApplication.getMainFrame(), tr("Fotoshi · Photos"), false);
  final PhotoCanvas canvas = new PhotoCanvas();
  private final JLabel title = new JLabel(tr("Photographed objects")),
      credit = new JLabel(" "),
      date = new JLabel(" ");
  private final JLabel notice = new JLabel(tr("Read-only mapping reference"));
  private final JLabel galleryCount = new JLabel(" ");
  private final JButton zoomPlace = new JButton(tr("Zoom to place")),
      zoomPhoto = new JButton(tr("Zoom to photo"));
  private final JPanel strip = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 3));
  private final JButton detail = new JButton(tr("Load more detail"));
  private final JButton ocr = new JButton(tr("Extract text")),
      report = new JButton(tr("Report…")),
      open = new JButton(tr("Open on Fotoshi"));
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
  private long galleryEpoch;
  private Future<?> pending;
  private long generation;
  private boolean disposed;
  private boolean galleryLoaded;
  private Runnable retry;
  private final JButton reload = new JButton(tr("Reload"));
  private Photo selectedPhoto;
  private String selectedId;
  private String selectedWebsite;
  private Place selectedPlace;
  private List<Photo> gallery = List.of();
  private int galleryStart;
  private int galleryOffset;
  private String currentCursor = "";
  private String nextCursor = "";
  private final java.util.List<String> cursors = new java.util.ArrayList<>();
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

  private final ReviewPanel review = new ReviewPanel(this::reviewPhoto, this::selectedPlaceId);

  private void reviewPhoto(Place place, String photoId) {
    cursors.clear();
    cursors.add("");
    loadPlace(place, photoId, "", 0, 0);
  }

  private final AddPlaceAction addPlace =
      new AddPlaceAction(() -> selectedPlace, () -> selectedPhoto, () -> galleryLoaded);

  PhotoViewer() {
    JPanel content = new JPanel(new BorderLayout(0, 10));
    content.setBorder(BorderFactory.createEmptyBorder(14, 14, 14, 14));
    JPanel heading = new JPanel(new GridLayout(0, 1, 0, 5));
    title.setFont(title.getFont().deriveFont(Font.BOLD, 17));
    heading.add(title);
    heading.add(notice);
    var reviewToggle = new JToggleButton(tr("Review"));
    heading.add(reviewToggle);
    review.setPreferredSize(new Dimension(255, 360));
    reviewToggle.addActionListener(
        e -> {
          if (reviewToggle.isSelected()) {
            content.add(review, BorderLayout.EAST);
            review.showQueue();
            int width = Math.min(815, dialog.getGraphicsConfiguration().getBounds().width - 32);
            if (dialog.getWidth() < width) {
              dialog.setSize(width, dialog.getHeight());
              dialog.setLocationRelativeTo(MainApplication.getMainFrame());
            }
          } else {
            review.close();
            content.remove(review);
          }
          content.revalidate();
          content.repaint();
        });
    content.add(heading, BorderLayout.NORTH);
    content.add(canvas, BorderLayout.CENTER);
    JPanel bottom = new JPanel(new BorderLayout(0, 8));
    JPanel galleryPanel = new JPanel(new BorderLayout(0, 3));
    galleryPanel.add(strip, BorderLayout.CENTER);
    JPanel galleryFooter = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 0));
    galleryFooter.add(galleryCount);
    galleryPanel.add(galleryFooter, BorderLayout.SOUTH);
    bottom.add(galleryPanel, BorderLayout.NORTH);
    JPanel metadata = new JPanel(new GridLayout(0, 1, 0, 4));
    metadata.add(credit);
    metadata.add(date);
    bottom.add(metadata, BorderLayout.CENTER);
    JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 0));
    actions.add(ocr);
    actions.add(report);
    actions.add(open);
    actions.add(addPlace.button());
    reload.setVisible(false);
    reload.setToolTipText(tr("Reload this place''s photo data after a loading failure"));
    reload.addActionListener(
        e -> {
          if (retry != null) retry.run();
        });
    actions.add(reload);
    JPanel controls = new JPanel(new GridLayout(0, 1, 0, 6));
    JPanel navigation = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 0));
    navigation.add(zoomPlace);
    navigation.add(zoomPhoto);
    navigation.add(detail);
    detail.setEnabled(false);
    detail.addActionListener(e -> loadDetail());
    controls.add(navigation);
    controls.add(actions);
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
    dialog.setContentPane(content);
    Rectangle screen = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
    int width = Math.min(560, screen.width - 32);
    int height = Math.min(730, screen.height - 32);
    dialog.setSize(width, height);
    dialog.setMinimumSize(new Dimension(Math.min(510, width), Math.min(580, height)));
    dialog.setLocation(
        screen.x + (screen.width - width) / 2, screen.y + (screen.height - height) / 2);
    dialog.setDefaultCloseOperation(WindowConstants.HIDE_ON_CLOSE);
    ocr.setEnabled(false);
    report.setEnabled(false);
    open.setEnabled(false);
    ocr.setToolTipText(
        tr(
            "Drag a rectangle on the photo, then extract its text. Review the result before"
                + " copying; no tags are changed."));
    ocr.addActionListener(e -> extractText());
    canvas.onCropChanged(
        () -> {
          cancelText();
          ocr.setEnabled(canvas.hasImage());
        });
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

  void show() {
    dialog.setVisible(true);
  }

  void message(String message) {
    notice.setText(message);
  }

  String selectedPlaceId() {
    return selectedPlace == null ? "" : selectedPlace.fid();
  }

  String displayedPhotoId() {
    return selectedId;
  }

  void place(Place place) {
    cursors.clear();
    cursors.add("");
    loadPlace(place, null, "", 0, 0);
  }

  private static Photo firstLinkedPhoto(Place place, List<Photo> gallery) {
    var data = MainApplication.getLayerManager().getEditDataSet();
    var object =
        data == null || place.osmId().isBlank()
            ? null
            : data.getPrimitiveById(
                org.openstreetmap.josm.data.osm.SimplePrimitiveId.fromString(place.osmId()));
    String links = object == null ? null : object.get("fotoshi");
    if (links != null)
      for (String link : links.split(";"))
        for (Photo photo : gallery) if (photo.id().equals(link.strip())) return photo;
    return gallery.getFirst();
  }

  private void loadPlace(Place place, String preferredPhotoId) {
    loadPlace(place, preferredPhotoId, currentCursor, galleryOffset, galleryStart);
  }

  private void loadPlace(
      Place place, String preferredPhotoId, String cursor, int offset, int start) {
    cancel();
    cancelText();
    detail.setEnabled(false);
    ocr.setEnabled(false);
    currentCursor = cursor;
    nextCursor = "";
    galleryOffset = offset;
    long request = generation;
    galleryEpoch++;
    reload.setVisible(false);
    selectedPlace = place;
    review.selectionChanged();
    selectedPhoto = null;
    galleryLoaded = false;
    addPlace.refresh();
    zoomPlace.setEnabled(true);
    zoomPhoto.setEnabled(false);
    galleryCount.setText(" ");
    selectedId = null;
    selectedWebsite = null;
    gallery = List.of();
    galleryStart = 0;
    strip.removeAll();
    strip.revalidate();
    strip.repaint();
    open.setEnabled(false);
    report.setEnabled(true);
    title.setText(place.name());
    title.setForeground(place.source().color.darker());
    credit.setText(" ");
    credit.setToolTipText(null);
    date.setText(" ");
    canvas.setPlaceholder(tr("Loading this place''s photos…"));
    message(place.sourceLabel() + " · " + place.category());
    show();
    retry = () -> loadPlace(place, preferredPhotoId);
    pending =
        worker.submit(
            () -> {
              try {
                GalleryPage page =
                    GalleryPage.parse(
                        Network.get(
                            Place.BASE
                                + "/places/"
                                + place.fid()
                                + (cursor.isEmpty() ? "" : "?cursor=" + cursor),
                            null,
                            2_000_000),
                        place.fid());
                Place detail = page.place();
                SwingUtilities.invokeLater(
                    () -> {
                      if (disposed || request != generation) return;
                      selectedPlace = detail;
                      galleryLoaded = true;
                      addPlace.refresh();
                      title.setText(detail.name());
                      if (detail.photos().isEmpty()) {
                        canvas.setPlaceholder(tr("No available public photos for this place"));
                        message(detail.sourceLabel());
                        return;
                      }
                      gallery = detail.photos();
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
                          && cursors.size() < 100
                          && !cursors.contains(nextCursor)) {
                        cursors.add(nextCursor);
                        loadPlace(detail, preferredPhotoId, nextCursor, offset + gallery.size(), 0);
                        return;
                      }
                      galleryStart =
                          chosen == null
                              ? Math.min(start, Math.max(0, gallery.size() - 1))
                              : (gallery.indexOf(chosen) / 5) * 5;
                      galleryPage();
                      if (chosen != null) display(chosen);
                      else {
                        canvas.setPlaceholder(tr("The selected photo is no longer available"));
                        message(detail.sourceLabel());
                      }
                    });
              } catch (Exception e) {
                error(request, tr("This place''s photos are unavailable. Use Reload when ready."));
              }
            });
  }

  private void cancel() {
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
              int previousPage = galleryOffset / 30 - 1;
              loadPlace(selectedPlace, null, cursors.get(previousPage), previousPage * 30, 25);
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
              photo.id().equals(selectedId) ? new Color(0xF24E1E) : new Color(0xAAAAAA),
              photo.id().equals(selectedId) ? 3 : 1));
      button.setToolTipText(photo.creator() + " · " + photo.captured());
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
              int nextPage = galleryOffset / 30 + 1;
              while (cursors.size() > nextPage) cursors.removeLast();
              cursors.add(nextCursor);
              loadPlace(selectedPlace, null, nextCursor, nextPage * 30, 0);
            }
          });
      strip.add(next);
    }
    int total = Math.max(selectedPlace.photoCount(), gallery.size());
    String range =
        trn(
            "Photo {0} of {2}",
            "Photos {0}–{1} of {2}",
            Math.min(5, gallery.size() - galleryStart),
            galleryOffset + galleryStart + 1,
            galleryOffset + Math.min(galleryStart + 5, gallery.size()),
            total);
    galleryCount.setText(range);
    strip.revalidate();
    strip.repaint();
  }

  private void display(Photo photo) {
    cancel();
    cancelText();
    detail.setEnabled(false);
    ocr.setEnabled(false);
    long request = generation;
    reload.setVisible(false);
    Place place = selectedPlace;
    retry = () -> loadPlace(place, photo.id());
    selectedPhoto = photo;
    addPlace.refresh();
    zoomPhoto.setEnabled(photo.location() != null);
    selectedId = photo.id();
    selectedWebsite = photo.websiteUrl();
    open.setEnabled(!selectedWebsite.isBlank());
    canvas.setPlaceholder(tr("Loading public photo rendition…"));
    credit.setText(photo.attribution());
    credit.setToolTipText(photo.license());
    date.setText(tr("Captured: {0}", photo.captureLabel()));
    int total = Math.max(selectedPlace.photoCount(), gallery.size());
    String selection =
        tr(
            "{0} · Photo {1} of {2}",
            selectedPlace.sourceLabel(), galleryOffset + gallery.indexOf(photo) + 1, total);
    message(selection);
    for (Component component : strip.getComponents())
      if (component instanceof JButton button
          && button.getClientProperty("fotoshi.photo") instanceof String id)
        button.setBorder(
            BorderFactory.createLineBorder(
                id.equals(photo.id()) ? new Color(0xF24E1E) : new Color(0xAAAAAA),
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
                      ocr.setEnabled(true);
                      detail.setEnabled(MediaGrant.detailFilename(photo.imageUrl()) != null);
                    });
              } catch (Exception e) {
                error(request, tr("Public image unavailable. Use Reload to try again."));
              }
            });
  }

  private void loadDetail() {
    Photo photo = selectedPhoto;
    if (photo == null || !canvas.hasImage()) return;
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
                      canvas.setImage(image);
                    });
              } catch (Exception e) {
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

  private void cancelText() {
    textGeneration++;
    if (pendingText != null) pendingText.cancel(true);
    ((ThreadPoolExecutor) textWorker).getQueue().clear();
    ocr.setText(tr("Extract text"));
  }

  private void extractText() {
    var crop = canvas.crop();
    if (crop == null) {
      message(tr("Drag a rectangle around the text on the photo, then choose Extract text."));
      return;
    }
    if (selectedId == null || !canvas.hasImage()) return;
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
                      JTextArea text = new JTextArea(result.text(), 12, 45);
                      text.setLineWrap(true);
                      text.setWrapStyleWord(true);
                      text.setEditable(false);
                      JPanel panel = new JPanel(new BorderLayout(0, 8));
                      panel.add(
                          new JLabel(
                              result.unreadable()
                                  ? tr("Some text was unreadable. Review before copying.")
                                  : tr("Review the extracted text before copying.")),
                          BorderLayout.NORTH);
                      panel.add(new JScrollPane(text), BorderLayout.CENTER);
                      JOptionPane.showMessageDialog(
                          dialog, panel, tr("Extracted text"), JOptionPane.PLAIN_MESSAGE);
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
    disposed = true;
    review.close();
    cancel();
    cancelText();
    textWorker.shutdownNow();
    worker.shutdownNow();
    thumbnails.shutdownNow();
    canvas.setImage(null);
    dialog.dispose();
  }
}
