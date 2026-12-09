# Comparação entre as branches Tizen e webOS (`layout-2`)

Mapeamento de funcionalidades e correções de bugs existentes em cada
branch para orientar o alinhamento posterior entre elas.

## 1. Qual branch é qual (estado atual do repositório)

| Branch | Commit / Data | Papel | Relação com as demais |
| --- | --- | --- | --- |
| **`layout-2`** | `44386ec` + modal de sync (2026-12-09) | **webOS mais nova** | Contém 100% de `main` (`e6a4a6d`), `origin/main` (`8e1854b`) e `origin/dev` (`e6a4a6d`), mais 20 commits de redesign/recursos (incluindo o novo modal de sincronização de legendas). |
| **`tizen`** | `f00c57d` (2026-12-01, tag `last-dual-platform`) | **Tizen + webOS (dual-platform)** | Divergiu de `layout-2` logo após `194af5b` (2026-11-28). Mantém os dois alvos via `src/platform/` e `--platform=webos\|tizen`. |
| **`tizen-only`** | `d1f31d5` (2026-12-06) | **Tizen mais nova (standalone)** | Worktree em `../webos-iptv-player-tizen`. Partiu de `tizen` (`f00c57d`), removeu a pilha exclusiva do webOS (`0d2e268`) e recebeu o merge de `layout-2` até `44386ec` (`d1f31d5`), ainda sem o novo modal de sincronização de legendas. |

> **Resumo rápido:** `layout-2` é, sim, a branch webOS mais recente.
> No lado Tizen existem duas branches: `tizen` (dual-platform, atrasada
> em relação a `44386ec` e ao novo modal de sincronização de legendas) e
> `tizen-only` (já com `44386ec`, faltando apenas o novo modal de
> sincronização de legendas, além dos recursos exclusivos do webOS).

---

## 2. O que existe em `layout-2` (webOS) e NÃO existe em `tizen` (`f00c57d`)

### Funcionalidades e correções de UI/foco

| Item | Commit | Arquivos principais | Status em `tizen-only` |
| --- | --- | --- | --- |
| **Modal de sincronização de legendas com foco seguro e dicas de direção** — foco inicial no ajustador `◀ 0.00 s ▶` (`←/→` ajusta `±0,25 s`, `OK` fecha sem resetar), dois botões `[Redefinir] [OK]` alcançáveis por `↓` (foco inicial no `OK`) e dicas localizadas de legenda atrasada/adiantada nos 11 idiomas. | *(novo em `layout-2`)* | `src/components/subtitle-offset-overlay.ts`, `css/player.css`, `src/i18n/*.ts` | **Falta portar** |
| **Elenco TMDB com fotos no detalhe do filme + overlay de elenco completo** — busca `credits` no TMDB, exibe prévia com até 5 avatares, 2 primeiros nomes e `+N` na mesma faixa de *Versões*, e abre grade D-pad com escopo de foco próprio que devolve o foco ao fechar. | `44386ec` | `src/services/tmdb.ts`, `src/components/cast-overlay.ts`, `src/components/movies.ts`, `css/catalog-view.css`, `css/main.css` | **Já mergeado** (`d1f31d5`) |
| **Ocultar linha de elenco em texto simples durante/após carga do TMDB** e **espaço para legenda focada nos tiles de *More like this***. | `44386ec` | `src/components/movies.ts`, `css/catalog-view.css` | **Já mergeado** (`d1f31d5`) |
| **Fechar prompts de catálogo e overlay de elenco ao trocar de seção** (`dismissPrompt()` em `CatalogView` e chamada ao sair da seção em `App`), evitando overlay órfão. | `44386ec` | `src/components/catalog-view.ts`, `src/app.ts` | **Já mergeado** (`d1f31d5`) |

> **Nota sobre `5f291f8` (*Resume MSE live streams at the edge after a background visit*):**
> esse bug fix **já está presente em todas as três branches** (`f00c57d`
> em `tizen`, `5f291f8` em `layout-2`, mantido em `tizen-only` `d1f31d5`).

### Recursos exclusivos do webOS (presentes em `layout-2` e `tizen`, removidos em `tizen-only` `0d2e268`)

Estes itens dependem de APIs ou do serviço Node embutido do webOS (`bundled-service/`). Não foram removidos por descuido — foram retirados de `tizen-only` por não existirem no Tizen sem alternativa equivalente:

1. **Setup via celular/PC na rede local (QR Code LAN) e Upload de playlists M3U** (`SetupClient`, `UploadClient`, `bundled-service/`).
2. **Reprodução de canais com HTTP headers customizados** (`User-Agent`, `Referer`, `Origin`) via Luna Media Service ou Local Proxy (`proxy-service.ts`, `luna-media-element.ts`).
3. **Detecção de cópias MP4 que engasgam na TV + troca automática para cópia fluida** (`src/services/mp4-check.ts`, `vodMayStutter`, aviso na faixa de versões em `movies.ts`).
4. **Proporção de tela via serviço do sistema da TV** (`src/services/aspect-ratio.ts`). Em `tizen-only` foi mantida apenas a troca via CSS (`object-fit`), que funcionou na TV Samsung testada (`TZ-405`).
5. **Lembretes com o app fechado via Activity Manager** (`src/platform/webos/reminders.ts`). No Tizen só roda o agendador in-app enquanto o app está aberto.
6. **Pipelines nativos webOS, PlayReady DRM, legendas HLS/DASH nativas e camada legacy Chromium 53** (`luna-media.ts`, `playready-drm.ts`, `hls-subtitles.ts`, `dash-subtitles.ts`, `polyfills.ts`, `css/legacy-webos-*.css`).

---

## 3. O que existe em `tizen` / `tizen-only` e NÃO existe em `layout-2` (webOS)

### Funcionalidades e correções portáveis para `layout-2`

| Item | Commit | O que faz | Benefício em `layout-2` |
| --- | --- | --- | --- |
| **Velocidade de reprodução (0.5x–2x) para VOD HLS e DASH sob MSE** | `e995d48` | Em `Player.getPlaybackRateState()`, libera o seletor de velocidade quando `!platform.capabilities.nativeStreaming` (MSE respeita `video.playbackRate`, ao contrário do pipeline nativo webOS). | Destrava velocidade em VOD HLS/DASH no preview desktop e em qualquer alvo MSE, mantendo 1x no pipeline nativo do webOS. |
| **Ação `play_pause` + `isBackKey()` unificado + passthrough de teclas em campos de texto** | `1464d50`, `dd5dfea` | Adiciona a ação `'play_pause'` (chamando `pauseToggle()`), centraliza a detecção de *Back* em `src/navigation/keys.ts` (`isBackKey`) e deixa teclas mapeadas pela plataforma passarem por `<input>`/`<textarea>`. | Suporte a controles universais/HDMI-CEC com tecla combinada Play/Pause e menor duplicação de `CONFIG.KEYS.BACK` nos componentes. |
| **Bloqueio de protetor de tela durante reprodução** | `0893353` | Chama `platform.system.setScreenSaverAllowed(false)` em `playing` e `true` em `pause`, `ended`, `emptied`, `suspend()` e `stop()`. | No webOS nativo o sistema já trata `<video>`, mas manter o hook unifica o ciclo de vida entre plataformas. |
| **Log de diagnóstico corrigido em VOD direto** | `f00c57d` | Muda o rótulo do log de `"desktop direct VOD"` para `"direct VOD"` fora do caminho nativo webOS (`src/components/player-pipeline.ts`). | Diagnóstico coerente fora do webOS. |
| **Camada de abstração `src/platform/` orientada a capacidades** | `dd5dfea`, `f6fd33f`, `3c73581`, `5cd0fdb`, `710141a`, `fb6a7ca`, `0cafc98` | Troca checks diretos de `isWebOS()` por `platform.capabilities` (`nativeStreaming`, `nativeMediaService`, `systemAspectRatio`, `bundledService`), `platform.lifecycle`, `platform.keys`, `platform.reminders`, `platform.service` e `platform.system.describe()` (log `Env` mostra SO/versão reais em vez de `webOS no`). Oculta blocos dependentes do serviço nas Configurações sem perder o estado de uploads desabilitados (`5cd0fdb`). | Reduz drasticamente conflitos de merge futuros entre webOS e Tizen caso se queira manter código compartilhado. |
| **Documentação `docs/provider-tied-features.md`** *(somente em `tizen-only`)* | `0d2e268` | Lista todas as features dependentes de convenção de nomes da lista (Movie Versions, colapso na busca, More like this, restauração de acentos, ocultar títulos em árabe, Skip intro, busca de legenda por título limpo). | Útil como referência também em `layout-2`. |

### Itens específicos de plataforma/tooling do Tizen (não aplicáveis diretamente ao webOS)

- **Registro de teclas Tizen** (`tvinputdevice.registerKeyBatch` / fallback individual) e mapeamento de códigos Samsung (`10009` Back, `10252` PlayPause, `427`/`428` Canal +/-) — `1464d50`.
- **Leitura de `appControl` no boot e `appcontrol` relaunch** para abrir canal a partir de lembrete no Tizen — `0cafc98`.
- **Empacotamento, CI e testes Tizen**: `build-tizen.sh` (com `--install` e `--seed-playlist` / `SEED_XTREAM_*` via variáveis de ambiente), ícone `117x117`, lint Chromium 94 para código Tizen, projeto E2E `tizen-sim` com `src/test/fake-tizen.ts`, job CI `package-tizen`, skill `tizen-device` e documentação em `docs/tizen/` (`7284795`, `aadb1e8`, `3fc2362`, `9c773cc`, `b801d53`, `d3e7557`, `e7fb56e`, `5d99929`).
- **Remoção de branding webOS em builds Tizen** (`49ef907` / `0d2e268`).

---

## 4. Bugs e lacunas já conhecidos no Tizen (para corrigir depois)

Registrados nos testes em TV Samsung real (`docs/tizen/device-notes.md`):

1. **Áudio corta em velocidade `2x` na TV Samsung real** (Tizen 9.0 / Chromium 120): o vídeo avança a ~2.0x mas fica mudo, e `webkitAudioDecodedByteCount` permanece em `0`. Falta mapear quais taxas mantêm áudio (ex.: 1.25x / 1.5x) e limitar ou avisar o usuário.
2. **Canais que exigem `User-Agent` / `Referer` falham com 403** (`TZ-408`): o Chromium do Tizen bloqueia headers inseguros em XHR/fetch e `mpegts.js` não os envia. Solução definitiva depende do motor nativo **AVPlay** (planejado em `docs/tizen/playback-avplay.md`).
3. **Lembretes não acordam o app fechado**: `src/platform/tizen/reminders.ts` é stub; falta integrar `tizen.alarm` se for desejado comportamento equivalente ao Activity Manager do webOS.
4. **Setup sem serviço LAN**: em `tizen-only` não existe entrada via QR Code/celular, apenas digitação no controle remoto.

---

## 5. Checklist sugerido para sincronizar as branches

### Trazer para `layout-2` (webOS)
- [ ] Portar ação `'play_pause'` e `isBackKey()` (`1464d50`, `dd5dfea`).
- [ ] Portar liberação de velocidade em VOD HLS/DASH quando reproduzido via MSE (`e995d48`).
- [ ] Portar ajuste de mensagem de log `"direct VOD"` (`f00c57d`).
- [ ] *(Opcional, se quiser manter base compartilhável)* Adotar a camada `src/platform/` (`dd5dfea`..`0cafc98`) e copiar `docs/provider-tied-features.md`.

### Trazer para `tizen` e `tizen-only`
- [ ] Portar o novo modal de sincronização de legendas de `layout-2` (ajustador com foco inicial, botões `[Redefinir] [OK]` e dicas de direção nos 11 idiomas) para **`tizen-only`** e **`tizen`**.
- [ ] *(Somente `tizen` dual-platform)* Fazer merge/cherry-pick de `44386ec` (Elenco TMDB com fotos, `CastOverlay` e `dismissPrompt()` ao trocar de seção) — **já concluído em `tizen-only` (`d1f31d5`)**.

### Evoluir em `tizen-only` (ou `tizen`)
- [ ] Investigar e limitar/corrigir corte de áudio em velocidade `2x` na TV Samsung.
- [ ] Implementar motor AVPlay (ou alternativa) se precisar de canais com HTTP headers customizados (`TZ-408`).
- [ ] *(Opcional)* Agendamento de lembretes no sistema via `tizen.alarm`.
