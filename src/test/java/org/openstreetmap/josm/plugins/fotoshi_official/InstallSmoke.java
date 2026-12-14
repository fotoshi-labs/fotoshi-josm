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

  public static void main(String[] args) {
    new Thread(
            () -> {
              try {
                for (int i = 0; i < 120 && MainApplication.getMap() == null; i++) Thread.sleep(500);
                SwingUtilities.invokeAndWait(
                    () -> {
                      if (GraphicsEnvironment.isHeadless())
                        throw new AssertionError("Graphical session required");
                      Object plugin = PluginHandler.getPlugin("fotoshi_official");
                      if (plugin == null) throw new AssertionError("Installed plugin not loaded");
                      String location =
                          plugin
                              .getClass()
                              .getProtectionDomain()
                              .getCodeSource()
                              .getLocation()
                              .toString();
                      if (!location.endsWith("/plugins/fotoshi_official.jar"))
                        throw new AssertionError("Unexpected plugin location: " + location);
                      MainApplication.getMainFrame().setBounds(20, 20, 1000, 700);
                      var menu = MainApplication.getMenu().imageryMenu;
                      for (int i = 0; i < menu.getItemCount(); i++) {
                        var item = menu.getItem(i);
                        if (item != null && "Fotoshi Coverage".equals(item.getText()))
                          item.doClick();
                      }
                      long layers =
                          MainApplication.getLayerManager().getLayers().stream()
                              .filter(
                                  layer -> layer.getClass().getSimpleName().equals("CoverageLayer"))
                              .count();
                      if (layers != 1)
                        throw new AssertionError("Plugin menu did not create a layer");
                      try {
                        var field = plugin.getClass().getDeclaredField("viewer");
                        field.setAccessible(true);
                        Object viewer = field.get(plugin);
                        var show = viewer.getClass().getDeclaredMethod("show");
                        show.setAccessible(true);
                        show.invoke(viewer);
                      } catch (ReflectiveOperationException error) {
                        throw new AssertionError(error);
                      }
                      if (java.util.Arrays.stream(Window.getWindows())
                          .noneMatch(
                              window ->
                                  window instanceof JDialog dialog
                                      && dialog.getTitle().equals("Fotoshi · Photos")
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
                            && dialog.getTitle().equals("Fotoshi · Photos")) {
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
