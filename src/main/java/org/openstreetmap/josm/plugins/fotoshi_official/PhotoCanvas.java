// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import static org.openstreetmap.josm.tools.I18n.tr;

import java.awt.*;
import java.awt.event.*;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import javax.swing.*;

/** Upright public rendition, letterboxed; crop always normalized to source pixels. */
final class PhotoCanvas extends JPanel {
  private static final long serialVersionUID = 1L;
  private transient BufferedImage image;
  private Point start, end;
  private transient Runnable cropChanged = () -> {};
  private String placeholder = tr("Select a photographed object on the map");

  PhotoCanvas() {
    setBackground(new Color(32, 35, 37));
    setPreferredSize(new Dimension(460, 350));
    MouseAdapter mouse =
        new MouseAdapter() {
          @Override
          public void mousePressed(MouseEvent e) {
            cropChanged.run();
            start = e.getPoint();
            end = start;
            repaint();
          }

          @Override
          public void mouseDragged(MouseEvent e) {
            end = e.getPoint();
            repaint();
          }
        };
    addMouseListener(mouse);
    addMouseMotionListener(mouse);
  }

  void onCropChanged(Runnable listener) {
    cropChanged = listener;
  }

  boolean hasImage() {
    return image != null;
  }

  void setImage(BufferedImage next) {
    if (image != null) image.flush();
    image = next;
    start = null;
    end = null;
    repaint();
  }

  void setPlaceholder(String message) {
    setImage(null);
    placeholder = message;
    repaint();
  }

  static Rectangle2D.Double imageBounds(int width, int height, int sourceWidth, int sourceHeight) {
    double scale = Math.min((double) width / sourceWidth, (double) height / sourceHeight);
    double w = sourceWidth * scale, h = sourceHeight * scale;
    return new Rectangle2D.Double((width - w) / 2, (height - h) / 2, w, h);
  }

  static Rectangle2D.Double crop(Rectangle2D bounds, Point a, Point b) {
    Rectangle2D intersection =
        bounds.createIntersection(
            new Rectangle(
                Math.min(a.x, b.x), Math.min(a.y, b.y), Math.abs(a.x - b.x), Math.abs(a.y - b.y)));
    if (intersection.isEmpty()) return null;
    return new Rectangle2D.Double(
        (intersection.getX() - bounds.getX()) / bounds.getWidth(),
        (intersection.getY() - bounds.getY()) / bounds.getHeight(),
        intersection.getWidth() / bounds.getWidth(),
        intersection.getHeight() / bounds.getHeight());
  }

  Rectangle2D.Double crop() {
    return image == null || start == null || end == null
        ? null
        : crop(
            imageBounds(getWidth(), getHeight(), image.getWidth(), image.getHeight()), start, end);
  }

  @Override
  protected void paintComponent(Graphics graphics) {
    super.paintComponent(graphics);
    Graphics2D g = (Graphics2D) graphics.create();
    try {
      if (image == null) {
        g.setColor(Color.LIGHT_GRAY);
        g.drawString(placeholder, 22, getHeight() / 2);
        return;
      }
      Rectangle2D r = imageBounds(getWidth(), getHeight(), image.getWidth(), image.getHeight());
      g.setRenderingHint(
          RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
      g.drawImage(
          image, (int) r.getX(), (int) r.getY(), (int) r.getWidth(), (int) r.getHeight(), null);
      Rectangle2D c = crop();
      if (c != null) {
        g.setColor(new Color(255, 165, 56));
        g.setStroke(new BasicStroke(2));
        g.draw(
            new Rectangle2D.Double(
                r.getX() + c.getX() * r.getWidth(),
                r.getY() + c.getY() * r.getHeight(),
                c.getWidth() * r.getWidth(),
                c.getHeight() * r.getHeight()));
      }
    } finally {
      g.dispose();
    }
  }
}
