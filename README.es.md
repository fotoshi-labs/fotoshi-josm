# Fotoshi para JOSM

Consulta lugares fotografiados en el mapa, explora sus fotos y extrae texto de una zona seleccionada. No necesitas una clave de API.

**Requisitos:** Java 21+, JOSM 19678+. Sin cambios automáticos en OSM.

En las preferencias de JOSM, actualiza la lista de complementos, activa `fotoshi` y reinicia.

Compila con `./build.sh test`. Copia `dist/fotoshi.jar` en la carpeta `plugins/` de los datos de usuario de JOSM, añade `fotoshi` a la preferencia avanzada `plugins` y reinicia. Abre **Imágenes → Fotoshi | Place Photos** (el nombre del menú depende del idioma de JOSM).

[Instalación y pruebas — en inglés](docs/DISTRIBUTION.md) · [Traducciones — en inglés](docs/LOCALIZATION.md)

GPL-2.0-or-later — [LICENSE](LICENSE). Las fotos y los datos cartográficos conservan sus propias atribuciones y licencias.

[English](README.md) · [Português (Brasil)](README.pt-BR.md) · [Français](README.fr.md)

El formato de horarios usa [OpeningHoursParser de Simon Poole](https://github.com/simonpoole/OpeningHoursParser) (MIT), incluido en JOSM. [Avisos de terceros](THIRD_PARTY_NOTICES.md).
