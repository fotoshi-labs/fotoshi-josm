// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import java.awt.*;
import java.lang.reflect.Field;
import java.nio.file.*;
import java.util.Map;
import javax.imageio.ImageIO;
import javax.swing.*;
import org.openstreetmap.josm.gui.MainApplication;

/**
 * Live photos plus explicitly marked attribute fixtures; isolated profile, no uploads or paid OCR.
 */
public final class MappingGuiSmoke {
  private MappingGuiSmoke() {}

  private static PhotoViewer viewer;
  private static Path output;

  public static void main(String[] args) {
    new Thread(
            () -> {
              try {
                for (int i = 0; i < 120 && MainApplication.getMap() == null; i++) Thread.sleep(250);
                output = Path.of(System.getProperty("fotoshi.screenshots", ".cache/mapping-gui"));
                Files.createDirectories(output);
                SwingUtilities.invokeAndWait(
                    () -> {
                      MainApplication.getMainFrame().setBounds(10, 10, 1420, 880);
                      GuiSmoke.activate();
                      var map = MainApplication.getMap().mapView;
                      map.zoomTo(
                          new org.openstreetmap.josm.data.Bounds(46.9951, 8.6053, 46.9963, 8.6083));
                    });
                waitFor(
                    () ->
                        GuiSmoke.layer().places().stream()
                            .anyMatch(p -> p.fid().equals("YIEhjWXkXkBV6iZZox")));
                SwingUtilities.invokeAndWait(
                    () -> {
                      viewer = GuiSmoke.viewer();
                      Place place =
                          GuiSmoke.layer().places().stream()
                              .filter(p -> p.fid().equals("YIEhjWXkXkBV6iZZox"))
                              .findFirst()
                              .orElseThrow();
                      GuiSmoke.layer().select(place);
                    });
                waitFor(() -> viewer.canvas.hasImage());
                SwingUtilities.invokeAndWait(
                    () -> {
                      JLabel notice = (JLabel) field(viewer, "notice");
                      check(!notice.getText().contains("Photo "), "No duplicate photo count");
                      PresetLabel identity = (PresetLabel) field(viewer, "category");
                      check(
                          identity.getText().contains("GERS ")
                              && identity.getText().contains("Fotoshi "),
                          "Compact identity line includes provider references");
                      JTextField credit = (JTextField) field(viewer, "credit");
                      Photo current = (Photo) field(viewer, "selectedPhoto");
                      check(
                          credit.getText().equals(" | " + current.captureLabel() + " | CC-BY"),
                          "Compact author, date and licence in one row");
                      check(
                          credit.getFont().getSize2D() < notice.getFont().getSize2D()
                              && !credit.getFont().isBold(),
                          "Photo metadata is smaller regular text");
                      check(
                          ((JButton) field(viewer, "photographer")).getText().equals("@strabo"),
                          "Username is a profile link beside metadata");
                      PresetLabel category = (PresetLabel) field(viewer, "category");
                      check(category.getText().contains("="), "Visible preset tags");
                      JDialog window = (JDialog) field(viewer, "dialog");
                      window.setBounds(850, 35, 560, 820);
                    });
                capture("01-live-viewer.png");
                SwingUtilities.invokeAndWait(
                    () -> {
                      viewer.canvas.zoomAt(
                          2,
                          new Point(viewer.canvas.getWidth() / 2, viewer.canvas.getHeight() / 2));
                      check(viewer.canvas.zoom() == 2, "Regular and OCR crop canvas supports zoom");
                    });
                capture("01b-zoomed-photo.png");
                SwingUtilities.invokeAndWait(() -> viewer.canvas.zoomAt(.01, new Point(0, 0)));
                SwingUtilities.invokeAndWait(
                    () -> ((JButton) field(viewer, "dockButton")).doClick());
                Thread.sleep(500);
                SwingUtilities.invokeAndWait(
                    () -> {
                      ViewerDock dock = (ViewerDock) field(viewer, "dock");
                      check(
                          dock.isDialogInDefaultView() && viewer.canvas.isShowing(),
                          "Native side dock contains same photo");
                      check(
                          !(SwingUtilities.getWindowAncestor(viewer.canvas) instanceof JDialog),
                          "Docked in main JOSM window");
                      check(
                          viewer.canvas.getWidth() > 100 && viewer.canvas.getHeight() >= 140,
                          "Photo remains visible in narrow dock");
                      for (Component child :
                          ((MappingPanel) field(viewer, "mapping")).getComponents())
                        check(
                            child.getWidth() <= viewer.canvas.getWidth() + 30,
                            "Actions follow dock width");
                    });
                capture("02-docked-viewer.png");
                SwingUtilities.invokeAndWait(
                    () -> {
                      JScrollPane scroll =
                          (JScrollPane)
                              SwingUtilities.getAncestorOfClass(JScrollPane.class, viewer.canvas);
                      scroll
                          .getVerticalScrollBar()
                          .setValue(scroll.getVerticalScrollBar().getMaximum());
                    });
                Thread.sleep(300);
                SwingUtilities.invokeAndWait(
                    () -> {
                      JButton zoomPlace = (JButton) field(viewer, "zoomPlace"),
                          zoomPhoto = (JButton) field(viewer, "zoomPhoto");
                      check(
                          zoomPlace.getY() == zoomPhoto.getY(),
                          "Zoom controls share a narrow sidebar row");
                    });
                capture("02b-docked-actions.png");
                String originalPhoto = viewer.displayedPhotoId();
                SwingUtilities.invokeAndWait(() -> ((JButton) field(viewer, "enlarge")).doClick());
                Thread.sleep(300);
                SwingUtilities.invokeAndWait(
                    () -> {
                      FullPhotoView full = (FullPhotoView) field(viewer, "fullPhoto");
                      check(
                          full.isShowing()
                              && full.getBounds()
                                  .equals(viewer.canvas.getGraphicsConfiguration().getBounds()),
                          "Photo fills screen while dock remains intact");
                      check(
                          full.getRootPane()
                              .getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                              .get(KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_ESCAPE, 0))
                              .equals("close"),
                          "Esc is bound to close enlargement");
                    });
                capture("02c-fullscreen-photo.png");
                SwingUtilities.invokeAndWait(
                    () -> {
                      FullPhotoView full = (FullPhotoView) field(viewer, "fullPhoto");
                      findToggle(full, "1:1 pixels").doClick();
                      full.validate();
                      JScrollPane scroll =
                          (JScrollPane)
                              ((BorderLayout) full.getContentPane().getLayout())
                                  .getLayoutComponent(BorderLayout.CENTER);
                      check(
                          scroll
                              .getViewport()
                              .getView()
                              .getPreferredSize()
                              .equals(
                                  new Dimension(
                                      viewer.canvas.image().getWidth(),
                                      viewer.canvas.image().getHeight())),
                          "1:1 uses loaded rendition dimensions");
                      check(
                          !((Scrollable) scroll.getViewport().getView())
                              .getScrollableTracksViewportHeight(),
                          "Portrait photo can scroll at actual size");
                      findToggle(full, "1:1 pixels").doClick();
                    });

                SwingUtilities.invokeAndWait(
                    () -> {
                      FullPhotoView full = (FullPhotoView) field(viewer, "fullPhoto");
                      full.getRootPane().getActionMap().get("close").actionPerformed(null);
                      check(
                          !full.isShowing() && originalPhoto.equals(viewer.displayedPhotoId()),
                          "Return keeps the same photo");
                      check(
                          ((ViewerDock) field(viewer, "dock")).isDialogInDefaultView(),
                          "Return preserves docking");
                      viewer.canvas.dispatchEvent(
                          new java.awt.event.MouseEvent(
                              viewer.canvas,
                              java.awt.event.MouseEvent.MOUSE_CLICKED,
                              System.currentTimeMillis(),
                              0,
                              10,
                              10,
                              2,
                              false,
                              java.awt.event.MouseEvent.BUTTON1));
                      FullPhotoView twice = (FullPhotoView) field(viewer, "fullPhoto");
                      check(twice.isShowing(), "Double click opens enlargement");
                      twice.dispose();
                    });
                // Attribute UI uses deterministic provider-versioned fixtures; these are not public
                // place claims.
                SwingUtilities.invokeAndWait(
                    () -> {
                      Place place = (Place) field(viewer, "selectedPlace");
                      var fixture =
                          new Place(
                              place.fid(),
                              place.location(),
                              "",
                              place.overtureId(),
                              place.name(),
                              place.category(),
                              place.photoCount(),
                              place.source(),
                              place.photos(),
                              place.tags(),
                              new OvertureData(
                                  Map.of(
                                      "website",
                                      "https://example.com/fixture",
                                      "phone",
                                      "+41 00 000 00 00"),
                                  java.util.List.of("Example address — test fixture"),
                                  true));
                      set(viewer, "selectedPlace", fixture);
                      MappingPanel panel = (MappingPanel) field(viewer, "mapping");
                      panel.refresh();
                      GuiSmoke.findButton(panel, "Overture tags").doClick();
                    });
                Thread.sleep(300);
                capture("03-overture-reference-fixture.png");
                SwingUtilities.invokeAndWait(
                    () -> {
                      JDialog popup = findPopup();
                      check(popup != null, "Reference popup opened");
                      assertPopup(popup);
                      check(GuiSmoke.findButton(popup, "Copy") != null, "Reference can be copied");
                      check(
                          GuiSmoke.findButton(popup, "Replace…") == null
                              && GuiSmoke.findButton(popup, "Add") == null,
                          "Unlinked place is copy-only");
                      popup.dispose();
                      Place p = (Place) field(viewer, "selectedPlace");
                      var data = MainApplication.getLayerManager().getEditDataSet();
                      var node = new org.openstreetmap.josm.data.osm.Node(12345, 1);
                      node.setCoor(p.location());
                      node.put("website", "https://existing.example/fixture");
                      data.addPrimitive(node);
                      set(
                          viewer,
                          "selectedPlace",
                          new Place(
                              p.fid(),
                              p.location(),
                              "n12345",
                              p.overtureId(),
                              p.name(),
                              p.category(),
                              p.photoCount(),
                              Place.Source.OSM,
                              p.photos(),
                              p.tags(),
                              p.overture()));
                      GuiSmoke.findButton((MappingPanel) field(viewer, "mapping"), "Overture tags")
                          .doClick();
                    });
                Thread.sleep(300);
                capture("04-overture-comparison-fixture.png");
                SwingUtilities.invokeAndWait(
                    () -> {
                      JDialog popup = findPopup();
                      assertPopup(popup);
                      check(
                          GuiSmoke.findButton(popup, "Replace…") != null
                              && GuiSmoke.findButton(popup, "Add") != null,
                          "Linked object has add and explicit replace actions");
                      JTextField phone = findField(popup, "+41 00 000 00 00");
                      check(phone != null && phone.isEditable(), "Overture value is editable");
                      phone.setText("+41 11 111 11 11");
                      Container fields = phone.getParent();
                      Container row = fields.getParent();
                      GuiSmoke.findButton(row, "Add").doClick();
                      var data = MainApplication.getLayerManager().getEditDataSet();
                      var node =
                          data.getPrimitiveById(
                              new org.openstreetmap.josm.data.osm.SimplePrimitiveId(
                                  12345, org.openstreetmap.josm.data.osm.OsmPrimitiveType.NODE));
                      check(
                          "+41 11 111 11 11".equals(node.get("phone")),
                          "Popup applies the edited row value");
                      check(
                          GuiSmoke.findButton(popup, "Added") != null
                              && !GuiSmoke.findButton(popup, "Added").isEnabled(),
                          "Applied row is disabled");
                      check(
                          !findField(popup, "+41 11 111 11 11").isEnabled(),
                          "Applied value stays visible and greyed");
                      org.openstreetmap.josm.data.UndoRedoHandler.getInstance().undo();
                      check(
                          node.getKeys()
                              .equals(Map.of("website", "https://existing.example/fixture")),
                          "Popup edit is undoable without changing other tags");
                      popup.dispose();
                      viewer.destroy();
                    });
                System.out.println(
                    "MAPPING_GUI_PASS: live preset/photo metadata, count, selected ring, native"
                        + " docking/narrow layout, copy-only and editable Overture fixtures, native"
                        + " Undo; no uploads");
                System.exit(0);
              } catch (Throwable error) {
                error.printStackTrace();
                System.exit(1);
              }
            },
            "fotoshi-mapping-gui")
        .start();
    MainApplication.main(args);
  }

  private static JTextField findField(Container root, String text) {
    for (Component component : root.getComponents()) {
      if (component instanceof JTextField field && field.getText().equals(text)) return field;
      if (component instanceof Container child) {
        var found = findField(child, text);
        if (found != null) return found;
      }
    }
    return null;
  }

  private static JToggleButton findToggle(Container root, String text) {
    for (Component component : root.getComponents()) {
      if (component instanceof JToggleButton button && button.getText().equals(text)) return button;
      if (component instanceof Container child) {
        JToggleButton found = findToggle(child, text);
        if (found != null) return found;
      }
    }
    return null;
  }

  private static void assertPopup(JDialog popup) {
    Rectangle screen = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
    check(screen.contains(popup.getBounds()), "Attribute popup stays on screen");
    assertActions(popup, popup.getBounds());
  }

  private static void assertActions(Container container, Rectangle bounds) {
    for (Component component : container.getComponents()) {
      if (component instanceof JButton button && button.isShowing())
        check(
            bounds.contains(new Rectangle(button.getLocationOnScreen(), button.getSize())),
            "Popup action fits: " + button.getText());
      if (component instanceof Container child) assertActions(child, bounds);
    }
  }

  private static JDialog findPopup() {
    for (Window w : Window.getWindows())
      if (w instanceof JDialog d && d.isVisible() && d.getTitle().equals("Overture attributes"))
        return d;
    return null;
  }

  private static Object field(Object target, String name) {
    try {
      Field field = target.getClass().getDeclaredField(name);
      field.setAccessible(true);
      return field.get(target);
    } catch (ReflectiveOperationException error) {
      throw new AssertionError(error);
    }
  }

  private static void set(Object target, String name, Object value) {
    try {
      Field field = target.getClass().getDeclaredField(name);
      field.setAccessible(true);
      field.set(target, value);
    } catch (ReflectiveOperationException error) {
      throw new AssertionError(error);
    }
  }

  private static void waitFor(java.util.function.BooleanSupplier condition) throws Exception {
    for (int i = 0; i < 120; i++) {
      boolean[] done = {false};
      SwingUtilities.invokeAndWait(() -> done[0] = condition.getAsBoolean());
      if (done[0]) return;
      Thread.sleep(250);
    }
    SwingUtilities.invokeAndWait(
        () ->
            System.err.println(
                "Viewer status: "
                    + (viewer == null ? "absent" : ((JLabel) field(viewer, "notice")).getText())));
    throw new AssertionError("Timed out");
  }

  private static void capture(String file) throws Exception {
    Thread.sleep(300);
    ImageIO.write(
        new Robot().createScreenCapture(new Rectangle(0, 0, 1440, 900)),
        "png",
        output.resolve(file).toFile());
  }

  private static void check(boolean value, String text) {
    if (!value) throw new AssertionError(text);
  }
}
