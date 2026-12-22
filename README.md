# Aniteca para PC

Versão de computador (Windows e Linux) do Aniteca. Entra com a **mesma conta** do celular e usa o **mesmo Supabase**: o que você adiciona, favorita ou marca como visto no PC aparece no celular, e o contrário também.

## O que faz (versão 1.3.1)
Segue o app do celular, com o tema **Aniteca** (o outro tema, Neo, ainda não existe no PC):
- **Biblioteca**: Animes/Mangás, séries agrupadas, categorias, filtros, ordem, grade/lista, seleção de várias obras, "Novo", onde você parou e o próximo episódio.
- **Obra**: episódios/capítulos com temporadas, marcar como visto, favoritar, categorias, editar, abrir no navegador.
- **Player próprio** (vídeos): janela sem bordas em tela cheia (como o YouTube), controles que somem sozinhos, vídeo sem esticar, lembra onde você parou, próximo episódio sem sair do player, velocidade, qualidade. Precisa do **VLC** instalado (videolan.org, 64 bits).
- **Buscar**: a mesma pesquisa do celular, por fonte; abrir uma fonte restringe a busca a ela.
- **Fontes**: adicionar por link, favoritar, tipo, +18, remover, login no site (só neste PC).
- **Amigos**: apelido, busca, solicitações, perfil e o que os amigos veem e leem.
- **Ajustes**: conta, senha, ideias, +18, agrupar semelhantes, bloqueador de anúncios, atualizações.
- Sincroniza ao abrir, a cada 2 minutos, depois de cada mudança e ao fechar; funciona offline.

Não faz (ainda): baixar, ler mangá dentro do app (abre no navegador), pesquisa por navegador invisível (sites que só pesquisam com JavaScript), notas do MyAnimeList/IMDb, importar backup do Aniyomi, tema Neo.

## Como o PC e o celular se entendem
Os arquivos `Models.kt`, `Sync.kt`, `Net.kt`, `Social.kt`, `Rel.kt` e `Nsfw.kt` em `src/main/kotlin/app/midiahub` são **cópias exatas** do app Android. `Cloud.kt` é a do Android com um gancho a mais em `exchange`; `AdBlock.kt` e `Guard.kt` são a mesma lógica sem as partes do Android; `Shims.kt` traz `Config` e `Thumbs`. A tela e a lógica do PC ficam em `app/aniteca/desktop`.
Regras extras só do PC (`SyncRules.kt`): o que foi apagado em outro aparelho some também daqui (em vez de o PC reenviar e "ressuscitar"), e fontes/categorias não mexidas no PC seguem o que está na nuvem.

## Como abrir o app no PC
1. **Instalador**: `.msi` (Windows) instala e cria atalho no menu Iniciar; `.deb` (Debian/Ubuntu/Mint) cria a entrada "Aniteca" no menu de aplicativos.
2. **Portátil, sem instalar**: `Aniteca-PC-portatil-windows.zip` (extraia e abra `Aniteca.exe`) ou `Aniteca-PC-portatil-linux.tar.gz` (extraia e rode `Aniteca/bin/Aniteca`). Serve em Fedora/Nobara/Arch/CachyOS, onde o `.deb` não instala.
3. Primeira vez: entre com o e-mail e a senha do celular. Quem usou a versão 1.0 não precisa entrar de novo.

## Atualizações dentro do app
O app olha a última **Release** do GitHub ao abrir e a cada 6 horas. Se a versão for maior que a instalada, aparece uma faixa no topo: **Baixar e instalar** (Windows: baixa o `.msi`, confere o checksum, abre o instalador e fecha o app; o `.msi` atualiza por cima), **Novidades** (as notas da Release) e **Depois**. Em Conta → Atualizações há o botão **Verificar atualizações**.
- Repositório consultado: `UpdateConfig.REPO` em `Updater.kt` (hoje `murilolgc/Aniteca-PC`). Se publicar com outro nome, troque lá.
- Linux: Debian/Ubuntu abre o `.deb` no instalador do sistema; outras distros baixam o `.tar.gz` e abrem a pasta.

### Publicar uma versão nova
Quem escreve a versão e as notas é o Claude, junto com a mudança: o zip já vem com `packageVersion` (build.gradle.kts), `AppInfo.VERSION` (Model.kt) e o `RELEASE_NOTES.md` atualizados. Você só envia o conteúdo da pasta para o GitHub (commit + push na `main`). O workflow confere os números, gera os instaladores e **publica sozinho a Release `v<versão>`** (a tag é criada por ele). Quem tem o app recebe o aviso.
Se os números de versão não baterem, o build falha de propósito.

## Como gerar os instaladores
1. Suba esta pasta num repositório do GitHub.
2. Cada push na `main` roda o **build-desktop** sozinho (ou rode à mão em Actions → Run workflow): saem `.msi`, `.deb` e os portáteis, e a Release da versão é criada em *Releases*.
3. Rodar direto (JDK 17 e Gradle 8.9): `gradle run`.

## Onde ficam os dados
`~/.aniteca-desktop` (Windows: `C:\Users\SEU_USUARIO\.aniteca-desktop`): `secrets.json` (login e logins de sites), `library2.json` (biblioteca, mesmo formato do celular), `syncstate.json`, capas. "Sair da conta" apaga login, biblioteca e logins de sites.

## Requisito na nuvem
O mesmo `supabase_completo.sql` do celular, já aplicado.
