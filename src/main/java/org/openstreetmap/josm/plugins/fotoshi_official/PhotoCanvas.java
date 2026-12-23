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
  private Point start, end, panStart;
  private Rectangle2D.Double selection;
  private double zoom = 1, offsetX, offsetY;
  private final JButton zoomIn = new ViewerButton("+"),
      zoomOut = new ViewerButton("−"),
      fit = new ViewerButton("");
  private final JPanel controls = new JPanel(new GridLayout(0, 1, 0, 3));
  private JComponent overlayAction;
  private JComponent welcome;
  private boolean dragging;
  private transient Runnable enlarge = () -> {};
  private final JTextArea cropPrompt =
      new JTextArea(tr("Draw a box around the text.")) {
        @Override
        public boolean contains(int x, int y) {
          return false; // Pointer events still reach the photo beneath the banner.
        }
      };
  private boolean cropMode;
  private transient Runnable cropChanged = () -> {};
  private String placeholder = tr("Select a photographed object on the map");

  PhotoCanvas() {
    setBackground(new Color(32, 35, 37));
    setPreferredSize(new Dimension(460, 350));
    setLayout(null);
    fit.setToolTipText(tr("Fit photo"));
    fit.getAccessibleContext().setAccessibleName(tr("Fit photo"));
    fit.setIcon(
        new Icon() {
          public int getIconWidth() {
            return 16;
          }

          public int getIconHeight() {
            return 16;
          }

          public void paintIcon(Component component, Graphics graphics, int x, int y) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.translate(x, y);
            g.setColor(
                component.isEnabled()
                    ? component.getForeground()
                    : UIManager.getColor("Label.disabledForeground"));
            g.setStroke(new BasicStroke(1.5f));
            for (int i = 0; i < 4; i++) {
              g.drawLine(2, 6, 2, 2);
              g.drawLine(2, 2, 6, 2);
              g.rotate(Math.PI / 2, 8, 8);
            }
            g.dispose();
          }
        });
    controls.setOpaque(false);
    zoomIn.setToolTipText(tr("Zoom in on photo"));
    zoomOut.setToolTipText(tr("Zoom out of photo"));
    zoomIn.getAccessibleContext().setAccessibleName(tr("Zoom in on photo"));
    zoomOut.getAccessibleContext().setAccessibleName(tr("Zoom out of photo"));
    zoomIn.addActionListener(e -> zoomAt(1.25, new Point(getWidth() / 2, getHeight() / 2)));
    zoomOut.addActionListener(e -> zoomAt(1 / 1.25, new Point(getWidth() / 2, getHeight() / 2)));
    fit.addActionListener(
        e -> {
          zoom = 1;
          offsetX = offsetY = 0;
          updateZoom();
          repaint();
        });
    controls.add(fit);
    controls.add(zoomIn);
    controls.add(zoomOut);
    add(controls);
    cropPrompt.setEditable(false);
    cropPrompt.setFocusable(false);
    cropPrompt.setLineWrap(true);
    cropPrompt.setWrapStyleWord(true);
    cropPrompt.setBackground(new Color(0xA84400));
    cropPrompt.setForeground(Color.WHITE);
    cropPrompt.setFont(UIManager.getFont("Label.font"));
    cropPrompt.setBorder(BorderFactory.createEmptyBorder(5, 8, 5, 8));
    cropPrompt.setVisible(false);
    add(cropPrompt);
    setToolTipText(tr("Wheel: zoom; Shift-drag or right-drag: pan"));
    updateZoom();
    MouseAdapter mouse =
        new MouseAdapter() {
          @Override
          public void mouseClicked(MouseEvent e) {
            if (e.getClickCount() == 2 && image != null) enlarge.run();
          }

          @Override
          public void mousePressed(MouseEvent e) {
            if (e.getClickCount() > 1) return;
            if (SwingUtilities.isRightMouseButton(e) || e.isShiftDown()) {
              panStart = e.getPoint();
              return;
            }
            if (!SwingUtilities.isLeftMouseButton(e) && e.getButton() != MouseEvent.NOBUTTON)
              return;
            if (!cropMode) return;
            panStart = null;
            dragging = false;
            start = e.getPoint();
            end = start;
            repaint();
          }

          @Override
          public void mouseReleased(MouseEvent e) {
            panStart = null;
            repaint();
          }

          @Override
          public void mouseDragged(MouseEvent e) {
            if (image == null) return;
            if (panStart != null) {
              offsetX += e.getX() - panStart.x;
              offsetY += e.getY() - panStart.y;
              panStart = e.getPoint();
              photoBounds();
              repaint();
              return;
            }
            if (start == null) return;
            dragging = true;
            end = e.getPoint();
            selection = crop(photoBounds(), start, end);
            cropChanged.run();
            repaint();
          }
        };
    addMouseWheelListener(
        e -> {
          if (image != null) {
            zoomAt(Math.pow(1.25, -e.getPreciseWheelRotation()), e.getPoint());
            e.consume();
          }
        });
    addMouseListener(mouse);
    addMouseMotionListener(mouse);
  }

  @Override
  public void doLayout() {
    int width = Math.max(30, controls.getPreferredSize().width);
    int height = controls.getPreferredSize().height;
    int bannerHeight = 0;
    if (cropPrompt.isVisible()) {
      cropPrompt.setSize(getWidth(), Short.MAX_VALUE);
      bannerHeight = cropPrompt.getPreferredSize().height;
      cropPrompt.setBounds(0, getHeight() - bannerHeight, getWidth(), bannerHeight);
    }
    controls.setBounds(
        Math.max(0, getWidth() - width - 5),
        Math.max(0, getHeight() - height - bannerHeight - 5),
        width,
        height);
    if (welcome != null) {
      Dimension size = welcome.getPreferredSize();
      welcome.setBounds(0, Math.max(0, (getHeight() - size.height) / 2), getWidth(), size.height);
    }
  }

  void showWelcome(Runnable openReview) {
    if (welcome != null) remove(welcome);
    JPanel panel = new JPanel(new GridLayout(0, 1, 0, 4));
    panel.setOpaque(false);
    JLabel prompt =
        new JLabel(tr("Click a place on the map to view photos."), SwingConstants.CENTER);
    prompt.setForeground(Color.WHITE);
    panel.add(prompt);
    JButton review = new JButton(tr("Go to Review mode"));
    review.setContentAreaFilled(false);
    review.setBorderPainted(false);
    review.setMargin(new Insets(0, 0, 0, 0));
    review.setForeground(new Color(0xFFD98A));
    review.setFont(
        review
            .getFont()
            .deriveFont(
                java.util.Map.of(
                    java.awt.font.TextAttribute.UNDERLINE,
                    java.awt.font.TextAttribute.UNDERLINE_ON)));
    review.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    review.addActionListener(e -> openReview.run());
    JPanel link = new JPanel(new FlowLayout(FlowLayout.CENTER, 4, 0));
    link.setOpaque(false);
    JLabel or = new JLabel(tr("or"));
    or.setForeground(Color.WHITE);
    link.add(or);
    link.add(review);
    if (openReview != null) panel.add(link);
    welcome = panel;
    add(welcome);
    revalidate();
  }

  void setOverlayAction(JComponent action) {
    if (overlayAction != null) controls.remove(overlayAction);
    overlayAction = action;
    if (action != null) controls.add(action, 0);
    revalidate();
    repaint();
  }

  BufferedImage image() {
    return image;
  }

  void onEnlarge(Runnable listener) {
    enlarge = listener;
  }

  void setCropMode(boolean enabled) {
    cropMode = enabled;
    cropPrompt.setVisible(enabled);
    doLayout();
    start = end = null;
    selection = null;
    dragging = false;
    setCursor(
        enabled ? Cursor.getPredefinedCursor(Cursor.CROSSHAIR_CURSOR) : Cursor.getDefaultCursor());
    repaint();
  }

  void onCropChanged(Runnable listener) {
    cropChanged = listener;
  }

  boolean hasImage() {
    return image != null;
  }

  void setImage(BufferedImage next) {
    if (welcome != null) welcome.setVisible(false);
    if (image != null) image.flush();
    image = next;
    start = null;
    end = null;
    selection = null;
    panStart = null;
    zoom = 1;
    offsetX = offsetY = 0;
    updateZoom();
    dragging = false;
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
    return selection == null ? null : (Rectangle2D.Double) selection.clone();
  }

  double zoom() {
    return zoom;
  }

  Rectangle2D.Double photoBounds() {
    if (image == null) return new Rectangle2D.Double();
    var fitBounds = imageBounds(getWidth(), getHeight(), image.getWidth(), image.getHeight());
    double width = fitBounds.width * zoom, height = fitBounds.height * zoom;
    double maxX = Math.max(0, (width - getWidth()) / 2);
    double maxY = Math.max(0, (height - getHeight()) / 2);
    offsetX = Math.max(-maxX, Math.min(maxX, offsetX));
    offsetY = Math.max(-maxY, Math.min(maxY, offsetY));
    return new Rectangle2D.Double(
        (getWidth() - width) / 2 + offsetX, (getHeight() - height) / 2 + offsetY, width, height);
  }

  void zoomAt(double factor, Point anchor) {
    if (image == null || !Double.isFinite(factor) || factor <= 0) return;
    var before = photoBounds();
    double next = Math.max(1, Math.min(16, zoom * factor));
    double ratio = next / zoom;
    offsetX = anchor.x - (anchor.x - before.x) * ratio - (getWidth() - before.width * ratio) / 2;
    offsetY = anchor.y - (anchor.y - before.y) * ratio - (getHeight() - before.height * ratio) / 2;
    zoom = next;
    photoBounds();
    updateZoom();
    repaint();
  }

  private void updateZoom() {
    zoomIn.setEnabled(image != null && zoom < 16);
    zoomOut.setEnabled(image != null && zoom > 1);
    fit.setEnabled(image != null && zoom > 1);
  }

  @Override
  protected void paintComponent(Graphics graphics) {
    super.paintComponent(graphics);
    Graphics2D g = (Graphics2D) graphics.create();
    try {
      if (image == null) {
        g.setColor(Color.LIGHT_GRAY);
        if (welcome == null || !welcome.isVisible()) g.drawString(placeholder, 22, getHeight() / 2);
        return;
      }
      Rectangle2D r = photoBounds();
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
