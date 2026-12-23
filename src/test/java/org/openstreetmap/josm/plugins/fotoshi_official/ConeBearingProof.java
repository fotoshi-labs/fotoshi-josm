// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import java.awt.*;
import java.nio.file.*;
import javax.imageio.ImageIO;
import javax.swing.*;

/**
 * Screenshot the actual photo renderer with explicit cardinal bearings, enlarged for inspection.
 */
public final class ConeBearingProof {
  private ConeBearingProof() {}

  public static void main(String[] args) throws Exception {
    JFrame[] window = new JFrame[1];
    SwingUtilities.invokeAndWait(
        () -> {
          JFrame frame = new JFrame("Fotoshi camera bearing check — actual renderer, 2× scale");
          frame.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
          frame.setContentPane(
              new JPanel() {
                private static final long serialVersionUID = 1L;

                @Override
                protected void paintComponent(Graphics graphics) {
                  super.paintComponent(graphics);
                  Graphics2D g = (Graphics2D) graphics.create();
                  g.setColor(new Color(0x202325));
                  g.fillRect(0, 0, getWidth(), getHeight());
                  String[] names = {
                    "0° — North ↑", "90° — East →", "180° — South ↓", "270° — West ←"
                  };
                  for (int i = 0; i < 4; i++) {
                    int x = 110 + i * 230;
                    g.setColor(Color.WHITE);
                    g.drawString(names[i], x - 65, 30);
                    Graphics2D marker = (Graphics2D) g.create();
                    marker.translate(x, 120);
                    marker.scale(2, 2);
                    PhotoPositions.paint(
                        marker,
                        new Point(0, 0),
                        PhotoPositionsTest.photo("cardinal", null, i * 90.0),
                        true);
                    marker.dispose();
                    g.setColor(Color.LIGHT_GRAY);
                    g.drawString("camera dot", x - 35, 205);
                    Graphics2D ordinary = (Graphics2D) g.create();
                    ordinary.translate(x, 290);
                    ordinary.scale(2, 2);
                    PhotoPositions.paint(
                        ordinary,
                        new Point(0, 0),
                        PhotoPositionsTest.photo("ordinary", null, i * 90.0),
                        false);
                    ordinary.dispose();
                  }
                  g.setColor(Color.LIGHT_GRAY);
                  g.drawString(
                      "Tip at the camera dot. Fan widens in the recorded bearing direction. Width"
                          + " is illustrative, not measured FOV.",
                      28,
                      365);
                  g.dispose();
                }
              });
          frame.setBounds(20, 20, 940, 390);
          frame.setVisible(true);
          window[0] = frame;
        });
    new Robot().waitForIdle();
    Thread.sleep(300);
    Path out = Path.of(args.length == 0 ? ".cache/cone-bearing-check.png" : args[0]);
    Files.createDirectories(out.getParent());
    ImageIO.write(new Robot().createScreenCapture(window[0].getBounds()), "png", out.toFile());
    SwingUtilities.invokeAndWait(() -> window[0].dispose());
    System.out.println("CONE_BEARING_PROOF: actual renderer photographed at 0/90/180/270 degrees");
  }
}
