# Aniteca para PC

Versão de computador (Windows e Linux) do Aniteca. Entra com a **mesma conta** do celular e usa o **mesmo Supabase**: o que você adiciona, favorita ou marca como visto no PC aparece no celular, e o contrário também.

## O que faz (versão 1.1)
- **Buscar**: a mesma pesquisa do celular (`Net.smartSearch`), em todas as fontes ou só nas escolhidas (favoritas já vêm marcadas), resultados em linhas por fonte, "ver só desta fonte" e "Mais" para carregar outras páginas.
- **Adicionar à biblioteca** (com categorias ou favoritando) direto da busca.
- **Visto/lido**: marcar item, episódio ou capítulo como visto; "Abrir" no navegador anota o ponto; "Próximo". Vai para a nuvem no mesmo formato do celular (progresso com série, nome do episódio, concluído).
- Biblioteca, categorias, favoritos, "Continuar" e "Novo" vindos do celular; fontes (adicionar, favoritar, tipo, +18, remover, login no site).
- Sincroniza ao abrir, a cada 2 minutos, 2,5 s depois de cada mudança e ao fechar o app. Funciona offline (guarda tudo no computador e envia depois).

Não faz: baixar, assistir/ler dentro do app (abre no navegador), pesquisa por "navegador invisível" (sites que só pesquisam com JavaScript), amizades, Central, temas.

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
1. Aumente o número em **dois lugares**: `packageVersion` no `build.gradle.kts` e `AppInfo.VERSION` no `Model.kt` (ex.: `1.1.1`).
2. Escreva as novidades no `RELEASE_NOTES.md` (é o texto que aparece em "Novidades").
3. Commit e push.
4. No GitHub: Releases → Draft a new release → tag `v1.1.1` (o mesmo número) → Publish. O build confere os números, gera os instaladores e anexa à Release; quem tem o app recebe o aviso.
Se a tag e os números não baterem, o build falha de propósito.

## Como gerar os instaladores
1. Suba esta pasta num repositório do GitHub.
2. **Actions → build-desktop → Run workflow**: saem `.msi`, `.deb` e os portáteis em *Artifacts*. Com uma tag `v1.1.0` eles vão também para as *Releases*.
3. Rodar direto (JDK 17 e Gradle 8.9): `gradle run`.

## Onde ficam os dados
`~/.aniteca-desktop` (Windows: `C:\Users\SEU_USUARIO\.aniteca-desktop`): `secrets.json` (login e logins de sites), `library2.json` (biblioteca, mesmo formato do celular), `syncstate.json`, capas. "Sair da conta" apaga login, biblioteca e logins de sites.

## Requisito na nuvem
O mesmo `supabase_completo.sql` do celular, já aplicado.
