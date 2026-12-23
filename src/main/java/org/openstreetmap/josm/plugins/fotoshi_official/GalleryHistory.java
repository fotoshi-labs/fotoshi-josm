// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import java.util.ArrayList;
import java.util.List;

/** Cursor positions use actual page lengths, which can vary with API projections. */
final class GalleryHistory {
  record Page(String cursor, int offset) {}

  private final List<Page> pages = new ArrayList<>();

  GalleryHistory() {
    reset();
  }

  void reset() {
    pages.clear();
    pages.add(new Page("", 0));
  }

  int size() {
    return pages.size();
  }

  boolean contains(String cursor) {
    return pages.stream().anyMatch(page -> page.cursor().equals(cursor));
  }

  Page previous(String cursor) {
    int index = index(cursor);
    return index == 0 ? null : pages.get(index - 1);
  }

  Page next(String current, String next, int count) {
    int index = index(current);
    if (count < 0 || next.isEmpty() || next.equals(current))
      throw new IllegalArgumentException("Invalid gallery page");
    Page page = new Page(next, Math.addExact(pages.get(index).offset(), count));
    while (pages.size() > index + 1) pages.removeLast();
    pages.add(page);
    return page;
  }

  private int index(String cursor) {
    for (int i = 0; i < pages.size(); i++) if (pages.get(i).cursor().equals(cursor)) return i;
    throw new IllegalArgumentException("Unknown gallery cursor");
  }
}
