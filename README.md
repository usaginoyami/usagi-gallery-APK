# Usagi Gallery 🐰

Galeria de fotos e vídeos da suíte UsagiNoYami. Kotlin + Jetpack Compose, tema vermelho e preto.

## Novidades da 0.2
- **Pasta privada com PIN** (🔒 no topo): os arquivos saem da galeria e vão para dentro do app, onde nenhuma outra galeria enxerga. PIN de 4 a 12 números (guardado só como hash com sal), bloqueio de 30 s após 5 erros (dobra a cada 5), fecha sozinha ao sair do app, sem captura de tela. Selecione → ⋮ → *Mover para pasta privada*. Lá dentro: ↩ devolve para a galeria (Pictures/Restaurados ou Movies/Restaurados) e apagar. **Desinstalar o app apaga a pasta privada**, e o backup do Android está desligado de propósito.
- **Álbuns próprios**: ⋮ → *Mover/Copiar para álbum…*; escolha um álbum ou crie um novo (fotos vão para `Pictures/Nome`, vídeos para `Movies/Nome`). Mover pede confirmação do Android; copiar não.
- **Remover metadados em massa**: ⋮ → *Remover metadados (cópia limpa)*. Gera cópias em `Pictures/Limpas` sem GPS, câmera, data EXIF, miniatura embutida, comentários e XMP; a imagem não é recomprimida (sem perda) e a rotação é preservada. Originais intactos. Só JPEG e PNG; WebP, HEIC e vídeos são ignorados e avisados.
- **Fotos por pasta**: na aba Fotos, o botão 📅 DIAS / 📁 PASTAS alterna o agrupamento (a escolha fica salva).

## Novidades da 0.4.1
- **Menos leituras da galeria**: ao voltar pro app, só relê o MediaStore se o Android avisar que algo mudou (número de geração); mudanças feitas fora do app (foto nova, arquivo apagado) chegam sozinhas, agrupadas.
- **Release otimizado (R8)**: APK menor, com regras para a criptografia (`proguard-rules.pro`). Se o release fechar ao abrir a pasta privada, o problema é regra faltando: me avise.

## Novidades da 0.4
- **Limpeza** (🧹 no topo): acha **fotos e vídeos duplicados** (mesmo conteúdo, comparado por hash SHA-256 só entre arquivos com mesmo tamanho/dimensões/duração) e lista os **maiores arquivos** (filtro todos/vídeos/fotos). Nas duplicadas o mais antigo de cada grupo fica como MANTER e o resto já vem marcado; sempre sobra pelo menos uma cópia. Tudo vai para a lixeira do Android (dá para restaurar por 30 dias).

## Novidades da 0.3
- **Pasta privada criptografada**: arquivos, miniaturas e índice ficam em AES-256-GCM, com a chave no Android Keystore (não sai do aparelho). Vídeos são descriptografados numa cópia temporária só para tocar, apagada ao bloquear. Quem já tinha itens da 0.2 tem tudo migrado sozinho ao abrir a pasta (confere antes de apagar o original sem criptografia).
- Arquivos criptografados não podem ser renomeados (o nome entra na autenticação). Não mexa na pasta interna do app.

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
- `FolderLogic.kt` — agrupar por pasta e caminhos de destino (puro, testado)
- `PrivateLogic.kt` — índice da pasta privada, PIN (PBKDF2) e bloqueio por tentativas (puro, testado)
- `MetadataStripper.kt` — limpeza de JPEG/PNG (puro, testado)
- `MediaWriter.kt` — copiar, mover e cópia limpa no MediaStore
- `PrivateStore.kt` — arquivos e PIN da pasta privada
- `PrivateScreens.kt`, `GalleryDialogs.kt` — telas de PIN/pasta privada, diálogos
- `MediaRepo.kt` — leitura do MediaStore, pedidos de lixeira/apagar, favoritos
- `GalleryViewModel.kt` — estado (lista, lixeira)
- `GalleryScreens.kt` — telas principais, grade, álbuns, permissão
- `Viewer.kt` — tela cheia, zoom e player
- `TrashScreen.kt` — lixeira
- `CleanupLogic.kt` / `CleanupScreen.kt` / `ContentHash.kt` — duplicadas e maiores arquivos (lógica pura testada)
- `MainActivity.kt` — permissão, compartilhar, confirmações do Android
- `core-theme/` — tema compartilhado (cópia)

## Para ficar de olho no primeiro teste
- Miniaturas dentro da lixeira podem aparecer vazias em alguns aparelhos (o Android restringe o acesso a itens da lixeira)
- No Android 14+ você pode escolher "acesso parcial" a fotos; para ver tudo, escolha "permitir tudo"
- Fotos movidas para a pasta privada não têm como ser recuperadas se você desinstalar o app ou esquecer o PIN
- Se mover para álbum falhar em algum aparelho, use *Copiar* e apague o original pela lixeira
- Favoritos são do app: não aparecem em outras galerias

## Próximas versões
- [ ] Editar (cortar, girar, filtros) integrando com o Editor Foto
- [ ] Busca por nome/data
- [ ] Apresentação de slides
