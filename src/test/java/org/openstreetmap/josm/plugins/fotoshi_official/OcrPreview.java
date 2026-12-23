// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import javax.swing.SwingUtilities;
import org.openstreetmap.josm.gui.MainApplication;

/** Offline interactive preview of the real result dialog, without an OCR API call. */
public final class OcrPreview {
  private OcrPreview() {}

  public static void main(String[] args) {
    new Thread(
            () -> {
              try {
                for (int i = 0;
                    i < 240
                        && (MainApplication.getMenu() == null
                            || MainApplication.getMainFrame() == null
                            || !MainApplication.getMainFrame().isShowing());
                    i++) Thread.sleep(250);
                SwingUtilities.invokeLater(
                    () -> {
                      org.openstreetmap.josm.tools.I18n.addTexts(
                          new java.io.File("dist/fotoshi_official.jar"));
                      PhotoViewer viewer = new PhotoViewer();
                      viewer.show();
                      viewer.showTextResult(
                          new TextExtraction.Result(
                              "Preview fixture — no OCR request\n\n"
                                  + "Monday-Friday 9am-5pm\n\n"
                                  + "Mo-Fr 09:00-12:00,13:00-18:00\n\n"
                                  + "Segunda a Sexta 09h00-18h00\n\n"
                                  + "Montag-Freitag 9.00-17.00\n\n"
                                  + "Fr 20:00-02:00\n\n"
                                  + "24/7\n\n"
                                  + "Ambiguous: Mon-Fri 9-5pm\n\n"
                                  + "Mo-Fr 09:00-17:00; PH off\n",
                              false));
                    });
              } catch (InterruptedException error) {
                Thread.currentThread().interrupt();
              }
            },
            "fotoshi-offline-ocr-preview")
        .start();
    MainApplication.main(args);
  }
}
