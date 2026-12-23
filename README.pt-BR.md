# Fotoshi para JOSM

Veja lugares fotografados no mapa, navegue pelas fotos e extraia texto de uma área selecionada. Não é necessária uma chave de API.

**Requisitos:** Java 21+, JOSM 19678+. Nenhuma alteração automática no OSM.

Nas preferências do JOSM, atualize a lista de plugins, ative `fotoshi` e reinicie.

Compile com `./build.sh test`. Copie `dist/fotoshi.jar` para a pasta `plugins/` dos dados do usuário do JOSM, adicione `fotoshi` à preferência avançada `plugins` e reinicie. Abra **Imagens → Fotoshi | Place Photos** (o nome do menu depende do idioma do JOSM).

[Instalação e testes — em inglês](docs/DISTRIBUTION.md) · [Traduções — em inglês](docs/LOCALIZATION.md)

GPL-2.0-or-later — [LICENSE](LICENSE). Fotos e dados cartográficos mantêm suas próprias atribuições e licenças.

[English](README.md) · [Français](README.fr.md) · [Español](README.es.md)

A formatação dos horários usa o [OpeningHoursParser de Simon Poole](https://github.com/simonpoole/OpeningHoursParser) (MIT), fornecido pelo JOSM. [Créditos de terceiros](THIRD_PARTY_NOTICES.md).
