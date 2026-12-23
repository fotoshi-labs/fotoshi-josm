// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import ch.poole.openinghoursparser.OpeningHoursParser;
import ch.poole.openinghoursparser.Util;
import java.io.StringReader;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.function.BooleanSupplier;
import javax.swing.*;

public final class OpeningHoursTest {
  private OpeningHoursTest() {}

  private static int cases;

  public static void main(String[] args) throws Exception {
    good("Monday-Friday 9am-5pm", "Mo-Fr 09:00-17:00");
    good("Mo-Fr 09:00-12:00,13:00-18:00", "Mo-Fr 09:00-12:00,13:00-18:00");
    good("Segunda a Sexta 09h00-18h00", "Mo-Fr 09:00-18:00");
    good("segunda-feira a sexta-feira 09h00 às 18h00", "Mo-Fr 09:00-18:00");
    good("terça-feira 09h00-17h30", "Tu 09:00-17:30");
    good("Sábado 09h00-12h00", "Sa 09:00-12:00");
    good("Montag-Freitag 9.00-17.00", "Mo-Fr 09:00-17:00");
    good("Di-Do 09.00 bis 17.30", "Tu-Th 09:00-17:30");
    good("Fr 20:00-02:00", "Fr 20:00-02:00");
    good("24/7", "24/7");
    good(
        "ÖFFNUNGSZEITEN\n"
            + "Dienstag bis Freitag\n"
            + "09:00 - 12:00\n"
            + "13:00 - 19:00\n"
            + "Samstag\n"
            + "08:00 - 17:00\n"
            + "Montag Geschlossen",
        "Tu-Fr 09:00-12:00,13:00-19:00; Sa 08:00-17:00; Mo off");
    good(
        "Dienstag bis Freitag\n09:00-12:00\n13:00-19:00\nSamstag\n08:00-17:00\nMontag\nGeschlossen",
        "Tu-Fr 09:00-12:00,13:00-19:00; Sa 08:00-17:00; Mo off");
    good("Mo-Fr 09:00-12:00\n13:00-18:00", "Mo-Fr 09:00-12:00,13:00-18:00");
    good("Mo closed", "Mo off");
    good(
        "Horário de funcionamento\nSegunda a Sexta\n09h00-18h00\nSábado Fechado",
        "Mo-Fr 09:00-18:00; Sa off");
    good("Mo 12am-12pm", "Mo 00:00-12:00");
    good("Su 09:00-24:00", "Su 09:00-24:00");
    good("Mo,We,Fr 09:00-17:00", "Mo,We,Fr 09:00-17:00");
    good("Fr-Mo 09:00-17:00", "Fr-Mo 09:00-17:00");
    good("Mo-Fr 09:00-17:00\nSa 10:00-12:00", "Mo-Fr 09:00-17:00; Sa 10:00-12:00");
    good("\u00a0Mo–Fr\u00a009:00–17:00\u00a0", "Mo-Fr 09:00-17:00");
    good("Mo-Fr: 09:00-17:00", "Mo-Fr 09:00-17:00");
    good("Fr 20:00-02:00; Sa 09:00-17:00", "Fr 20:00-02:00; Sa 09:00-17:00");
    for (String value :
        new String[] {
          "Mon-Fri 9-5pm",
          "Mo-Fr 9am-17:00",
          "Mo-Fr 9-17",
          "Mo-Fr 9-5",
          "Mo 25:00-26:00",
          "Mo 09:60-17:00",
          "Mo 24:00-17:00",
          "Mo 09:00-24:01",
          "Mo 0am-5pm",
          "Mo 13am-5pm",
          "Mo 09:00-09:00",
          "Mo 9:0-17:00",
          "Open daily",
          "Call 09:00-17:00",
          "Monday-Friday 9am-5pm except holidays",
          "Mo-Fr 09:00-17:00; PH off",
          "PH off",
          "May-Sep Mo-Fr 09:00-17:00",
          "Mo-Fr 09:00-17:00\nClosed in winter",
          "Mo-Fr 09:00-17:00 || 24/7",
          "Mo-Fr 09:00-17:00; Mo 18:00-20:00",
          "Mo 09:00-12:00\nMo 13:00-18:00",
          "Mo,Mo 09:00-17:00",
          "Mo-Fr,We 09:00-17:00",
          "Mo 09:00-13:00,12:00-18:00",
          "Fr 20:00-02:00; Sa 01:00-03:00",
          "Su 20:00-02:00; Mo 01:00-03:00",
          "Mo-Fr 09:00-17:00;",
          "",
          "  ",
          "24/7 except holidays",
          "24/7; PH off",
          "Mo-Fr 09:00-17:00 unknown",
          "Öffnungszeiten\nMo-Fr 09:00-17:00\nWinter geschlossen",
          "Öffnungszeiten\nDienstag bis Freitag\n09:00-12:00\nPREISLISTE\nMänner 28.-",
          "Mo geschlossen außer Feiertage",
          "Mo\n09:00-12:00\nGeschlossen",
          "Mo geschlossen; Mo 09:00-12:00",
          "Öffnungszeiten",
          "Closed",
          "Mo-Fr 09:00-17:00 + Sa 09:00-12:00",
          "Mo sunrise-sunset",
          "Mo-Fr 09:00-17:00 \"winter only\"",
          "x".repeat(4097)
        }) bad(value);
    testEditing();
    testWholeText();
    testRepeatedFormatting();
    testStaleResults();
    System.out.println(
        "OPENING_HOURS_TEST_PASS: "
            + cases
            + " parser/format cases; selection, disabled state, no-edit errors, undo, manual edits,"
            + " async cancellation and reset");
  }

  private static void good(String input, String expected) throws Exception {
    String actual = OpeningHoursFormatter.format(input);
    check(actual.equals(expected), input + " => " + actual);
    check(
        Util.rulesToOpeningHoursString(
                new OpeningHoursParser(new StringReader(actual)).rules(true, false))
            .equals(actual),
        "Strict validation");
    cases++;
  }

  private static void bad(String input) throws Exception {
    try {
      OpeningHoursFormatter.format(input);
      throw new AssertionError("Accepted: " + input);
    } catch (OpeningHoursFormatter.FormattingException expected) {
      cases++;
    }
  }

  private static void testEditing() throws Exception {
    AtomicReference<OcrTextPanel> reference = new AtomicReference<>();
    String prefix = "Café\nHours: ",
        hours = "Monday-Friday 9am-5pm",
        suffix = "\nExcept holidays — review manually";
    String original = prefix + hours + suffix;
    SwingUtilities.invokeAndWait(
        () -> {
          OcrTextPanel panel = new OcrTextPanel(original, false);
          reference.set(panel);
          check(panel.format.isEnabled() && !panel.undo.isEnabled(), "Always available");
          panel.text.select(4, 5);
          check(panel.format.isEnabled(), "Whitespace does not hide action");
          panel.reset("\u00a0\t ", false);
          panel.text.selectAll();
          check(panel.format.isEnabled(), "Whitespace selection keeps action available");
          panel.reset(original, false);
          // Backward selection must also be restored exactly by Undo.
          panel.text.getCaret().setDot(prefix.length() + hours.length());
          panel.text.getCaret().moveDot(prefix.length());
          check(panel.format.isEnabled(), "Selected hours enabled");
          panel.format.doClick();
          check(!panel.format.isEnabled(), "Busy disabled");
        });
    OcrTextPanel panel = reference.get();
    await(() -> panel.undo.isEnabled(), "Format completed");
    SwingUtilities.invokeAndWait(
        () -> {
          check(
              panel.text.getText().equals(prefix + "Mo-Fr 09:00-17:00" + suffix),
              "Surroundings retained");
          check(
              "Mo-Fr 09:00-17:00".equals(panel.text.getSelectedText()),
              "Formatted selection retained for copy");
          panel.undo.doClick();
          check(panel.text.getText().equals(original), "Exact original restored");
          check(
              panel.text.getCaret().getDot() == prefix.length()
                  && panel.text.getCaret().getMark() == prefix.length() + hours.length(),
              "Backward selection restored");
          check(!panel.undo.isEnabled(), "Undo consumed");
          panel.format.doClick();
        });
    await(() -> panel.undo.isEnabled(), "Second format");
    SwingUtilities.invokeAndWait(
        () -> {
          panel.text.insert("Corrected: ", 0);
          check(!panel.undo.isEnabled(), "Manual changes clear formatting history");
          String corrected = panel.text.getText();
          panel.undo.doClick();
          check(panel.text.getText().equals(corrected), "Undo cannot overwrite correction");
          panel.reset("Mon-Fri 9-5pm", false);
          panel.text.selectAll();
          panel.format.doClick();
        });
    await(() -> panel.status.getText().startsWith("Ambiguous"), "Ambiguous error");
    SwingUtilities.invokeAndWait(
        () -> {
          check(
              panel.text.getText().equals("Mon-Fri 9-5pm")
                  && "Mon-Fri 9-5pm".equals(panel.text.getSelectedText()),
              "Failure leaves exact text/selection");
          check(!panel.undo.isEnabled(), "Failure has no undo snapshot");
          panel.reset(original, false);
          panel.text.select(prefix.length(), prefix.length() + hours.length());
          panel.format.doClick();
        });
    await(() -> panel.undo.isEnabled(), "Reset test setup");
    SwingUtilities.invokeAndWait(
        () -> {
          panel.reset("New OCR photo", true);
          check(
              !panel.undo.isEnabled() && panel.format.isEnabled(),
              "Retry/new OCR resets history and keeps action available");
          check(
              panel.text.getCaretPosition() == 0 && panel.text.getText().equals("New OCR photo"),
              "New OCR text");
          panel.close();
          check(!panel.undo.isEnabled() && !panel.format.isEnabled(), "Disposed controls disabled");
        });
  }

  private static void testWholeText() throws Exception {
    AtomicReference<OcrTextPanel> reference = new AtomicReference<>();
    String original = "Monday-Friday 9am-5pm";
    SwingUtilities.invokeAndWait(
        () -> {
          OcrTextPanel panel = new OcrTextPanel(original, false);
          reference.set(panel);
          panel.text.setCaretPosition(7);
          check(panel.format.isEnabled(), "No-selection action available");
          panel.format.doClick();
        });
    OcrTextPanel panel = reference.get();
    await(() -> panel.undo.isEnabled(), "Whole text formatted");
    SwingUtilities.invokeAndWait(
        () -> {
          check(panel.text.getText().equals("Mo-Fr 09:00-17:00"), "Whole-text replacement");
          check(
              panel.text.getSelectedText().equals(panel.text.getText()),
              "Whole result selected for copy");
          panel.undo.doClick();
          check(
              panel.text.getText().equals(original)
                  && panel.text.getCaretPosition() == 7
                  && panel.text.getSelectionStart() == panel.text.getSelectionEnd(),
              "Whole-text Undo restores exact caret");
          panel.reset(original + "\nExcept holidays", false);
          panel.format.doClick();
        });
    await(
        () -> panel.status.getText().startsWith("Cannot safely"), "Whole text exception rejected");
    SwingUtilities.invokeAndWait(
        () -> {
          check(
              panel.text.getText().equals(original + "\nExcept holidays")
                  && !panel.undo.isEnabled(),
              "No whole-text edits on unsupported conditions");
          panel.reset("Monday-Friday 9am-5pm", false);
          panel.text.select(13, 14); // Only the space, not the otherwise valid document.
          panel.format.doClick();
        });
    await(
        () -> panel.status.getText().startsWith("Cannot safely"), "Whitespace selection rejected");
    SwingUtilities.invokeAndWait(
        () -> {
          check(
              panel.text.getText().equals(original) && " ".equals(panel.text.getSelectedText()),
              "Selected whitespace does not fall back to all text");
          panel.reset("", false);
          check(panel.format.isEnabled(), "Empty document action available");
          panel.format.doClick();
        });
    await(() -> panel.status.getText().startsWith("Cannot safely"), "Empty text rejected");
    SwingUtilities.invokeAndWait(
        () -> {
          check(
              panel.text.getText().isEmpty() && !panel.undo.isEnabled(), "Empty failure unchanged");
          panel.close();
        });
  }

  private static void testRepeatedFormatting() throws Exception {
    AtomicReference<OcrTextPanel> reference = new AtomicReference<>();
    String first = "Monday-Friday 9am-5pm", second = "Saturday 10am-2pm";
    String original = first + "\n" + second;
    SwingUtilities.invokeAndWait(
        () -> {
          OcrTextPanel panel = new OcrTextPanel(original, false);
          reference.set(panel);
          panel.text.select(0, first.length());
          panel.format.doClick();
        });
    OcrTextPanel panel = reference.get();
    await(() -> panel.undo.isEnabled(), "First selection formatted");
    String intermediate = "Mo-Fr 09:00-17:00\n" + second;
    SwingUtilities.invokeAndWait(
        () -> {
          check(panel.text.getText().equals(intermediate), "First selection only");
          int start = intermediate.indexOf(second);
          panel.text.select(start, intermediate.length());
          panel.format.doClick();
        });
    await(() -> panel.text.getText().endsWith("Sa 10:00-14:00"), "Second selection formatted");
    SwingUtilities.invokeAndWait(
        () -> {
          panel.undo.doClick();
          check(
              panel.text.getText().equals(intermediate)
                  && second.equals(panel.text.getSelectedText()),
              "Undo second formatting");
          panel.undo.doClick();
          check(
              panel.text.getText().equals(original) && first.equals(panel.text.getSelectedText()),
              "Undo first formatting");
          panel.reset("Mo-Fr 09:00-17:00", false);
          panel.text.selectAll();
          panel.format.doClick();
        });
    await(() -> panel.status.getText().startsWith("Formatted"), "No-op format completed");
    SwingUtilities.invokeAndWait(
        () -> {
          check(!panel.undo.isEnabled(), "No-op adds no undo history");
          panel.close();
        });
  }

  private static void testStaleResults() throws Exception {
    for (int scenario = 0; scenario < 3; scenario++) {
      CountDownLatch started = new CountDownLatch(1),
          release = new CountDownLatch(1),
          completed = new CountDownLatch(1);
      AtomicReference<OcrTextPanel> reference = new AtomicReference<>();
      SwingUtilities.invokeAndWait(
          () -> {
            OcrTextPanel panel =
                new OcrTextPanel(
                    "Monday-Friday 9am-5pm",
                    false,
                    selected -> {
                      started.countDown();
                      // Simulate a library call that finishes even after cancellation.
                      while (release.getCount() != 0) {
                        try {
                          release.await();
                        } catch (InterruptedException ignored) {
                        }
                      }
                      try {
                        return OpeningHoursFormatter.format(selected);
                      } finally {
                        completed.countDown();
                      }
                    });
            reference.set(panel);
            panel.text.selectAll();
            panel.format.doClick();
          });
      check(started.await(3, TimeUnit.SECONDS), "Worker began");
      OcrTextPanel panel = reference.get();
      int action = scenario;
      SwingUtilities.invokeAndWait(
          () -> {
            if (action == 0) panel.text.insert("manual ", 0);
            else if (action == 1) panel.text.setCaretPosition(0);
            else panel.reset("Next photo", false);
          });
      release.countDown();
      check(completed.await(3, TimeUnit.SECONDS), "Worker finished");
      // Flush the worker's queued completion after allowing it to enqueue.
      Thread.sleep(30);
      SwingUtilities.invokeAndWait(
          () -> {
            String expected =
                action == 0
                    ? "manual Monday-Friday 9am-5pm"
                    : action == 1 ? "Monday-Friday 9am-5pm" : "Next photo";
            check(
                panel.text.getText().equals(expected) && !panel.undo.isEnabled(),
                "Late result rejected");
            panel.close();
          });
    }
  }

  private static void await(BooleanSupplier condition, String message) throws Exception {
    long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
    while (System.nanoTime() < end) {
      AtomicBoolean passed = new AtomicBoolean();
      SwingUtilities.invokeAndWait(() -> passed.set(condition.getAsBoolean()));
      if (passed.get()) return;
      Thread.sleep(10);
    }
    throw new AssertionError(message);
  }

  private static void check(boolean condition, String message) {
    if (!condition) throw new AssertionError(message);
  }
}
