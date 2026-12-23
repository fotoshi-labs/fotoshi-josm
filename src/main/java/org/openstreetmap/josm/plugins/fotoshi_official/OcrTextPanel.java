// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import static org.openstreetmap.josm.tools.I18n.tr;

import java.awt.*;
import java.util.ArrayDeque;
import java.util.concurrent.*;
import javax.swing.*;
import javax.swing.event.*;

/** Selection-or-whole-text OCR helper. All document/history state belongs to the EDT. */
final class OcrTextPanel extends JPanel implements AutoCloseable {
  private static final long serialVersionUID = 1L;
  final JTextArea text = new JTextArea(12, 45);
  final JButton format = new JButton(tr("Format Opening Hours"));
  final JButton undo = new JButton(tr("Undo"));
  final JTextArea status = new JTextArea(4, 45);
  private final ArrayDeque<Change> history = new ArrayDeque<>();
  private final transient ExecutorService worker =
      new ThreadPoolExecutor(
          1,
          1,
          0,
          TimeUnit.MILLISECONDS,
          new ArrayBlockingQueue<>(1),
          task -> {
            Thread thread = new Thread(task, "fotoshi-opening-hours");
            thread.setDaemon(true);
            return thread;
          },
          new ThreadPoolExecutor.DiscardOldestPolicy());
  private transient Future<?> pending;

  @FunctionalInterface
  interface Formatter {
    String format(String selection) throws OpeningHoursFormatter.FormattingException;
  }

  private final transient Formatter formatter;
  private long generation;
  private boolean internal, busy, closed;
  private String review;

  private record Snapshot(String value, int dot, int mark) {}

  private record Change(Snapshot before, String after) {}

  OcrTextPanel(String value, boolean unreadable) {
    this(value, unreadable, OpeningHoursFormatter::format);
  }

  OcrTextPanel(String value, boolean unreadable, Formatter formatter) {
    super(new BorderLayout(0, 8));
    this.formatter = formatter;
    text.setLineWrap(true);
    text.setWrapStyleWord(true);
    text.setEditable(true);
    status.setEditable(false);
    status.setLineWrap(true);
    status.setWrapStyleWord(true);
    status.setOpaque(false);
    status.setFocusable(false);
    status.getAccessibleContext().setAccessibleName(tr("Opening-hours formatting status"));
    text.getAccessibleContext().setAccessibleName(tr("Extracted text"));
    JTextArea hint =
        new JTextArea(
            tr("Formats all text. Select just the opening-hours text to format only that part."),
            2,
            45);
    hint.setEditable(false);
    hint.setLineWrap(true);
    hint.setWrapStyleWord(true);
    hint.setOpaque(false);
    hint.setFocusable(false);
    add(hint, BorderLayout.NORTH);
    add(new JScrollPane(text), BorderLayout.CENTER);
    JPanel bottom = new JPanel(new BorderLayout(0, 6));
    JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 0));
    // Native, neutral JOSM/Swing buttons; formatting is not a primary/tagging action.
    Color nativeBackground = UIManager.getColor("Button.background");
    if (nativeBackground != null) {
      int grey =
          (nativeBackground.getRed() + nativeBackground.getGreen() + nativeBackground.getBlue())
              / 3;
      format.setBackground(new Color(grey, grey, grey));
    }
    actions.add(format);
    actions.add(undo);
    bottom.add(actions, BorderLayout.NORTH);
    bottom.add(status, BorderLayout.CENTER);
    add(bottom, BorderLayout.SOUTH);
    format.setToolTipText(
        tr("Format selected text, or all text when nothing is selected; no OSM tags are changed"));
    undo.setToolTipText(tr("Restore the text and selection before formatting"));
    format.addActionListener(event -> formatText());
    undo.addActionListener(event -> undoFormatting());
    text.addCaretListener(
        event -> {
          if (!internal && busy) {
            cancelPending();
            status.setText(review);
          }
          updateActions();
        });
    text.getDocument()
        .addDocumentListener(
            new DocumentListener() {
              public void insertUpdate(DocumentEvent event) {
                changed();
              }

              public void removeUpdate(DocumentEvent event) {
                changed();
              }

              public void changedUpdate(DocumentEvent event) {
                changed();
              }

              private void changed() {
                if (!internal) {
                  cancelPending();
                  history.clear();
                  status.setText(review);
                }
                updateActions();
              }
            });
    reset(value, unreadable);
  }

  void reset(String value, boolean unreadable) {
    cancelPending();
    history.clear();
    review =
        unreadable
            ? tr("Some text was unreadable. Review before copying.")
            : tr("Review the extracted text before copying.");
    internal = true;
    try {
      text.setText(value);
      text.setCaretPosition(0);
    } finally {
      internal = false;
    }
    status.setText(review);
    updateActions();
  }

  private Snapshot snapshot() {
    return new Snapshot(text.getText(), text.getCaret().getDot(), text.getCaret().getMark());
  }

  private void formatText() {
    if (!format.isEnabled()) return;
    Snapshot before = snapshot();
    boolean selected = before.dot != before.mark;
    int start = selected ? Math.min(before.dot, before.mark) : 0;
    int end = selected ? Math.max(before.dot, before.mark) : before.value.length();
    String selection = before.value.substring(start, end);
    long request = ++generation;
    busy = true;
    status.setText(tr("Formatting hours…"));
    updateActions();
    pending =
        worker.submit(
            () -> {
              try {
                String value = formatter.format(selection);
                SwingUtilities.invokeLater(
                    () -> {
                      if (!current(request, before)) return;
                      busy = false;
                      internal = true;
                      try {
                        text.replaceRange(value, start, end);
                        text.select(start, start + value.length());
                      } finally {
                        internal = false;
                      }
                      if (!before.value.equals(text.getText())) {
                        history.push(new Change(before, text.getText()));
                        while (history.size() > 20) history.removeLast();
                      }
                      status.setText(
                          tr("Formatted hours. Check against the photo before using" + " them."));
                      text.requestFocusInWindow();
                      text.getCaret().setSelectionVisible(true);
                      updateActions();
                    });
              } catch (OpeningHoursFormatter.FormattingException error) {
                SwingUtilities.invokeLater(
                    () -> {
                      if (!current(request, before)) return;
                      busy = false;
                      status.setText(problem(error.problem));
                      text.requestFocusInWindow();
                      text.getCaret().setSelectionVisible(true);
                      updateActions();
                    });
              }
            });
  }

  private boolean current(long request, Snapshot before) {
    return !closed && request == generation && snapshot().equals(before);
  }

  private void undoFormatting() {
    if (!undo.isEnabled()) return;
    Change change = history.pop();
    // A second guard prevents undo from ever replacing later manual corrections.
    if (!text.getText().equals(change.after)) {
      history.clear();
      updateActions();
      return;
    }
    cancelPending();
    internal = true;
    try {
      text.setText(change.before.value);
      text.getCaret().setDot(change.before.mark);
      text.getCaret().moveDot(change.before.dot);
    } finally {
      internal = false;
    }
    status.setText(review);
    text.requestFocusInWindow();
    text.getCaret().setSelectionVisible(true);
    updateActions();
  }

  private void cancelPending() {
    generation++;
    if (pending != null) pending.cancel(true);
    ((ThreadPoolExecutor) worker).getQueue().clear();
    busy = false;
  }

  private void updateActions() {
    format.setEnabled(!closed && !busy);
    undo.setEnabled(!closed && !busy && !history.isEmpty());
  }

  private static String problem(OpeningHoursFormatter.Problem problem) {
    return switch (problem) {
      case AMBIGUOUS ->
          tr(
              "Ambiguous hours. Specify AM/PM on both times, or use 24-hour times with minutes."
                  + " Text unchanged.");
      case INVALID -> tr("Invalid hours. Check the times against the photo. Text unchanged.");
      case OVERLAP ->
          tr("Repeated or overlapping day/time rules need manual review. Text unchanged.");
      case TOO_LONG ->
          tr("Select a smaller schedule (at most 4,096 characters and 20 rules). Text unchanged.");
      case UNSUPPORTED ->
          tr(
              "Cannot safely format this text. Use explicit weekdays and time ranges. Holiday,"
                  + " seasonal and other conditions need manual review. Text unchanged.");
    };
  }

  @Override
  public void close() {
    cancelPending();
    history.clear();
    closed = true;
    updateActions();
    worker.shutdownNow();
  }
}
