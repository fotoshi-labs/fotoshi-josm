// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import static org.openstreetmap.josm.tools.I18n.tr;

import java.awt.*;
import java.awt.event.*;
import java.awt.image.BufferedImage;
import javax.swing.*;

/**
 * Temporary photo-only enlargement. Uses the loaded public rendition; leaves the dock untouched.
 */
final class FullPhotoView extends JDialog {
  private static final long serialVersionUID = 1L;
  private final transient BufferedImage image;
  private boolean actualSize;

  FullPhotoView(Component owner, BufferedImage image, String attribution) {
    super(SwingUtilities.getWindowAncestor(owner));
    this.image = image;
    setTitle(tr("Fotoshi · Full-screen photo"));
    setModal(false);
    setUndecorated(true);
    JPanel content = new JPanel(new BorderLayout());
    content.setBackground(new Color(0x202325));
    PhotoPanel picture = new PhotoPanel();
    JScrollPane scroll = new JScrollPane(picture);
    scroll.setBorder(null);
    content.add(scroll);
    JPanel toolbar = new JPanel(new FlowLayout(FlowLayout.RIGHT));
    JToggleButton zoom = new JToggleButton(tr("1:1 pixels"));
    zoom.setToolTipText(tr("Toggle fit-to-screen and actual pixels of the loaded photo"));
    zoom.addActionListener(
        e -> {
          actualSize = zoom.isSelected();
          picture.revalidate();
          picture.repaint();
        });
    toolbar.add(zoom);
    JButton close = new JButton(tr("Close (Esc)"));
    close.addActionListener(e -> dispose());
    toolbar.add(close);
    JPanel header = new JPanel(new BorderLayout());
    JLabel credit = new JLabel();
    credit.putClientProperty("html.disable", true);
    credit.setText(attribution);
    credit.setFont(
        credit.getFont().deriveFont(Font.PLAIN, Math.max(10f, credit.getFont().getSize2D() - 1f)));
    credit.setBorder(BorderFactory.createEmptyBorder(0, 12, 0, 0));
    header.add(credit, BorderLayout.CENTER);
    header.add(toolbar, BorderLayout.EAST);
    content.add(header, BorderLayout.NORTH);
    setContentPane(content);
    getRootPane()
        .getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
        .put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "close");
    getRootPane()
        .getActionMap()
        .put(
            "close",
            new AbstractAction() {
              private static final long serialVersionUID = 1L;

              @Override
              public void actionPerformed(ActionEvent e) {
                dispose();
              }
            });
    GraphicsConfiguration configuration = owner.getGraphicsConfiguration();
    if (configuration == null)
      configuration =
          GraphicsEnvironment.getLocalGraphicsEnvironment()
              .getDefaultScreenDevice()
              .getDefaultConfiguration();
    setBounds(configuration.getBounds());
    setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
  }

  private final class PhotoPanel extends JPanel implements Scrollable {
    private static final long serialVersionUID = 1L;

    PhotoPanel() {
      setBackground(new Color(0x202325));
    }

    @Override
    public Dimension getPreferredSize() {
      return new Dimension(image.getWidth(), image.getHeight());
    }

    @Override
    protected void paintComponent(Graphics graphics) {
      super.paintComponent(graphics);
      var bounds =
          actualSize
              ? new Rectangle(
                  Math.max(0, (getWidth() - image.getWidth()) / 2),
                  Math.max(0, (getHeight() - image.getHeight()) / 2),
                  image.getWidth(),
                  image.getHeight())
              : PhotoCanvas.imageBounds(
                  getWidth(), getHeight(), image.getWidth(), image.getHeight());
      graphics.drawImage(
          image,
          (int) bounds.getX(),
          (int) bounds.getY(),
          (int) bounds.getWidth(),
          (int) bounds.getHeight(),
          null);
    }

    @Override
    public Dimension getPreferredScrollableViewportSize() {
      return getPreferredSize();
    }

    @Override
    public boolean getScrollableTracksViewportWidth() {
      return !actualSize
          || getParent() instanceof JViewport viewport && viewport.getWidth() >= image.getWidth();
    }

    @Override
    public boolean getScrollableTracksViewportHeight() {
      return !actualSize
          || getParent() instanceof JViewport viewport && viewport.getHeight() >= image.getHeight();
    }

    @Override
    public int getScrollableUnitIncrement(Rectangle r, int orientation, int direction) {
      return 32;
    }

    @Override
    public int getScrollableBlockIncrement(Rectangle r, int orientation, int direction) {
      return Math.max(32, (orientation == SwingConstants.VERTICAL ? r.height : r.width) - 32);
    }
  }
}
