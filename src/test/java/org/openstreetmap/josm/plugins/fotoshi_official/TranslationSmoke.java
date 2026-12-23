// SPDX-License-Identifier: GPL-2.0-or-later
package org.openstreetmap.josm.plugins.fotoshi_official;

import java.io.File;
import org.openstreetmap.josm.tools.I18n;

/** Load the packaged JOSM catalogues, including Unicode and plural formatting. */
public final class TranslationSmoke {
  private TranslationSmoke() {}

  public static void main(String[] args) {
    String[][] locales = {
      {
        "pt_BR",
        "Lugares fotografados",
        "Extrair texto",
        "Filtrar fotos",
        "Formatar horário de funcionamento"
      },
      {
        "es",
        "Lugares fotografiados",
        "Extraer texto",
        "Filtrar fotos",
        "Dar formato a los horarios"
      },
      {
        "fr",
        "Lieux photographiés",
        "Extraire le texte",
        "Filtrer les photos",
        "Formater les horaires"
      },
      {
        "de",
        "Fotografierte Orte",
        "Text extrahieren",
        "Fotos filtern",
        "Öffnungszeiten formatieren"
      },
      {"it", "Luoghi fotografati", "Estrai testo", "Filtra foto", "Formatta orari di apertura"},
      {"ko", "촬영된 장소", "텍스트 추출", "사진 필터", "영업시간 형식 변환"},
      {"ja", "撮影済みの場所", "テキストを抽出", "写真を絞り込む", "営業時間を整形"}
    };
    String[] osmUi = {
      "No OSM link",
      "About photographed places",
      "Add place to OSM…",
      "Added in JOSM",
      "Fotoshi has linked the photos to an OpenStreetMap object.",
      "These places often do not exist in OpenStreetMap yet. Some are already mapped, but the"
          + " photos are not connected.",
      "1. Check the map",
      "Download nearby OSM data and check for a matching object.",
      "2. Add or link the place",
      "Click Add place to OSM… and use the dropdown to create a new object or link the place to an"
          + " existing one. Review the tags before confirming.",
      "3. Review your edits",
      "Your edits stay in JOSM until you upload them."
    };
    for (String[] locale : locales) {
      I18n.set(locale[0]);
      I18n.addTexts(new File("dist/fotoshi_official.jar"));
      check(I18n.tr("Photographed places").equals(locale[1]), locale[0] + " legend");
      check(I18n.tr("Extract text").equals(locale[2]), locale[0] + " action");
      check(I18n.tr("Format Opening Hours").equals(locale[4]), locale[0] + " formatter action");
      check(I18n.tr("Filter photos").equals(locale[3]), locale[0] + " photo filters");
      for (String message : osmUi)
        check(!I18n.tr(message).equals(message), locale[0] + " OSM status UI: " + message);
      String single = I18n.tr("Photo {0} of {1}", 1, 44);
      check(single.contains("44") && !single.contains("{"), locale[0] + " accessible photo count");
      String credit = I18n.tr("Photo by {0} - {1}", "strabo", "CC BY");
      check(credit.contains("strabo - CC BY") && !credit.contains("{"), locale[0] + " credit");
    }
    I18n.set("en");
    check(I18n.tr("Photographed places").equals("Photographed places"), "English fallback");
    System.out.println(
        "TRANSLATION_SMOKE_PASS: seven packaged locales, Unicode, filter labels, accessible counts"
            + " and attribution");
  }

  private static void check(boolean condition, String message) {
    if (!condition) throw new AssertionError(message);
  }
}
