# Fotoshi pour JOSM

Affichez les lieux photographiés sur la carte, parcourez leurs photos et extrayez le texte d’une zone sélectionnée. Aucune clé API nécessaire.

**Configuration requise :** Java 21+, JOSM 19678+. Aucune modification automatique d’OSM.

Dans les préférences de JOSM, actualisez la liste des greffons, activez `fotoshi` et redémarrez.

Compilez avec `./build.sh test`. Copiez `dist/fotoshi.jar` dans le dossier `plugins/` des données utilisateur de JOSM, ajoutez `fotoshi` à la préférence avancée `plugins`, puis redémarrez. Ouvrez **Imagerie → Fotoshi | Place Photos** (le nom du menu dépend de la langue de JOSM).

[Installation et tests — en anglais](docs/DISTRIBUTION.md) · [Traductions — en anglais](docs/LOCALIZATION.md)

GPL-2.0-or-later — [LICENSE](LICENSE). Les photos et les données cartographiques conservent leurs propres mentions d’attribution et licences.

[English](README.md) · [Português (Brasil)](README.pt-BR.md) · [Español](README.es.md)

Le formatage des horaires utilise [OpeningHoursParser de Simon Poole](https://github.com/simonpoole/OpeningHoursParser) (MIT), fourni par JOSM. [Mentions des tiers](THIRD_PARTY_NOTICES.md).
