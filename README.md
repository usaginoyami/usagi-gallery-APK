# Usagi Gallery 🐰

Galeria de fotos e vídeos da suíte UsagiNoYami. Kotlin + Jetpack Compose, tema vermelho e preto.

## Versão 0.1
- **Fotos** agrupadas por dia (Hoje, Ontem, dia da semana, data), com duração nos vídeos
- **Álbuns**: as pastas do aparelho (Câmera primeiro), com capa e contagem
- **Favoritos** (♥): ficam só no app, instantâneos
- **Visualizador em tela cheia**: passa com o dedo, zoom com pinça, toque duplo para ampliar/voltar, arrastar quando ampliado
- **Player de vídeo** dentro do app (Media3), com barra de progresso
- **Selecionar várias**: segure uma miniatura; tocar no dia seleciona o dia inteiro; ☑ seleciona tudo
- **Compartilhar** (↗), **informações** (ⓘ: nome, data, tamanho, resolução, álbum)
- **Lixeira do Android**: 🗑 move para a lixeira do sistema (confirmação do Android); restaurar ou apagar de vez; o sistema remove sozinho depois de 30 dias
- 3 temas (🎨 no topo): vermelho, violeta, ciano
- Sem permissão de internet. Nada sai do aparelho

## Como abrir
1. Android Studio → **Open** → pasta `usagi-gallery` → rodar no celular (Android 11 ou mais novo)
2. Toque em **PERMITIR ACESSO** (fotos e vídeos)

## Estrutura
- `GalleryLogic.kt` — álbuns, dias, formatos (Kotlin puro, testado)
- `MediaRepo.kt` — leitura do MediaStore, pedidos de lixeira/apagar, favoritos
- `GalleryViewModel.kt` — estado (lista, lixeira)
- `GalleryScreens.kt` — telas principais, grade, álbuns, permissão
- `Viewer.kt` — tela cheia, zoom e player
- `TrashScreen.kt` — lixeira
- `MainActivity.kt` — permissão, compartilhar, confirmações do Android
- `core-theme/` — tema compartilhado (cópia)

## Para ficar de olho no primeiro teste
- Miniaturas dentro da lixeira podem aparecer vazias em alguns aparelhos (o Android restringe o acesso a itens da lixeira)
- No Android 14+ você pode escolher "acesso parcial" a fotos; para ver tudo, escolha "permitir tudo"
- Favoritos são do app: não aparecem em outras galerias

## Próximas versões
- [ ] Editar (cortar, girar, filtros) integrando com o Editor Foto
- [ ] Busca por nome/data
- [ ] Esconder fotos atrás de PIN (pasta privada)
- [ ] Apresentação de slides
- [ ] Álbuns próprios e mover fotos
