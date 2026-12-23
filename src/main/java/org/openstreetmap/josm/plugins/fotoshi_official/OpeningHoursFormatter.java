// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import ch.poole.openinghoursparser.OpeningHoursParseException;
import ch.poole.openinghoursparser.OpeningHoursParser;
import ch.poole.openinghoursparser.Util;
import java.io.StringReader;
import java.util.*;
import java.util.regex.*;

/** Conservative weekly sign-text adapter around JOSM's provided OpeningHoursParser. */
final class OpeningHoursFormatter {
  enum Problem {
    UNSUPPORTED,
    AMBIGUOUS,
    INVALID,
    OVERLAP,
    TOO_LONG
  }

  static final class FormattingException extends Exception {
    private static final long serialVersionUID = 1L;
    final Problem problem;

    FormattingException(Problem problem) {
      this.problem = problem;
    }
  }

  private static final String DAY = "(?:Mo|Tu|We|Th|Fr|Sa|Su)";
  private static final String TIME = "(\\d{1,2})(?:([:.h])(\\d{2}))?\\s*(am|pm)?";
  private static final Pattern RULE =
      Pattern.compile("^(" + DAY + "(?:\\s*[-,]\\s*" + DAY + ")*)\\s*:?\\s+(.+)$");
  private static final Pattern SPAN =
      Pattern.compile("^" + TIME + "\\s*-\\s*" + TIME + "$", Pattern.CASE_INSENSITIVE);
  private static final List<String> WEEK = List.of("Mo", "Tu", "We", "Th", "Fr", "Sa", "Su");
  private static final Map<String, String> ALIASES = aliases();
  private static final Pattern DAY_WORD =
      Pattern.compile(
          "(?<![\\p{L}\\p{N}_])(?:"
              + ALIASES.keySet().stream()
                  .sorted(Comparator.comparingInt(String::length).reversed())
                  .map(Pattern::quote)
                  .collect(java.util.stream.Collectors.joining("|"))
              + ")(?![\\p{L}\\p{N}_])",
          Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

  private static Map<String, String> aliases() {
    Map<String, String> result = new HashMap<>();
    String[] names = {
      "mo monday mon montag segunda segunda-feira",
      "tu tuesday tue tues di dienstag terça terca terça-feira terca-feira",
      "we wednesday wed mi mittwoch quarta quarta-feira",
      "th thursday thu thur thurs do donnerstag quinta quinta-feira",
      "fr friday fri freitag sexta sexta-feira",
      "sa saturday sat samstag sábado sabado",
      "su sunday sun so sonntag domingo"
    };
    for (int i = 0; i < names.length; i++)
      for (String name : names[i].split(" ")) result.put(name, WEEK.get(i));
    return Map.copyOf(result);
  }

  static String format(String input) throws FormattingException {
    if (input.length() > 4096) throw failure(Problem.TOO_LONG);
    String value =
        input
            .replaceAll("\\h", " ")
            .strip()
            .replace('\u2013', '-')
            .replace('\u2014', '-')
            .replace("\r\n", "\n")
            .replace('\r', '\n');
    if (value.equals("24/7")) return validate("24/7", "24/7");
    Matcher words = DAY_WORD.matcher(value);
    StringBuffer replaced = new StringBuffer();
    while (words.find())
      words.appendReplacement(replaced, ALIASES.get(words.group().toLowerCase(Locale.ROOT)));
    words.appendTail(replaced);
    value = replaced.toString().replaceAll("(?iu)\\h+(?:to|a|às|as|bis)\\h+", "-");
    String[] lines = tableRules(value);
    if (lines.length > 20) throw failure(Problem.TOO_LONG);
    List<String> accepted = new ArrayList<>(), expected = new ArrayList<>();
    Set<Integer> usedDays = new HashSet<>();
    BitSet occupied = new BitSet(7 * 1440);
    for (String line : lines) {
      line = line.strip().replaceAll("\\h+", " ");
      Matcher rule = RULE.matcher(line);
      if (!rule.matches()) throw failure(Problem.UNSUPPORTED);
      String days = rule.group(1).replaceAll("\\s", "");
      Set<Integer> covered = days(days);
      for (int day : covered) if (!usedDays.add(day)) throw failure(Problem.OVERLAP);
      String times = rule.group(2).trim().toLowerCase(Locale.ROOT);
      if (times.equals("off")) {
        accepted.add(days + " off");
        expected.add(days + " off");
        continue;
      }
      String[] spans = times.split(",", -1);
      if (spans.length > 12) throw failure(Problem.TOO_LONG);
      List<String> canonical = new ArrayList<>();
      for (String span : spans) {
        Matcher time = SPAN.matcher(span.trim());
        if (!time.matches()) throw failure(Problem.UNSUPPORTED);
        boolean firstAmPm = time.group(4) != null, secondAmPm = time.group(8) != null;
        if (firstAmPm != secondAmPm
            || !firstAmPm && (time.group(3) == null || time.group(7) == null))
          throw failure(Problem.AMBIGUOUS);
        int start = minutes(time, 1, false), end = minutes(time, 5, true);
        if (start == end) throw failure(Problem.INVALID);
        int finish = end < start ? end + 1440 : end;
        for (int day : covered) {
          for (int minute = start; minute < finish; minute++) {
            int position = (day * 1440 + minute) % (7 * 1440);
            if (occupied.get(position)) throw failure(Problem.OVERLAP);
            occupied.set(position);
          }
        }
        canonical.add(clock(start) + "-" + clock(end));
      }
      accepted.add(days + " " + times);
      expected.add(days + " " + String.join(",", canonical));
    }
    return validate(String.join("; ", accepted), String.join("; ", expected));
  }

  /** Join explicit day headings and following time rows; consume every nonblank line. */
  private static String[] tableRules(String value) throws FormattingException {
    List<String> rules = new ArrayList<>();
    String selector = null;
    List<String> times = new ArrayList<>();
    boolean firstLine = true;
    Pattern dayOnly = Pattern.compile("^" + DAY + "(?:\\s*[-,]\\s*" + DAY + ")*\\s*:?$");
    for (String chunk : value.split(";", -1)) {
      if (chunk.isBlank()) throw failure(Problem.UNSUPPORTED);
      for (String raw : chunk.split("\\n")) {
        String line = raw.strip().replaceAll("\\h+", " ");
        if (line.isEmpty()) continue;
        if (firstLine
            && line.matches(
                "(?iu)(?:Öffnungszeiten|Opening Hours|Horários? de funcionamento)\\s*:?")) {
          firstLine = false;
          continue;
        }
        firstLine = false;
        Matcher inline = RULE.matcher(line);
        if (inline.matches() || dayOnly.matcher(line).matches()) {
          flushTable(rules, selector, times);
          times.clear();
          selector = inline.matches() ? inline.group(1) : line.replaceFirst(":$", "");
          if (inline.matches()) {
            String body = inline.group(2);
            if (closed(body)) {
              rules.add(selector + " off");
              selector = null;
            } else {
              checkTableTimes(body);
              times.add(body);
            }
          }
        } else if (closed(line)) {
          if (selector == null || !times.isEmpty()) throw failure(Problem.UNSUPPORTED);
          rules.add(selector + " off");
          selector = null;
        } else {
          if (selector == null) throw failure(Problem.UNSUPPORTED);
          checkTableTimes(line);
          times.add(line);
        }
      }
      // A semicolon is a rule boundary, never a continuation into the next day.
      flushTable(rules, selector, times);
      selector = null;
      times.clear();
    }
    if (rules.isEmpty()) throw failure(Problem.UNSUPPORTED);
    return rules.toArray(String[]::new);
  }

  private static boolean closed(String value) {
    return value.matches("(?iu)(?:off|closed|geschlossen|fechad[oa])");
  }

  private static void checkTableTimes(String value) throws FormattingException {
    for (String span : value.split(",", -1))
      if (!SPAN.matcher(span.trim()).matches()) throw failure(Problem.UNSUPPORTED);
  }

  private static void flushTable(List<String> rules, String selector, List<String> times)
      throws FormattingException {
    if (selector == null) return;
    if (times.isEmpty()) throw failure(Problem.UNSUPPORTED);
    rules.add(selector + " " + String.join(",", times));
  }

  private static Set<Integer> days(String selector) throws FormattingException {
    Set<Integer> result = new HashSet<>();
    for (String part : selector.split(",", -1)) {
      String[] range = part.split("-", -1);
      if (range.length > 2) throw failure(Problem.UNSUPPORTED);
      int first = WEEK.indexOf(range[0]), last = WEEK.indexOf(range[range.length - 1]);
      if (first < 0 || last < 0) throw failure(Problem.UNSUPPORTED);
      for (int day = first; ; day = (day + 1) % 7) {
        if (!result.add(day)) throw failure(Problem.OVERLAP);
        if (day == last) break;
      }
    }
    return result;
  }

  private static int minutes(Matcher match, int offset, boolean end) throws FormattingException {
    int hour = Integer.parseInt(match.group(offset));
    int minute = match.group(offset + 2) == null ? 0 : Integer.parseInt(match.group(offset + 2));
    String ampm = match.group(offset + 3);
    if (minute > 59 || hour > 24) throw failure(Problem.INVALID);
    if (ampm != null) {
      if (hour < 1 || hour > 12) throw failure(Problem.INVALID);
      hour = hour % 12 + (ampm.equalsIgnoreCase("pm") ? 12 : 0);
    }
    if (hour == 24 && (!end || minute != 0)) throw failure(Problem.INVALID);
    return hour * 60 + minute;
  }

  private static String clock(int minutes) {
    return String.format(Locale.ROOT, "%02d:%02d", minutes / 60, minutes % 60);
  }

  private static String validate(String input, String expected) throws FormattingException {
    try {
      var rules = new OpeningHoursParser(new StringReader(input)).rules(false, false);
      String output = Util.rulesToOpeningHoursString(rules);
      // Do not invoke the library's rule-merging helpers. Reject any unexpected correction.
      if (!output.equals(expected)) throw failure(Problem.INVALID);
      var strict = new OpeningHoursParser(new StringReader(output)).rules(true, false);
      if (!strict.equals(rules) || !Util.rulesToOpeningHoursString(strict).equals(output))
        throw failure(Problem.INVALID);
      return output;
    } catch (OpeningHoursParseException | RuntimeException error) {
      throw failure(Problem.INVALID);
    }
  }

  private static FormattingException failure(Problem problem) {
    return new FormattingException(problem);
  }
}
