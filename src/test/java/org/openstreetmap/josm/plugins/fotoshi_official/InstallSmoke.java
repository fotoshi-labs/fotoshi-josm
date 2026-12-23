// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import java.awt.*;
import java.nio.file.*;
import javax.imageio.ImageIO;
import javax.swing.*;
import org.openstreetmap.josm.gui.MainApplication;
import org.openstreetmap.josm.plugins.PluginHandler;

/** Native startup proof with the plugin loaded only from the profile's installed JAR. */
public final class InstallSmoke {
  private InstallSmoke() {}

  private static void assertControls(Container root, Rectangle window) {
    for (Component component : root.getComponents()) {
      if (component instanceof JButton button && button.isShowing()) {
        Rectangle bounds = new Rectangle(button.getLocationOnScreen(), button.getSize());
        if (!window.contains(bounds))
          throw new AssertionError("Clipped control: " + button.getText());
      }
      if (component instanceof Container child) assertControls(child, window);
    }
  }

  private static JButton findButton(Container root, String label) {
    for (Component child : root.getComponents()) {
      if (child instanceof JButton button && button.isShowing() && label.equals(button.getText()))
        return button;
      if (child instanceof Container container) {
        JButton result = findButton(container, label);
        if (result != null) return result;
      }
    }
    return null;
  }

  private static AbstractButton findToggle(Container root, String label) {
    for (Component child : root.getComponents()) {
      if (child instanceof JToggleButton button
          && button.isShowing()
          && label.equals(button.getText())) return button;
      if (child instanceof Container container) {
        AbstractButton result = findToggle(container, label);
        if (result != null) return result;
      }
    }
    return null;
  }

  public static void main(String[] args) {
    new Thread(
            () -> {
              try {
                for (int i = 0; i < 120 && MainApplication.getMap() == null; i++) Thread.sleep(500);
                SwingUtilities.invokeAndWait(
                    () -> {
                      if (GraphicsEnvironment.isHeadless())
                        throw new AssertionError("Graphical session required");
                      String pluginId =
                          System.getProperty("fotoshi.test.pluginId", "fotoshi_official");
                      Object plugin = PluginHandler.getPlugin(pluginId);
                      if (plugin == null) throw new AssertionError("Installed plugin not loaded");
                      String location =
                          plugin
                              .getClass()
                              .getProtectionDomain()
                              .getCodeSource()
                              .getLocation()
                              .toString();
                      if (!location.endsWith("/plugins/" + pluginId + ".jar"))
                        throw new AssertionError("Unexpected plugin location: " + location);
                      MainApplication.getMainFrame().setBounds(20, 20, 1000, 700);
                      var menu = MainApplication.getMenu().imageryMenu;
                      for (int i = 0; i < menu.getItemCount(); i++) {
                        var item = menu.getItem(i);
                        if (item != null
                            && org.openstreetmap.josm.tools.I18n.tr("Fotoshi | Place Photos")
                                .equals(item.getText())) item.doClick();
                      }
                      long layers =
                          MainApplication.getLayerManager().getLayers().stream()
                              .filter(
                                  layer -> layer.getClass().getSimpleName().equals("CoverageLayer"))
                              .count();
                      if (layers != 1)
                        throw new AssertionError("Plugin menu did not create a layer");
                      if (java.util.Arrays.stream(Window.getWindows())
                          .noneMatch(
                              window ->
                                  window instanceof JDialog dialog
                                      && dialog
                                          .getTitle()
                                          .equals(
                                              org.openstreetmap.josm.tools.I18n.tr(
                                                  "Fotoshi | Place Photos"))
                                      && dialog.isVisible()))
                        throw new AssertionError("Viewer missing");
                    });
                Thread.sleep(1000);
                SwingUtilities.invokeAndWait(
                    () -> {
                      Rectangle available =
                          GraphicsEnvironment.getLocalGraphicsEnvironment()
                              .getMaximumWindowBounds();
                      for (Window window : Window.getWindows())
                        if (window instanceof JDialog dialog
                            && dialog
                                .getTitle()
                                .equals(
                                    org.openstreetmap.josm.tools.I18n.tr(
                                        "Fotoshi | Place Photos"))) {
                          if (!available.contains(dialog.getBounds()))
                            throw new AssertionError("Viewer exceeds usable desktop");
                          assertControls(dialog.getContentPane(), dialog.getBounds());
                        }
                    });
                Path out =
                    Path.of(
                        System.getProperty("fotoshi.screenshots", ".cache/install-screenshots"));
                Files.createDirectories(out);
                Robot robot = new Robot();
                Rectangle screen =
                    GraphicsEnvironment.getLocalGraphicsEnvironment()
                        .getDefaultScreenDevice()
                        .getDefaultConfiguration()
                        .getBounds();
                ImageIO.write(
                    robot.createScreenCapture(screen),
                    "png",
                    out.resolve("installed-native.png").toFile());
                SwingUtilities.invokeAndWait(
                    () -> {
                      for (Window window : Window.getWindows())
                        if (window instanceof JDialog dialog
                            && dialog
                                .getTitle()
                                .equals(
                                    org.openstreetmap.josm.tools.I18n.tr(
                                        "Fotoshi | Place Photos"))) {
                          JButton link = findButton(dialog, "Go to Review mode");
                          if (link == null) throw new AssertionError("Welcome review link missing");
                          link.doClick();
                          dialog.validate();
                          if (findButton(dialog, "Start review") == null)
                            throw new AssertionError("Welcome link did not open Review");
                          AbstractButton filters = findToggle(dialog, "Filters");
                          if (filters == null) throw new AssertionError("Review filters missing");
                          filters.doClick();
                          dialog.validate();
                          if (findButton(dialog, "Apply") == null)
                            throw new AssertionError("User filter missing");
                          assertControls(dialog.getContentPane(), dialog.getBounds());
                          filters.doClick();
                        }
                    });
                Thread.sleep(300);
                ImageIO.write(
                    robot.createScreenCapture(screen),
                    "png",
                    out.resolve("review-queue.png").toFile());
                SwingUtilities.invokeAndWait(
                    () -> {
                      for (Window window : Window.getWindows())
                        if (window instanceof JDialog dialog
                            && dialog.getTitle().equals("Fotoshi | Place Photos"))
                          dialog.setVisible(false);
                    });
                Thread.sleep(300);
                ImageIO.write(
                    robot.createScreenCapture(screen),
                    "png",
                    out.resolve("layer-icon.png").toFile());
                JButton[] legendHelp = new JButton[1];
                SwingUtilities.invokeAndWait(
                    () -> legendHelp[0] = findButton(MainApplication.getMainFrame(), "?"));
                if (legendHelp[0] == null) throw new AssertionError("Legend help missing");
                SwingUtilities.invokeLater(legendHelp[0]::doClick);
                JDialog[] help = new JDialog[1];
                for (int attempt = 0; attempt < 20 && help[0] == null; attempt++) {
                  Thread.sleep(100);
                  SwingUtilities.invokeAndWait(
                      () -> {
                        for (Window window : Window.getWindows())
                          if (window instanceof JDialog dialog
                              && dialog.isShowing()
                              && dialog.getTitle().equals("About photographed places"))
                            help[0] = dialog;
                      });
                }
                if (help[0] == null) throw new AssertionError("Legend help did not open");
                ImageIO.write(
                    robot.createScreenCapture(help[0].getBounds()),
                    "png",
                    out.resolve("osm-status-help.png").toFile());
                SwingUtilities.invokeAndWait(help[0]::dispose);
                System.out.println(
                    "INSTALL_SMOKE_PASS: "
                        + System.getProperty("os.name")
                        + "; profile-installed JAR, enabled plugin, layer and viewer opened");
                System.exit(0);
              } catch (Throwable error) {
                error.printStackTrace();
                System.exit(1);
              }
            },
            "fotoshi-install-proof")
        .start();
    MainApplication.main(args);
  }
}
