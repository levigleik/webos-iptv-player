# Plano de Arquitetura, Progresso e Handoff — Android TV Nativo

> **Stack:** Kotlin + Jetpack Compose for TV + AndroidX Media3 (ExoPlayer)  
> **Branch:** `android-tv` (derivada de `layout-2`)  
> **Pasta no repositório:** `android-tv/` (lado a lado com o app webOS em `src/`, `css/`, `bundled-service/` e `docs/` para revisão comparativa e paridade de regras de negócio)

---

## 0. Protocolo de Continuidade para IAs (Handoff)

Este documento é a **fonte única de verdade** para o progresso do app Android TV. Qualquer IA ou pessoa que continuar o trabalho deve seguir este protocolo:

1. **Antes de codar:**
   - Leia o **Painel de Progresso** (abaixo) e o **Log de Decisões & Handoff** (Seção 10).
   - Identifique a primeira tarefa marcada como `[-]` (em andamento) ou `[ ]` (pendente) na fase ativa.
   - Abra os arquivos de referência webOS listados na tarefa (`Ref webOS: ...`) antes de implementar, para garantir paridade exata de regras e casos de borda.
2. **Durante a implementação:**
   - Respeite as regras do repositório: **apenas identificadores sintéticos** em testes e docs (`http://host/a`, `ch1`, `ch2`, `Track 1`, etc.); não altere arquivos do app webOS (`src/`, `css/`, `bundled-service/`) sem pedido explícito.
   - Toda regra de domínio/parser portada deve incluir testes unitários equivalentes aos `*.test.ts` do webOS.
   - Todo bug corrigido deve incluir teste de regressão.
3. **Ao concluir (ou pausar) uma sessão:**
   - Marque os checkboxes concluídos como `[x]` (ou `[-]` se parcial, anotando o que falta).
   - Atualize a tabela **Painel de Progresso** (status, contagem de checks e próxima tarefa sugerida).
   - Adicione uma linha no **Log de Decisões & Handoff** (Seção 10) registrando: data, tarefas concluídas, decisões técnicas fixadas (ex.: versões, `applicationId`, desvios intencionais do webOS), comandos executados e qualquer bloqueio/pendência.
   - **Nunca faça commit sem pedido explícito do usuário.**

### Painel de Progresso

| Fase | Escopo | Status | Checks | Gate de saída |
| --- | --- | --- | --- | --- |
| **Fase 0** | Setup Gradle, Manifest TV, Design System (15 temas), Sync i18n (11 idiomas), CI | `DONE` | `7 / 7` | `./gradlew assembleDebug` + sync i18n ok |
| **Fase 1** | `:core:model`, `:core:parsers`, `:core:database` (Room + FTS5), `:core:network`, `:core:domain` | `DONE` | `11 / 11` | `./gradlew :core:model:test :core:parsers:test :core:domain:test :core:database:testDebugUnitTest :core:network:testDebugUnitTest` |
| **Fase 2** | `:core:player` (Media3) + Navegação (Drawer/TabBar) + Live TV + Live Preview + Player/OSD/Sidebar/Menu | `DONE` | `11 / 11` | `:core:player:testDebugUnitTest` + `:app:assembleDebug` ok (APK pronto para emulador/TV) |
| **Fase 3** | EPG (3 painéis + busca), Catch-up (8 formatos), Live DVR, Seek Previews, Lembretes (`AlarmManager`) | `DONE` | `7 / 7` | EPG + Catch-up + DVR + Seek Previews + Lembretes compilados e testados |
| **Fase 4** | Catálogo Xtream (Home, Movies, Series, Versões), TMDB (Related + Cast), Skip Intro, Up Next, Search FTS5 | `DONE` | `9 / 9` | Preload streaming + Search FTS + VOD/Series/TMDB/UpNext compilados e testados |
| **Fase 5** | Legendas Online + Offset + ASS/SSA, Controle Parental, Editor de Canais, Health, Settings, LAN Server (QR) | `DONE` | `9 / 9` | Todas as 15 seções de Settings + LAN QR + Parental + Legendas Online/Offset/ASS ok |
| **Fase 6** | Profiling Low-RAM (1–2 GB), Baseline Profiles, R8, Auto Frame Rate, Testes D-pad E2E, Release APK/AAB | `DONE` | `7 / 7` | R8 Release APKs (6,2 MB ABI / 6,3 MB univ.) + AAB + Baseline Profile + `DpadFocusInvariantsTest` ok |
| **Fase 7** | **Paridade visual 1:1 com o webOS atual** (telas refeitas a partir das capturas reais em `design-screenshots/webos/`) | `IN PROGRESS` | `18 / 29` | Cada tela do emulador lado a lado com a referência, com lista Xtream real, sem diferença de layout, texto ou fluxo |

- **Fase ativa:** `Fase 7 — Paridade visual 1:1 com o webOS`. As Fases 0–6 marcaram "DONE" testando só com listas sintéticas; com uma lista Xtream real o app dava OOM ao carregar e fechava ao abrir um filme, e nenhuma tela segue o layout do webOS.
- **Próxima tarefa sugerida:** a primeira `[ ]` da Fase 7 (Seção 6).

---

## 1. Visão Geral e Objetivos

Construir a versão nativa de **Android TV / Google TV / Fire TV** do IPTV Player com **paridade funcional 100%** em relação ao app webOS na branch `layout-2`, explorando os recursos nativos do Android TV (Media3/ExoPlayer, SQLite + FTS5, `AlarmManager`, foco D-pad nativo e baixo consumo de memória).

### Por que manter na mesma pasta do repositório (`android-tv/`)

1. **Revisão side-by-side:** comparar diretamente cada regra de negócio, parser, fórmula de URL de catch-up, regra parental, layout e caso de borda com a implementação real em `src/`.
2. **Paridade de testes:** portar casos de teste e fixtures sintéticos dos `*.test.ts` do webOS para JUnit em Kotlin.
3. **Fontes únicas reutilizáveis:**
   - Paletas dos 15 temas (`css/themes.css` e `src/config/themes.ts`).
   - Traduções dos 11 idiomas (`src/i18n/*.ts`) convertidas automaticamente para recursos Android (`res/values-*/strings.xml`).
   - Página web do configurador LAN (`bundled-service/src/setup/setup-page.html`) e contrato HTTP (`docs/lan-service.md`).
   - Ícones vetoriais e assets (`assets/`, `src/components/icons.ts`).
4. **Isolamento total do build webOS:** `npm run typecheck`, `npm run lint`, `npm test`, `npm run test:e2e` e `./build.sh` operam apenas sobre `src/`, `css/`, `bundled-service/` e `e2e/`. Um `android-tv/.gitignore` dedicado mantém artefatos Gradle/APK fora do Git.

### Alvos de plataforma e requisitos não funcionais

| Critério | Meta |
| --- | --- |
| **SDK mínimo** | Android 7.0 (`minSdk = 24`) — cobre Android TV, Google TV e Fire TV (Fire OS 6+). |
| **SDK alvo / compilação** | `compileSdk = 35`, `targetSdk = 35`. |
| **Sem dependência de GMS** | 100% compatível com Fire TV e TV boxes AOSP (sem Firebase/Play Services obrigatórios). |
| **Hardware de referência (piso)** | TV boxes com 1–2 GB RAM, CPU quad-core ARMv7/ARM64. |
| **Orçamento de memória** | Boot < 80 MB PSS; pico com catálogo gigante (185k filmes + 10k canais + busca) < 250 MB PSS. |
| **Fluidez** | 60 fps estáveis na navegação D-pad (EPG, listas longas, trilhos horizontais), zero ANR. |
| **Cold start** | Primeira tela utilizável em < 1,5 s com cache quente. |

---

## 2. Stack Tecnológica

| Camada | Escolha | Motivo |
| --- | --- | --- |
| **Linguagem** | Kotlin 2.1+ (`Coroutines`, `Flow`, `kotlinx.serialization`) | Segurança de tipos, concorrência estruturada e ecossistema moderno. |
| **UI 10-foot** | Jetpack Compose + `androidx.tv:tv-material` + `androidx.tv:tv-foundation` | UI declarativa otimizada para TV, foco D-pad integrado, sem boilerplate XML Leanback legado. |
| **Arquitetura** | Multi-módulo Gradle + MVI/MVVM unidirecional (`StateFlow` + `SharedFlow`) | Separa domínio puro (testável na JVM em ms) de UI e Android SDK. |
| **DI** | Hilt (KSP) | Padrão Android para ViewModels, WorkManager e singletons. |
| **Player** | AndroidX Media3 (`exoplayer`, `hls`, `dash`, `datasource-okhttp`, `ui`, `session`) + decoder FFmpeg áudio | HLS, MPEG-DASH, MPEG-TS, headers HTTP nativos, Widevine/PlayReady/ClearKey, HDR10/HLG/Dolby Vision e passthrough Dolby/DTS. |
| **Legendas ASS/SSA** | Media3 nativo (WebVTT, SRT, TTML, CEA-608/708, DVB/PGS) + módulo dedicado ASS/SSA (`libass` JNI ou renderizador Canvas com fallback) | Garante fidelidade em legendas estilizadas de séries/animes + offset ao vivo. |
| **Rede & Streaming** | OkHttp 4 + Okio (`JsonReader` / `XmlPullParser` + `GZIPInputStream` / `ZipInputStream`) | Streaming real de JSONs Xtream (até 256 MB), XMLTV `.xml`/`.xml.gz` e legendas `.zip` sem OOM. |
| **Persistência** | **Room (SQLite) + FTS5** (dados + caches + busca) + **DataStore** (prefs) + **Keystore/Encrypted** (PIN/credenciais) | Substitui IndexedDB + Web Workers com busca < 20 ms e sem limite de 48 MB do browser. |
| **Imagens** | Coil 3 (`coil-compose`, `coil-network-okhttp`) | Cache controlado para TV low-RAM + downsampling exato para o tamanho de cada card. |
| **Servidor LAN** | Ktor CIO embarcado (`ktor-server-cio`) + ZXing (QR Code) | Servidor HTTP leve no próprio app para setup via celular e upload `.m3u`. |
| **Agendamento** | `WorkManager` (refresh periódico) + `AlarmManager` (lembretes exatos) | Confiável mesmo com o app fechado. |
| **Testes** | JUnit 5, Coroutines Test, Turbine, Room In-Memory, Compose UI Test (`KeyEvent` D-pad) | Espelha a cobertura Vitest/Playwright do webOS. |

---

## 3. Estrutura de Módulos e Diretórios (`android-tv/`)

```text
android-tv/
├── PLAN.md                         # Este documento (arquitetura + checks + handoff)
├── .gitignore                      # Ignora .gradle/, build/, local.properties, *.apk, *.aab, .idea/
├── settings.gradle.kts
├── build.gradle.kts
├── gradle.properties
├── gradle/
│   └── libs.versions.toml          # Version Catalog centralizado
├── scripts/
│   ├── sync-i18n.mjs               # Converte src/i18n/*.ts → core/i18n/src/main/res/values-*/strings.xml
│   └── atv.sh                      # Helper ADB análogo a scripts/tv.sh
├── app/                            # Application, MainActivity (LEANBACK_LAUNCHER), NavHost, Hilt root
├── core/
│   ├── model/                      # JVM puro: modelos (src/types.ts) e constantes (src/config.ts)
│   ├── parsers/                    # JVM puro: M3U, XMLTV, MPD, MKV/MP4 probe, SRT/WebVTT/ASS, ZIP/GZIP, JSON stream
│   ├── network/                    # OkHttp, XtreamClient, TMDB, SubDL/OpenSubtitles/Assrt, Health, PlaylistLoader
│   ├── database/                   # Room (user_data.db + cache.db com FTS5), DAOs, DataStore
│   ├── domain/                     # JVM puro: regras de negócio (EpgMatcher, Parental, Customization, CatchupUrl,
│   │                               # ChannelIdentity, GuideSources, MovieVersions, RelatedTitles, ArabicFilter,
│   │                               # CatalogConcealment, CatalogSort, LostAccents, XtreamLiveMatch, Dvr, SeekScrub)
│   ├── player/                     # Media3 ExoPlayer, Tracks, DRM, SeekPreview, DVR, Watchdogs, Recovery, Subtitles
│   ├── lan-server/                 # Ktor CIO HTTP server, pairing, upload M3U, QR code, setup-page.html
│   ├── designsystem/               # 15 temas, OverlayStyle, TextSize, AnimationMode, FocusRing, Icons, Badges, Prompts, Toast
│   └── i18n/                       # Recursos XML nos 11 locales + pseudo-locale debug + troca em runtime
└── feature/
    ├── navigation/                 # TabBar/Drawer lateral oculto, AccountSwitcher, exit-on-double-back
    ├── home/                       # Home (hero + abas Movies/Series + Continue Watching + rails)
    ├── live/                       # ChannelList, grupos, LivePreview integrado, LiveCategoryPicker, ChannelListEditor
    ├── epg/                        # Grade EPG 3 painéis, busca no guia, CatchupResumePrompt
    ├── catalog/                    # Movies & Series (rails, grid, filtros, sort, detail, CastOverlay)
    ├── search/                     # Busca global (Movies/Series) e busca Live + SearchHistoryDropdown
    ├── player/                     # PlayerScreen (vídeo + modo Rádio), OSD, Sidebar, PlayerMenu,
    │                               # SubtitleSearchOverlay, SubtitleOffsetOverlay, UpNext, NumberEntry
    ├── settings/                   # Todas as seções de Settings + Device Setup QR + Theme Picker
    ├── parental/                   # ParentalControlsScreen + ParentalPinPrompt
    └── reminders/                  # ReminderManager + ReminderPrompt + BroadcastReceiver/Alarm
```

> **Regra de pureza:** `:core:model`, `:core:parsers` e `:core:domain` devem permanecer **módulos Kotlin/JVM puros** (sem dependência do Android SDK) para testes instantâneos e fácil comparação 1:1 com `src/`.

---

## 4. Mapa Completo de Equivalência (webOS → Android TV)

| Área | webOS (referência no repo) | Android TV (`android-tv/`) | Notas de adaptação |
| --- | --- | --- | --- |
| **Entry & Orquestração** | `src/app.ts` | `app/.../MainActivity.kt`, `AppViewModel.kt`, `AppNavHost.kt` | `ProcessLifecycleOwner` controla `until-backgrounded` do parental. |
| **Tipos & Config** | `src/types.ts`, `src/config.ts` | `:core:model` | `@Immutable` data classes para Compose. |
| **Parsers & Descompressão** | `src/parsers/*.ts`, `src/utils/unzip.ts`, `srt.ts`, `webvtt.ts`, `subtitle-decode.ts` | `:core:parsers` | Streaming `Okio`/`JsonReader`/`XmlPullParser`; `.gz` (XMLTV) e `.zip` (legendas SubDL/Assrt). |
| **Identidade & Customização de Canais** | `src/utils/channel.ts`, `channel-identity.ts`, `playlist.ts`, `services/channel-customization.ts` | `:core:domain` | Resolução em 3 níveis (`exact` → `stream` → `key` → `index`) e suporte a `legacyChannelKey`. |
| **Fontes EPG, Offset & Índice Temporal** | `src/utils/guide-sources.ts`, `epg-offset.ts`, `epg-time-index.ts`, `services/epg-service.ts` | `:core:domain` + `:core:database` | Prioridade manual > M3U > Xtream, respeito a `guideOffSources`, busca binária de programa atual/próximo. |
| **Xtream & Catálogo** | `src/services/xtream-client.ts`, `xtream-catalog.ts`, `xtream-catalog-stream.ts`, `xtream-archive.ts`, `utils/xtream-url.ts`, `xtream-category-filter.ts`, `xtream-live-match.ts` | `:core:network` + `:core:database` + `:core:domain` | 1 request único (`get_vod_streams` / `get_series`), sem fallback por categoria, cooldown 1 h, gravação streaming no Room + FTS5. |
| **Catálogo: Versões, Relacionados, Filtros & Acentos** | `src/utils/movie-versions.ts`, `related-titles.ts`, `catalog-sort.ts`, `catalog-items.ts`, `catalog-concealment.ts`, `arabic-script.ts`, `arabic-text.ts`, `unicode-text.ts`, `lost-accents.ts` | `:core:domain` | Colapso de cópias de filmes, filtro `Hide Arabic titles`, reparo de acentos em gêneros (`repairGenres`), ocultação parental/manual consistente. |
| **Storage & Cache** | `src/services/storage-service.ts`, `idb-*.ts`, `catalog-cache-codec.ts`, `epg-cache-codec.ts` | `:core:database` | `user_data.db` separado de `cache.db` + `DataStore`. |
| **Workers & Busca** | `src/workers/*.ts`, `services/search-index-store.ts`, `utils/channel-search.ts` | Room **FTS5** + `Dispatchers.Default/IO` | FTS5 sobre texto normalizado (`foldSearchText`) elimina workers e índices em RAM. |
| **Player & Pipeline** | `src/components/player*.ts`, `luna-media-element.ts`, `mse/*`, `services/luna-media.ts`, `proxy-service.ts`, `playready-drm.ts`, `drm-config.ts`, `manifest-service.ts`, `playback-rate.ts`, `aspect-ratio.ts`, `media-probe.ts`, `mp4-check.ts`, `utils/dvr.ts`, `seek-scrub.ts`, `stall-watchdog.ts`, `startup-watchdog.ts`, `stream-info.ts`, `audio-tracks.ts`, `subtitle-tracks.ts` | `:core:player` (`IptvPlayerEngine` sobre Media3) | Elimina Luna Media, proxy loopback obrigatório, Shaka MSE e polyfills Chromium 53. Inclui modo Rádio (`player-presentation.ts`) e verificação opcional de MP4 (`mp4-check.ts`). |
| **Legendas Online & Sidecar** | `src/services/vod-subtitles.ts`, `hls-subtitles.ts`, `dash-subtitles.ts`, `ass-subtitles.ts`, `webvtt-cue-track.ts`, `subtitle-search/*` (`subdl`, `opensubtitles`, `assrt`, `search-title`) | `:core:network` + `:core:player` | Limpeza de título (`search-title.ts`), 3 provedores, filtro `onlyPreferredLanguage`, offset ±60 s ao vivo e suporte ASS/SSA. |
| **Navegação, Foco & UI Primitives** | `src/navigation/*.ts`, `components/confirmation-prompt.ts`, `toast.ts`, `dropdown.ts`, `toggle-controls.ts`, `live-badge.ts`, `parental-badge.ts`, `group-icon.ts`, `key-hints.ts`, `icons.ts`, `utils/avatar.ts` | `:core:designsystem` + `:feature:navigation` | Foco Compose com tier de overlays/modais; alternativas sem tecla colorida para controles minimalistas. |
| **Telas Principais** | `tab-bar.ts`, `account-switcher.ts`, `home.ts`, `channel-list.ts`, `live-preview.ts`, `live-category-picker.ts`, `channel-list-editor.ts`, `epg-grid.ts`, `catchup-resume-prompt.ts`, `movies.ts`, `series.ts`, `catalog-view.ts`, `catalog-column.ts`, `cast-overlay.ts`, `search.ts`, `search-history-dropdown.ts`, `settings.ts`, `parental-controls.ts`, `parental-pin-prompt.ts`, `reminder-manager.ts`, `reminder-prompt.ts`, `player-osd.ts`, `player-menu.ts`, `sidebar.ts`, `number-entry.ts`, `subtitle-search-overlay.ts`, `subtitle-offset-overlay.ts` | Módulos `:feature:*` | Paridade visual e comportamental em Compose for TV. |
| **TMDB** | `src/services/tmdb.ts` | `:core:network` | Sinopse localizada, `More like this` pontuado e `CastOverlay` com fotos (`w185`). |
| **Temas, Motion & i18n** | `css/*.css`, `config/themes.ts`, `theme-service.ts`, `motion-service.ts`, `src/i18n/*.ts` (11 idiomas + `pseudo.ts`) | `:core:designsystem` + `:core:i18n` | 15 temas + Dark/Frosted + TextSize 80–150% + AnimationMode + sync i18n automático. |
| **LAN Service & Uploads** | `bundled-service/src/lan/*`, `setup/*`, `upload/*`, `services/setup-client.ts`, `upload-client.ts` | `:core:lan-server` (Ktor CIO) | Servidor HTTP embarcado no processo Android + QR Code ZXing. |
| **Lembretes** | `src/services/reminder-service.ts`, `bundled-service/src/reminder/*` | `:feature:reminders` (`AlarmManager`) | Dispara mesmo com app fechado + deep-link para o canal. |

---

## 5. Arquitetura Detalhada por Subsistema

### 5.1 Persistência, Cache e Busca Instantânea (Room + FTS5 + DataStore)

Separamos rigorosamente **dados do usuário** e **cache descartável** em dois bancos SQLite independentes:

#### A) `user_data.db` (Durável — nunca limpo por pressão de cache)
- `playlist_entries` (`id`, `name`, `url`, `source` [`url`|`upload`|`xtream`], `enabled`, `xtream_*`, `live_output`, `live_categories_json`, `guide_off`, `count`, `revision`, `sort_order`)
- `manual_epg_sources` (`url`, `playlist_ids_json`, `offset_minutes`, `priority`)
- `favorites` (`channel_key`, `added_at`)
- `channel_overrides` (`channel_key`, `custom_name`, `custom_group`, `epg_channel_id`, `epg_offset_delta_min`, `hidden`, `sort_index`)
- `group_overrides` (`group_key`, `custom_name`, `hidden`, `is_custom`, `sort_index`)
- `resume_entries` (`account_id`, `kind` [`vod`|`episode`], `item_id`, `name`, `poster`, `ext`, `position_secs`, `duration_secs`, `updated_at`, `season`, `episode`, `category_id`, `watchlist_owner_json`, `episode_queue_json`)
- `watchlist_entries` (`account_id`, `kind` [`vod`|`series`], `item_id`, `name`, `poster`, `rating`, `category_id`, `container_extension`, `added_at`)
- `catalog_marks` (`account_id`, `kind` [`vod`|`series`|`episode`], `item_id`, `watched`, `hidden`, `updated_at`)
- `catchup_progress` (`channel_key`, `prog_start_ms`, `prog_end_ms`, `epg_source_url`, `title`, `description`, `icon`, `catchup_id`, `position_secs`, `duration_secs`, `updated_at`, `completed`)
- `recently_watched_live` (`channel_key`, `updated_at`)
- `reminders` (`channel_key`, `start_ms`, `stop_ms`, `channel_name`, `title`, `playlist_ids_json`, `epg_source_url`, `answered`)
- `playback_prefs` (`scope_key`, `audio_name`, `audio_lang`, `sub_off`, `sub_cc`, `sub_name`, `sub_lang`, `sub_offset_secs`, `aspect_ratio`, `picked_online_sub_json`)
- `skip_intro_prefs` (`account_id`, `series_id`, `seconds`)
- `parental_config` + `parental_rules` + `parental_approved_sources`
- `search_history` (`query`, `updated_at` — máx. 10)
- `live_category_snapshots` (`playlist_id`, `known_ids_json`, `announced_ids_json`, `counts_json`)

#### B) `cache.db` (Descartável — recriável a qualquer momento)
- `cached_channels` + `cached_channels_fts` (FTS5 sobre nome normalizado)
- `cached_epg_channels` + `cached_epg_programmes` (índice composto `(epg_id, start_ms, stop_ms)`)
- `cached_vod_categories` & `cached_series_categories`
- `cached_vod_items` + `cached_vod_fts` (FTS5 para 185k+ filmes sem estourar RAM)
- `cached_series_items` + `cached_series_fts`
- `channel_health` (`status`, `consecutive_failures`, `last_checked_at`, `last_healthy_at`, `latency_ms`, `error`)
- `cache_metadata` (`resource_key`, `fetched_at`, `refused_at`, `etag`, `byte_size`)
- `mp4_check_cache` e `tmdb_cache`

#### C) Preferências rápidas (`DataStore`)
Tema, `overlayStyle`, `textSize`, `animationMode`, `localePreference`, `autoPlay`, `livePreview`, `showGuideTab`, `tabOrder`, `channelCycleMode`, `playerOsdTimeoutMs`, `numberEntryOsdTimeoutMs`, `liveReconnectAttempts`, intervalos de refresh (playlist/EPG/Xtream), `tzMode`, `epgTzOffset`, `hideArabic`, `showHiddenChannels`, `selectedXtreamAccountId`, `lastChannel`, `catalogSort` (VOD/Series), `onlineSubtitleConfig` (incluindo `onlyPreferredLanguage`), `tmdbApiKey`, `parentalThrottle`, `autoFrameRate`.

#### D) Regras de ingestão preservadas da fork `layout-2`
- **1 request por catálogo:** `get_vod_streams` seguido de `get_series` (sequenciais), agendado ~10 s após startup (`SEARCH_CATALOG_PRELOAD_DELAY_MS`).
- **Sem fallback por categoria:** erro/vazio registra `refused_at` com cooldown de 1 h (`WHOLE_CATALOG_RETRY_MS`) para não tomar bloqueio HTTP 403.
- **Streaming real:** `OkHttp` → `BufferedSource` → `JsonReader` gravando lotes de 1.000 itens em transações SQLite.
- **Hide Arabic titles:** coluna `is_arabic` pré-calculada via `arabic-script.ts` (apenas escrita árabe real; ignora `"AR |"`), filtrada direto em SQL sem recarregar nada.
- **Guide Off por conta:** alternar `guide_off` recarrega apenas o EPG.

---

### 5.2 Engine de Mídia (AndroidX Media3 / ExoPlayer)

```text
StreamRequest (URL + httpHeaders + DRM + Sidecar Subtitles)
        │
        ▼
┌──────────────────────────────────────────────────────────┐
│  IptvPlayerEngine (Media3 ExoPlayer)                     │
│  ├─ OkHttpDataSource.Factory (headers dinâmicos/cookies) │
│  ├─ DefaultMediaSourceFactory (HLS, DASH, TS, MP4, MKV)  │
│  ├─ DefaultDrmSessionManager (Widevine, PlayReady, CK)   │
│  ├─ DefaultRenderersFactory (HW + extensão FFmpeg áudio) │
│  ├─ LiveDvrController (janela sliding, go-to-live/oldest)│
│  ├─ SeekPreviewController (OTT/Flussonic/Nimble/HLS/DASH)│
│  ├─ TrackManager (Áudio/Legendas + prefs por item)       │
│  ├─ SubtitlePipeline (nativo + sidecar + offset + ASS)   │
│  └─ Watchdogs (Startup 15s, Stall 10s, Auto-Reconnect)   │
└──────────────────────────────────────────────────────────┘
```

- **Headers HTTP customizados:** `Referer`, `User-Agent`, `Cookie`, `Authorization` e headers de `#EXTHTTP` / `|Name=Value` aplicados no `OkHttpDataSource.Factory` por `MediaItem` (com `CookieJar` por sessão e opção de desligar headers para depuração).
- **DRM:** Widevine, PlayReady e ClearKey via `#KODIPROP:inputstream.adaptive.*` mapeados para `MediaItem.DrmConfiguration`.
- **Áudio & Passthrough:** HDR10/HLG/Dolby Vision + passthrough AC3/E-AC3/Dolby Atmos/DTS quando suportado pela TV + fallback FFmpeg em software para codecs não decodificados em hardware.
- **Stream Info (OSD):** via `AnalyticsListener` (resolução, HDR/colorInfo, fps, codec vídeo/áudio, canais de áudio).
- **Modo Rádio:** apresentação dedicada (`radio == true` ou stream somente áudio) exibindo logo do canal, programa atual e status.
- **Legendas:**
  - In-stream: WebVTT, TTML/IMSC, CEA-608/708, SubRip/MKV, DVB/PGS.
  - Sidecar VOD e Busca Online (SubDL, OpenSubtitles, Assrt — incluindo descompressão `.zip`): ajuste de timing em tempo real (`±60 s`, passo `0,25 s`) sem recarregar o vídeo.
  - **ASS/SSA:** parser/fallback limpo inicial + integração `libass` JNI para renderização fiel em `Canvas`/`SurfaceView` sincronizada a `position + subtitleOffsetMs`.
- **Aspect Ratio (`Auto`, `16:9`, `4:3`, `Zoom`), Velocidade (`0.5×–2×`), Skip Intro (`15s..120s`, padrão `90s`), Resync A/V (`-0.5s` flush), Watchdogs & Recovery (Startup 15s, Stall 10s, reconnect + próximo canal).**
- **Live Preview sem rebuffering:** `SharedPlayerSession` transfere a mesma instância de `ExoPlayer` da `SurfaceView` do preview lateral para a `PlayerScreen` em tela cheia.
- **Seek Acelerado (`[10, 30, 60, 120, 300]` s, hold `500 ms`, commit `800 ms`, `SEEK_END_PAD = 2 s`) + Seek Previews (OTT/Flussonic/Nimble/HLS/DASH).**
- **Auto Frame Rate:** `C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_ONLY_IF_SEAMLESS` (e modo completo configurável em Settings Avançadas no Android 11+).

---

### 5.3 Navegação 10-Foot, Foco e Controle Remoto

- **Disciplina de foco único:** apenas 1 anel de foco visível por vez; hierarquia `Base < Drawer < PlayerOverlay < Modal`; modais aprisionam foco (`FocusRequester.Cancel` no `exit`) e restauram exatamente o item anterior ao fechar (`focusRestorer` + mapa por `itemKey`).
- **Drawer lateral oculto (`TabBar`):** abre com `DPAD_LEFT` na borda esquerda ou `BACK` na raiz; hospeda `AccountSwitcher`, botão de relock parental, `Search` (topo) e abas reordenáveis (`Home`, `Movies`, `Series`, `Live`, `Guide`, `Settings`; modo M3U-only mostra `Live`, `Guide`, `Settings`); 2× `BACK` sai do app.
- **Compatibilidade dupla de controle remoto:**
  - Controles completos (TVs com botões coloridos e dígitos `0–9`): `KEYCODE_PROG_RED/GREEN/YELLOW/BLUE`, `KEYCODE_CHANNEL_UP/DOWN`, `KEYCODE_0..9` (`NumberEntry`), teclas de mídia.
  - Controles minimalistas (sem cores/números): toda ação colorida possui acesso de 1ª classe via **Long-press OK** (menu de contexto), `KEYCODE_MENU`, botões focáveis na OSD/cabeçalhos e `PlayerMenu`, além de busca por voz (`RecognizerIntent`) opcional.

---

### 5.4 Design System, Temas, Tipografia e i18n

- **15 temas** portados 1:1 de `css/themes.css` (`midnight`, `ember`, `emerald`, `amethyst`, `daylight`, `plum-night`, `arctic`, `ocean-dark`, `vintage-amber`, `pastel-mocha`, `neon-night`, `pastel-latte`, `paper-light`, `burgundy`, `cobalt-slate`), com live preview ao mover o D-pad no picker.
- **Overlay Style:** `Dark` e `Frosted` (`Modifier.blur` em Android 12+, fallback translúcido em Android 7–11).
- **Text Size:** `80%` a `150%` escalando apenas tipografia sem deformar controles.
- **Animation Mode:** `Essential`, `Reduced`, `Full`.
- **i18n:** script `android-tv/scripts/sync-i18n.mjs` gerando os 11 locales (`en`, `de`, `es`, `fr`, `it`, `pl`, `pt-BR`, `ru`, `tr`, `uk`, `zh-CN`) + suporte a pseudo-locale em debug + troca de idioma em runtime (`AppCompatDelegate.setApplicationLocales`).

---

### 5.5 Servidor LAN Embutido (Device Setup via QR Code)

- Ktor Server CIO (`0.0.0.0:<ephemeral>`) ativo durante Device Setup + descoberta do IPv4 LAN (Ethernet/Wi-Fi) + QR Code ZXing + pareamento 4 dígitos com rate-limit.
- Reutiliza `bundled-service/src/setup/setup-page.html` e expõe o mesmo contrato HTTP (`/setup`, `/pair`, `/setup-state`, `/setup-actions`, `/uploads`), aplicando alterações em tempo real no repositório local via `Flow`.

---

### 5.6 Controle Parental e Lembretes

- **Parental:** PIN 4 dígitos (`SHA-256 + salt`), throttle após 5 erros (`30 s` até `15 min`), regras de grupo/categoria/item, sugestão de grupos adultos, `approvedSources`, modos `show-locked`/`hide-locked`, durações `once`/`5-minutes`/`15-minutes`/`until-backgrounded`.
- **Lembretes:** `AlarmManager` + `BroadcastReceiver`; in-app mostra `ReminderPrompt`; app fechado dispara notificação de alta prioridade com ação para abrir o canal direto; tela `ReminderManager` agrupada por data.

---

## 6. Checklist Detalhado de Execução por Fase

> Legenda: `[ ]` pendente · `[-]` em andamento · `[x]` concluído

### Fase 0 — Fundação, Build, Design System e i18n

- [x] **T0.1 — Scaffold Gradle multi-módulo e `.gitignore`**
  - Criar `android-tv/settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `gradle/libs.versions.toml`, `android-tv/.gitignore` e os módulos vazios definidos na Seção 3.
  - Verificar: `./gradlew tasks` executa sem erros.
- [x] **T0.2 — Manifest Android TV e Segurança de Rede**
  - Configurar `MainActivity` com `LEANBACK_LAUNCHER`, `touchscreen required="false"`, `leanback required="false"`, banner TV, ícone adaptativo e `network_security_config.xml` permitindo HTTP cleartext.
  - Verificar: `./gradlew :app:assembleDebug` gera APK instalável em emulador Android TV.
- [x] **T0.3 — Design System: 15 temas + OverlayStyle + TextSize + AnimationMode**
  - *Ref webOS:* `css/themes.css`, `src/config/themes.ts`, `src/services/theme-service.ts`, `src/services/motion-service.ts`, `css/main.css`.
  - Implementar `IptvTheme`, `IptvColors`, `IptvTypography` (escala 80–150%), `OverlayStyle` (`Dark`/`Frosted`) e `AnimationMode` (`Essential`/`Reduced`/`Full`).
  - Verificar: testes unitários de tokens/validação + preview Compose dos temas.
- [x] **T0.4 — Primitivos de UI 10-foot e Foco**
  - *Ref webOS:* `src/navigation/focus-scope.ts`, `focus-ring.ts`, `components/icons.ts`, `confirmation-prompt.ts`, `toast.ts`, `dropdown.ts`, `toggle-controls.ts`, `live-badge.ts`, `parental-badge.ts`, `group-icon.ts`, `key-hints.ts`, `utils/avatar.ts`.
  - Implementar `TvFocusRing`, `TvModalContainer` (trap + restore de foco), `ConfirmationDialog`, `ToastHost`, `LiveBadge`, `ParentalBadge`, `GroupIcon`, `AvatarBadge` e conjunto de ícones vetoriais.
  - Verificar: teste Compose UI validando trap/restore de foco em modal.
- [x] **T0.5 — Script de sincronização i18n (11 locales + pseudo)**
  - *Ref webOS:* `src/i18n/*.ts`.
  - Criar `android-tv/scripts/sync-i18n.mjs` gerando `core/i18n/src/main/res/values-*/strings.xml` e `LocaleManager` para troca em runtime.
  - Verificar: script gera os 11 locales sem placeholders quebrados e `./gradlew :core:i18n:assembleDebug` passa.
- [x] **T0.6 — Helper ADB (`android-tv/scripts/atv.sh`)**
  - *Ref webOS:* `scripts/tv.sh`.
  - Comandos: `logs`, `mem`, `gfx`, `key`, `screenshot`, `install`.
- [x] **T0.7 — Workflow CI Android TV**
  - Criar `.github/workflows/android-tv.yml` (disparado em mudanças de `android-tv/**`), executando testes unitários JVM + `assembleDebug`.

### Fase 1 — Núcleo de Domínio, Parsers, Rede e Banco SQLite

- [x] **T1.1 — `:core:model` (modelos e constantes)**
  - *Ref webOS:* `src/types.ts`, `src/config.ts`.
  - Definir todas as data classes imutáveis e constantes `AppConfig`.
  - Verificar: `./gradlew :core:model:test`.
- [x] **T1.2 — Parser M3U + detecção de formato**
  - *Ref webOS:* `src/parsers/m3u-parser.ts`, `m3u-loader.ts`, `m3u-parser.test.ts`.
  - Suportar `#EXTINF`, `#EXTGRP`, `#EXTHTTP`, `|Header=Value`, `#KODIPROP`, catch-up herdado/por canal, `seek_preview`, `radio`, `tvg-shift`, `channelNumber`, multi-grupo, issues e formatos (`extended-m3u`, `simple-m3u`, `hls-*`, `dash`, `xmltv`, `json`, `html`).
  - Verificar: `M3uParserTest` cobrindo casos de `m3u-parser.test.ts`.
- [x] **T1.3 — Parser XMLTV em streaming + GZIP**
  - *Ref webOS:* `src/parsers/xmltv-parser.ts`, `xmltv-loader.ts`, `xmltv-parser.test.ts`.
  - `XmlPullParser` streaming sobre `.xml` e `.xml.gz`, aliases, `catchup-id`, `tzOffsetMinutes`, teto configurável de programas.
  - Verificar: `XmltvParserTest`.
- [x] **T1.4 — Parsers MPD, Legendas (SRT/WebVTT/ASS), ZIP e JSON streaming**
  - *Ref webOS:* `src/parsers/mpd-manifest.ts`, `json-array-stream.ts`, `mkv-info.ts`, `mp4-info.ts`, `utils/srt.ts`, `webvtt.ts`, `subtitle-decode.ts`, `unzip.ts`.
  - Incluir decodificação de charsets legados (UTF-8 / Windows-1252 / etc.) e extração de `.zip` para legendas online.
  - Verificar: testes unitários em `:core:parsers`.
- [x] **T1.5 — Identidade de Canais, Customização e Fontes EPG**
  - *Ref webOS:* `src/utils/channel.ts`, `channel-identity.ts`, `playlist.ts`, `guide-sources.ts`, `epg-offset.ts`, `epg-time-index.ts`, `services/channel-customization.ts`.
  - Verificar: testes unitários para resolução de `LastChannel`, deduplicação multi-playlist, prioridade de fontes EPG e busca binária temporal.
- [x] **T1.6 — Utilitários de Catch-up, Xtream URLs e DVR**
  - *Ref webOS:* `src/utils/catchup-url.ts`, `xtream-url.ts`, `xtream-category-filter.ts`, `xtream-live-match.ts`, `dvr.ts`, `seek-scrub.ts`.
  - Cobrir todos os formatos de catch-up (`default`, `append`, `shift`, `archive`, `timeshift`, `vod`, Flussonic, Xtream `xc`).
  - Verificar: `CatchupUrlTest`, `XtreamUrlTest`, `DvrTest`, `SeekScrubTest`.
- [x] **T1.7 — Utilitários de Catálogo, Versões, Filtro Árabe e Busca**
  - *Ref webOS:* `src/utils/movie-versions.ts`, `related-titles.ts`, `catalog-sort.ts`, `catalog-items.ts`, `catalog-concealment.ts`, `arabic-script.ts`, `lost-accents.ts`, `channel-search.ts`, `services/skip-intro.ts`.
  - Verificar: `MovieVersionsTest`, `ArabicScriptTest`, `CatalogSortTest`, `RelatedTitlesTest`, `ChannelSearchTest`.
- [x] **T1.8 — Banco `user_data.db` (Room) + `PreferencesDataStore`**
  - *Ref webOS:* `src/services/storage-service.ts`, `idb-user-data.ts`, `docs/storage-and-data.md`.
  - Implementar todas as entidades duráveis, DAOs e repositório unificado com `Flow`.
  - Verificar: testes Room in-memory de CRUD, migração e preservação após limpeza de cache.
- [x] **T1.9 — Banco `cache.db` (Room + FTS5)**
  - *Ref webOS:* `src/services/idb-cache.ts`, `idb-schema.ts`, `workers/search-index.ts`.
  - Implementar tabelas descartáveis + tabelas virtuais `FTS4/FTS5` (canais, VOD, séries) + transações em lote (1.000 itens).
  - Verificar: teste de ingestão streaming + busca FTS com acentos dobrados (`foldSearchText`) e filtro `is_arabic = 0`.
- [x] **T1.10 — `:core:network` (`XtreamClient`, `PlaylistLoader`, `EpgLoader`)**
  - *Ref webOS:* `src/services/xtream-client.ts`, `xtream-catalog.ts`, `xtream-catalog-stream.ts`, `xtream-archive.ts`, `playlist-service.ts`, `epg-service.ts`.
  - Preservar política de 1 request por catálogo completo, sem fallback por categoria e cooldown de 1 h em recusa.
  - Verificar: testes com `MockWebServer` (OkHttp).
- [x] **T1.11 — Gate da Fase 1**
  - Rodar toda a suíte `:core:*:test` e confirmar cobertura de paridade com os testes de domínio do webOS.

### Fase 2 — Player Media3 + MVP de TV ao Vivo

- [x] **T2.1 — `IptvPlayerEngine` base sobre Media3**
  - *Ref webOS:* `src/components/player.ts`, `player-pipeline.ts`, `services/drm-config.ts`.
  - `ExoPlayer` + `OkHttpDataSource` (headers HTTP por canal + cookies) + HLS/DASH/TS/MP4/MKV + DRM (Widevine, PlayReady, ClearKey) + extensão FFmpeg áudio.
  - Verificar: testes unitários de mapeamento `StreamRequest` → `MediaItem` + reprodução de streams sintéticos/testes no emulador.
- [x] **T2.2 — `TrackManager`, `AspectRatio`, `PlaybackSpeed`, `Resync` e `StreamInfo`**
  - *Ref webOS:* `src/components/player-tracks.ts`, `utils/audio-tracks.ts`, `subtitle-tracks.ts`, `stream-info.ts`, `services/aspect-ratio.ts`, `playback-rate.ts`.
  - Persistir preferências de áudio, legenda e aspect ratio por canal/VOD.
  - Verificar: testes unitários de seleção/matching de faixas e leitura de `AnalyticsListener`.
- [x] **T2.3 — Watchdogs de Startup/Stall e Recovery automático**
  - *Ref webOS:* `src/utils/startup-watchdog.ts`, `stall-watchdog.ts`.
  - Startup timeout 15 s, stall ~10 s frozen, reconnect configurável (`DEFAULT_LIVE_RECONNECT_ATTEMPTS = 3`) e avanço automático para o próximo canal no escopo ativo.
  - Verificar: testes com `TestScope` / virtual time (Coroutines Test).
- [x] **T2.4 — `SharedPlayerSession` (hand-off contínuo Live Preview ↔ Tela Cheia)**
  - *Ref webOS:* `src/components/live-preview.ts`, `player-live-preview.test.ts`.
  - Troca de `SurfaceView` sem recriar `ExoPlayer` nem rebufferizar.
- [x] **T2.5 — `:feature:navigation` (`TabBar` lateral oculto + `AccountSwitcher`)**
  - *Ref webOS:* `src/components/tab-bar.ts`, `account-switcher.ts`.
  - Abertura pela borda esquerda ou `BACK` na raiz, reordenação de abas, modo M3U-only vs Xtream, troca de conta, relock parental e double-back exit.
  - Verificar: teste UI D-pad de abertura, troca de seção e saída.
- [x] **T2.6 — `:feature:live` (Grupos, Lista virtualizada, Favoritos, Recently Watched)**
  - *Ref webOS:* `src/components/channel-list.ts`, `services/recently-watched.ts`.
  - Abas de playlist (quando múltiplas), grupos com `GroupIcon`, programa atual + barra de progresso, filtro `Hide Arabic`, long-press OK para menu de contexto (Favoritar/Ocultar/Editar).
- [x] **T2.7 — `LivePreview` na tela Live**
  - *Ref webOS:* `src/components/live-preview.ts`.
  - Vídeo ao lado da lista, próximos 4 programas, controles rápidos e transição contínua para tela cheia.
- [x] **T2.8 — `:feature:player`: `PlayerScreen`, Modo Rádio e `PlayerOsd`**
  - *Ref webOS:* `src/components/player-osd.ts`, `player-presentation.ts`.
  - Design sem painel da `layout-2`, título/programa, barra de progresso, stream info, botões focáveis na OSD (`Skip intro`, `Resync`, `Settings`), auto-hide configurável e tela de rádio.
- [x] **T2.9 — `ChannelSidebar`, `PlayerMenu` e `NumberEntry`**
  - *Ref webOS:* `src/components/sidebar.ts`, `player-menu.ts`, `number-entry.ts`.
  - Sidebar sobre o vídeo por grupo; menu com áudio, legendas, aspect ratio, velocidade, skip intro, guia, favorito e configurações; sintonização direta por dígitos `0–9` com timeout configurável.
- [x] **T2.10 — Auto-play no boot e Ciclo de Canais (`global` vs `active`)**
  - *Ref webOS:* `src/app.ts`, `src/types.ts` (`ChannelScope`, `ChannelCycleMode`).
  - Retomar último canal (`exact → stream → key → index`) e respeitar escopo ao usar `CH+/-` ou `Up/Down`.
- [x] **T2.11 — Gate da Fase 2**
  - Todos os testes unitários e `:app:assembleDebug` passaram (`app-debug.apk` gerado); smoke interativo em TV/emulador pronto via `android-tv/scripts/atv.sh install`.

### Fase 3 — EPG, Catch-up, Live DVR e Lembretes

- [x] **T3.1 — `:feature:epg` (Grade de 3 painéis + Fuso & Correção de Tempo)**
  - *Ref webOS:* `src/components/epg-grid.ts`.
  - Janela automática de dias, `TzMode` (`device`/`feed`), offset por fonte em passos de 15 min, navegação fluida D-pad, `CH+/-` salta 10 itens, atalho "Hoje" (Green / botão no topo).
- [x] **T3.2 — Busca no EPG**
  - *Ref webOS:* `src/components/epg-grid.ts` (busca por Yellow / botão "Buscar").
  - Busca rápida via FTS/índice de canais/programas no guia.
- [x] **T3.3 — Catch-up completo + `CatchupResumePrompt`**
  - *Ref webOS:* `src/components/catchup-resume-prompt.ts`, `utils/catchup-url.ts`, `services/xtream-archive.ts`.
  - Indicador de replay no EPG, prompt Retomar/Recomeçar, checkpoint a cada 30 s (`RESUME_MIN_SECS = 15`, `FINISH_PAD = 30`) e exibição de progresso.
- [x] **T3.4 — Live DVR + Seek Acelerado**
  - *Ref webOS:* `src/utils/dvr.ts`, `seek-scrub.ts`.
  - Pausar/voltar/ir ao vivo (`DVR_MIN_WINDOW = 10`, `DVR_LIVE_EDGE = 10`, `DVR_GO_LIVE_PAD = 3`, `DVR_OLDEST_PAD = 3`) + aceleração de seek progressiva com commit atrasado (`800 ms`).
- [x] **T3.5 — `SeekPreview` (miniaturas na barra de seek)**
  - *Ref webOS:* `src/services/seek-preview.ts`, `docs/seek-preview.md`.
  - Suporte a OTT Navigator `seek_preview`, Flussonic e Nimble com snap de 10 s e Coil.
- [x] **T3.6 — `:feature:reminders` (`AlarmManager`, `ReminderPrompt`, `ReminderManager`)**
  - *Ref webOS:* `src/services/reminder-service.ts`, `components/reminder-prompt.ts`, `reminder-manager.ts`.
  - Agendamento exato + fallback gracioso, prompt in-app, notificação com deep-link quando o app estiver fechado e gerenciador agrupado por data.
- [x] **T3.7 — Gate da Fase 3**
  - Compilação, testes unitários de domínio/Room e integração no `AppViewModel`/`MainActivity` verdes.

### Fase 4 — Catálogo Xtream (Home, Movies, Series), TMDB e Busca Global

- [x] **T4.1 — Preload em background dos catálogos completos + indexação FTS**
  - *Ref webOS:* `src/services/xtream-catalog.ts`, `README.md` (seção *Search on low-memory TVs*).
  - Inicia 10 s pós-boot, sequencial (VOD → Series), 1 request streaming por catálogo direto no SQLite, respeita refresh interval e cooldown de 1 h.
- [x] **T4.2 — `:feature:home`**
  - *Ref webOS:* `src/components/home.ts`, `utils/hero-transition.ts`.
  - Abas Movies / Series sobre hero com backdrop, Continue Watching, trilhos lazy por categoria terminando em "See all" e botão de busca.
- [x] **T4.3 — `:feature:catalog` — Navegação, Ordenação, Filtros e Marks**
  - *Ref webOS:* `src/components/movies.ts`, `series.ts`, `catalog-view.ts`, `catalog-column.ts`.
  - Rails + grid de categoria, ordenação (nome, data, nota, ano, asc/desc), reparo de acentos em gêneros (`LostAccents.repairGenres`), busca local na categoria, `Watchlist`, `Continue Watching`, marcação de assistido/oculto e filtro `Show: Hidden`.
- [x] **T4.4 — Telas de Detalhe (Movie & Series) + Versões Colapsadas**
  - *Ref webOS:* `src/components/movies.ts`, `series.ts`, `utils/movie-versions.ts`, `services/mp4-check.ts`.
  - Metadados, backdrop, seletor de cópias/versões de filme, lista de temporadas/episódios e limpar progresso salvo.
- [x] **T4.5 — Integração TMDB (`More like this` + `CastOverlay`)**
  - *Ref webOS:* `src/services/tmdb.ts`, `components/cast-overlay.ts`.
  - Resolução de TMDB ID (por `tmdbId`, `imdbId` ou título+ano), sinopse localizada, recomendações pontuadas cruzadas com o catálogo da conta e overlay de elenco em grade 6 colunas com fotos `w185` (fallback avatar).
- [x] **T4.6 — Filas Automáticas VOD (`Up Next`) + `Skip Intro`**
  - *Ref webOS:* `src/components/player.ts`, `player-osd.ts`, `player-menu.ts`, `services/skip-intro.ts`.
  - Cartão `Up Next` (contagem de 10 s), fila automática de episódios (`VodQueueBuilder`), remoção da Watchlist ao concluir filme, e `Skip Intro` configurável por série (`15s..120s`, padrão `90s`).
- [x] **T4.7 — `:feature:search` (Global + Live + Histórico)**
  - *Ref webOS:* `src/components/search.ts`, `search-history-dropdown.ts`, `search-cache-source.ts`.
  - Menu/Home busca Movies (com colapso de cópias) e Series; Live busca canais; resultados instantâneos via FTS; histórico de 10 buscas.
- [x] **T4.8 — `Hide Arabic titles` end-to-end**
  - *Ref webOS:* `src/utils/arabic-script.ts`, `README.md`.
  - Filtragem instantânea em Live, Movies, Series, Search e categorias sem disparar downloads.
- [x] **T4.9 — Gate da Fase 4**
  - Todos os 17 módulos compilam sem warnings, testes unitários + `:app:assembleDebug` verdes.

### Fase 5 — Legendas Avançadas, Parental, Customização, Settings e LAN Setup

- [x] **T5.1 — Busca Online de Legendas (`SubDL`, `OpenSubtitles`, `Assrt`)**
  - *Ref webOS:* `src/services/subtitle-search/*`, `components/subtitle-search-overlay.ts`.
  - Limpeza de título (`SubtitleSearchDomain`), busca paralela com timeout 8 s por provedor (`OnlineSubtitleClient`), filtro `onlyPreferredLanguage`, campo de busca manual (`SubtitleSearchOverlay`), descompressão `.zip`, persistência da escolha (`PickedOnlineSub`).
- [x] **T5.2 — `SubtitleOffsetOverlay` (±60 s, passo 0,25 s) e Sidecars VOD**
  - *Ref webOS:* `src/components/subtitle-offset-overlay.ts`, `services/vod-subtitles.ts`.
  - Ajuste ao vivo sem recarregar vídeo (`SharedPlayerSession.setSubtitleOffsetSecs` + `SubtitleOffsetOverlay`); persistência do offset por item/canal no Room.
- [x] **T5.3 — Renderização ASS/SSA fiel (`SubtitleCueRenderer` + Canvas/Compose estilizado)**
  - *Ref webOS:* `src/services/ass-subtitles.ts`, `docs/vod-subtitles.md`.
  - `AssDocumentParser` (`[Script Info]`, `[V4+ Styles]`/`[V4 Styles]`, tags `\an1..9`, `\pos(x,y)`, `\c`/`\1c`/`\3c`, `\alpha`, `\fs`, `\b`/`\i`/`\u`/`\s`, filtro de `\p1..`) + `StyledAssSubtitleOverlay` sincronizado a `position + subtitleOffsetMs` a cada 50 ms atrás da interface `SubtitleCueRenderer` (zero vazamento nativo, plugável para `libass` futuro).
- [x] **T5.4 — `:feature:parental` (`ParentalControls` + `ParentalPinPrompt`)**
  - *Ref webOS:* `src/services/parental-control.ts`, `parental-pin.ts`, `components/parental-controls.ts`, `parental-pin-prompt.ts`.
  - PIN SHA-256 + salt (`ParentalPinCrypto`), throttle persistente (30 s até 15 min), bloqueio de grupos/categorias/itens, sugestão de grupos adultos, `approvedSources` com re-lock ao mudar fonte, modos `show-locked`/`hide-locked`, durações `once`/`5-minutes`/`15-minutes`/`until-backgrounded` (`ProcessLifecycleOwner`).
- [x] **T5.5 — `ChannelListEditor` + `LiveCategoryPicker` + `ChannelHealthService`**
  - *Ref webOS:* `src/components/channel-list-editor.ts`, `live-category-picker.ts`, `services/channel-health.ts`.
  - Reordenar, renomear, ocultar, reagrupar, criar grupos customizados, mapear EPG manual e offset delta ±15 min por canal; picker de categorias live (`include`/`exclude` + detecção de novas categorias); health check paralelo (concorrência 4, 8 s timeout, 64 KB probe, profundidade HLS ≤ 3, atualização passiva na reprodução).
- [x] **T5.6 — `:feature:settings` (todas as 15 seções)**
  - *Ref webOS:* `src/components/settings.ts`, `README.md` (seção *Settings*).
  - Idioma, Device Setup (QR), Controle Parental, Contas Xtream (teste de credenciais/conexões/expiração, TS/HLS/Auto, `Program Guide` toggle e Live Categories), Playlists M3U, Upload Playlists, Canais (`Hide Arabic`, `Show hidden`, Editor, Health), Fontes XMLTV manuais, Fuso e correção EPG, Lembretes, Aparência (15 temas com live preview, Overlay, Text Size), Reprodução (auto-play, live preview, ciclo de canais), Legendas Online (`onlyPreferredLanguage` + chaves), Avançado (timeouts, reconnect, refresh intervals, AnimationMode, Auto Frame Rate, Watch Next, TMDB API key, ordem das abas, mostrar aba Guia), Gerenciamento de Dados (Refresh All, limpar caches/histórico/Continue Watching, factory reset).
- [x] **T5.7 — Agendamento em background (`WorkManager`)**
  - `CatalogRefreshWorker` (`@HiltWorker`) + `CatalogRefreshScheduler` com restrição `NetworkType.CONNECTED`, respeito aos intervalos de refresh, cooldown de 1 h em recusa e preservação segura de cache.
- [x] **T5.8 — `:core:lan-server` (Ktor CIO + QR Code + `setup-page.html`)**
  - *Ref webOS:* `bundled-service/src/lan/*`, `setup/*`, `upload/*`, `docs/lan-service.md`.
  - Servidor Ktor CIO embarcado (`LanSetupServer`) servindo `setup-page.html`, pareamento 4 dígitos com rate-limit (5 erros → 60 s HTTP 429), QR Code ZXing (`DeviceSetupQrModal`), sincronização em tempo real de `setup-actions` e upload/remoção de `.m3u` locais (testado com servidor real em `LanSetupServerTest`).
- [x] **T5.9 — Gate da Fase 5**
  - Todos os testes unitários e de integração (`Phase5DomainTest`, `NetworkClientTest`, `LanSetupServerTest`, `SubtitleAndMpdParserTest`, `IptvDataRepositoryTest`) + integração completa em `AppViewModel`/`MainActivity` verdes.

### Fase 6 — Otimização Low-RAM, Polimento e Release

- [x] **T6.1 — Profiling & Otimizações Low-RAM (1–2 GB)**
  - Coil `allowRgb565(true)` + `Bitmap.Config.RGB_565` + 15% heap cap + 64 MB disk cache + `Size(w, h)` explícito em todos os cards/backdrops; consultas SQL paginadas/limitadas por categoria (eliminando 185k itens em RAM); `LeakCanary` habilitado no build debug; comando `profile` (cold start `am start -W`, PSS `meminfo`, jank `gfxinfo`) adicionado a `android-tv/scripts/atv.sh`. *(Medição física em TV box 1–2 GB pronta para execução via `atv.sh profile` quando conectado via ADB.)*
- [x] **T6.2 — Estabilidade Compose + Baseline Profiles + R8**
  - `app/compose-stability.conf` auditado via `-PcomposeMetrics=true` (`AppShellState`, `MovieDetailUiState`, `SeriesDetailUiState`, `ParentalPromptState`, `LiveCategoryPickerState` 100% estáveis); `app/src/main/baseline-prof.txt` + `androidx.profileinstaller` compilados no APK/AAB; `minifyEnabled = true` + `shrinkResources = true` + `proguard-rules.pro` validados com `:app:assembleRelease` e `:app:lintVitalRelease`.
- [x] **T6.3 — Auto Frame Rate + `MediaSession` (HDMI-CEC)**
  - `SharedPlayerSession` com `C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_*` + `MediaSession` Media3 para comandos HDMI-CEC/mídia + correspondência automática de `Display.Mode` (`preferredDisplayModeId`) em Android 11+ (`API 30+`) quando `AutoFrameRateMode.ALWAYS`.
- [x] **T6.4 — Integração opcional Android TV `Watch Next` (`TvProvider`)**
  - `WatchNextPublisher` publica `Continue Watching` em `TvContractCompat.WatchNextPrograms` com deep-link `iptvtv://resume/{accountId}/{kind}/{itemId}` (deduplicado, toggle em Settings, fallback silencioso fora de Android TV).
- [x] **T6.5 — Suíte de Testes UI D-pad (invariantes de foco)**
  - `DpadFocusInvariantsTest` (Compose UI Test + Robolectric em viewport TV `w960dp-h540dp-land-television-xhdpi`) cobrindo trap de foco em modais (`TvModalContainer` + `.focusGroup()`), `HiddenSideDrawer`, `ParentalPinPromptModal` 100% via D-pad + lockout, `SubtitleOffsetOverlay` ±0,25 s, navegação sem teclas coloridas no `EpgScreen` e round-trip de URI `Watch Next`.
- [x] **T6.6 — Release Signing & Empacotamento (APK universal + splits por ABI + AAB)**
  - Assinatura via variáveis de ambiente (`IPTV_KEYSTORE_PATH`, `IPTV_KEYSTORE_PASSWORD`, `IPTV_KEY_ALIAS`, `IPTV_KEY_PASSWORD`) com fallback debug; `:app:assembleRelease -PsplitAbis=true` gera `app-armeabi-v7a-release.apk` (6,2 MB), `app-arm64-v8a-release.apk` (6,2 MB), `app-universal-release.apk` (6,3 MB); `:app:bundleRelease` gera `app-release.aab`; CI `.github/workflows/android-tv.yml` atualizado.
- [x] **T6.7 — Gate Final da Fase 6**
  - Todos os 20 módulos compilam e passam em todos os testes unitários + UI D-pad + `:app:lintVitalRelease` + `:app:assembleDebug` + `:app:assembleRelease -PsplitAbis=true` + `:app:bundleRelease`; webOS (`src/`, `css/`, `bundled-service/`, `e2e/`) 100% intacto. *(Soak de 30 min em dispositivo físico pendente apenas de conexão ADB a uma TV box.)*

### Fase 7 — Paridade visual 1:1 com o webOS atual

**Objetivo:** o APK tem de ser o mesmo aplicativo do webOS, não um parecido. Cada tela do Android é refeita até bater com a captura do webOS atual (mesma estrutura, medidas, cores, textos, foco e fluxo de controle remoto). Nada de layout "inspirado".

**Referências (fonte da verdade visual):** `android-tv/design-screenshots/webos/`, em 1920×1080, do webOS atual (`npm run preview`) com uma conta Xtream real, tema `neon-night` e pt-BR, como na TV. Os arquivos `user-*.png` são as capturas feitas pelo usuário do app rodando, recortadas na área do app. A pasta antiga `screenshots/` e as imagens sintéticas anteriores estão obsoletas: não usar.

- Recapturar: `IPTV_REF_STORAGE=<json fora do repo> node android-tv/scripts/capture-webos-ref.mjs [passo...]` (passos: `home menu movies movie-detail series search live guide settings`; `IPTV_REF_MOVIE` escolhe o filme do detalhe). O JSON tem as entradas `iptv_*` do localStorage de um preview funcionando (lista e chave TMDB): **nunca versionar**, nem credenciais em código, testes ou docs.
- Comparar no emulador com a **mesma conta**: `adb exec-out screencap -p > atv.png` e abrir lado a lado com a referência.

**Regra de medidas:** o webOS desenha num canvas de 1920 px de largura; no Android TV (960 dp de largura) **1 px do CSS = 0,5 dp**. Use as unidades `wdp`/`wsp` do design system (Seção 5.4), que fazem essa conversão, e copie os valores direto do CSS (`css/catalog-view.css`, `css/player.css`, `css/tab-bar.css`, `css/channel-list.css`, `css/epg.css`, `css/settings.css`). Cores pelos tokens do tema (`--bg-*`, `--text-*`, `--accent`, `--catalog-surface|control|focus`), textos pelas chaves do `:core:i18n` (nunca string fixa em inglês).

| # | Tela | Referência webOS | Android hoje (2026-12-09, emulador, lista real) | Diferenças a corrigir |
| --- | --- | --- | --- | --- |
| 1 | Carregar lista Xtream real | — | OOM no `get.php` (VOD+séries inteiros em memória) | **Corrigido**: só entradas ao vivo, filtradas no parser em streaming |
| 2 | Detalhe do filme ✅ | [07](design-screenshots/webos/07-movie-detail.png), [08](design-screenshots/webos/08-movie-detail-versions.png), [09](design-screenshots/webos/09-movie-detail-related.png), [user-01](design-screenshots/webos/user-01-movie-detail.png) | Fechava ao abrir (chave duplicada na `LazyRow` de versões); pôster à esquerda, botões em inglês, sem linha Versões/Elenco | Backdrop 900 px com scrims; título 56/700; meta `ano · N min · gênero · nota`; sinopse 26/1.5 (6 linhas); `Direção`; ações (Assistir preenchido + 3 transparentes com ícone); faixa **Versões** (abas com sublinhado) + **Elenco** (5 avatares sobrepostos, 2 nomes, `+N`, chevron); "Títulos semelhantes" com pôsteres 220×330. Trocar de versão troca o filme da página |
| 3 | Modal de Elenco ✅ | [10](design-screenshots/webos/10-cast-overlay.png), [user-02](design-screenshots/webos/user-02-cast-overlay.png) | Grade genérica "Title — Cast" | Diálogo 1480×≤880, `Elenco` 36/700 + título 24; cartões 208×260 r12, 6 por linha, nome 20/600, papel 18; inicial no lugar da foto ausente |
| 4 | Início (Home) ✅ | [01](design-screenshots/webos/01-home-top.png), [02](design-screenshots/webos/02-home-scrolled.png) | Abre em "Ao vivo"; abas em pílula; cartões com nome dentro; sem hero | Abrir em **Início** quando há conta Xtream; hero com backdrop do item focado e título 64/800; abas de texto `Filmes`/`Séries` com sublinhado e lupa; trilhos a 45% da altura, título 30/600 + contagem; pôster 220×330 r12, nome 22 abaixo, gap 20 |
| 5 | Menu lateral ✅ | [03](design-screenshots/webos/03-tab-bar.png) | Cartão de conta no topo, itens em caixas | Título do app em destaque, itens Buscar/Início/Filmes/Séries/Ao vivo/Guia/Configurações com ícones de traço, avatar da conta no rodapé, pontos de status |
| 6 | Filmes / Séries (navegar) ✅ | [05](design-screenshots/webos/05-movies-browse.png), [06](design-screenshots/webos/06-movies-rail-focus.png), [11](design-screenshots/webos/11-series-browse.png) | — | Coluna de categorias à esquerda (`Destaques` + categorias com contagem), hero, filtro e busca no topo direito |
| 7 | Detalhe da série ✅ | [12](design-screenshots/webos/12-series-detail.png), [12b](design-screenshots/webos/12b-series-episodes.png) | — | Abas de temporada, `Marcar temporada como assistida`, lista de episódios com círculo de assistido |
| 8 | Busca | [14](design-screenshots/webos/14-search-results.png), [15](design-screenshots/webos/15-search-empty.png) | — | Campo no topo sobre a seção, "Pesquisas recentes" + limpar histórico |
| 9 | Player VOD (OSD + menu) | [16](design-screenshots/webos/16-player-vod-osd.png), [17](design-screenshots/webos/17-player-vod-menu.png), [user-03](design-screenshots/webos/user-03-player-vod-osd.png) | — | Título no topo esquerdo; selos `SD`/`24fps`/`H.264` + ícone de ajustes no topo direito; pausa central; barra fina com tempos; menu lateral direito |
| 10 | Ao vivo (lista) | [18](design-screenshots/webos/18-live-channels.png) | 3 painéis com prévia e cartões grandes | Coluna de grupos estreita com contagem, lista de canais em linhas (número, logo, nome), sem prévia quando `live_preview` está desligado |
| 11 | Player ao vivo (OSD, lista, menu) | [21](design-screenshots/webos/21-player-live-osd.png), [22](design-screenshots/webos/22-player-live-sidebar.png), [23](design-screenshots/webos/23-player-live-menu.png), [user-04](design-screenshots/webos/user-04-player-live-osd.png) | Botões grandes de pausa/recarregar/ajustes no rodapé | Número + logo + nome + selo de resolução no rodapé esquerdo; lista lateral com busca; menu lateral direito |
| 12 | Guia (EPG) | [24](design-screenshots/webos/24-epg-guide.png) | — | Seletor de grupo + busca, dias em chips, legenda Exibido/Em breve/Lembrete |
| 13 | Configurações | [25](design-screenshots/webos/25-settings.png) | Painel de cartões, temas "Midnight/Ember…" em chips, senha visível | Menu de seções (Geral, Fontes, Guia, Aparência, Reprodução, Legendas online, Avançado, Gerenciamento de dados) + Salvar/Cancelar; formulário Xtream em linha; senha mascarada |

Tarefas (ordem de execução):

- [x] **T7.1 — Referências reais** — capturas do webOS com conta real em `design-screenshots/webos/` + script `capture-webos-ref.mjs` sem dados embutidos.
- [x] **T7.2 — Lista Xtream real carrega** — filtro só-ao-vivo no `M3uParser` (`keepUrl`) + `XtreamUrlBuilder.isLiveStreamUrl`, com testes.
- [x] **T7.3 — Detalhe não fecha mais** — `MovieVersions.versionsOf` (porte de `movieVersions()`), com teste.
- [x] **T7.4 — Base do design system** — `WebCanvas.kt` (`wdp`/`wsp`, tokens `catalogSurface|Control|Focus`, `NearestBringIntoViewSpec`), `WebIcons` (paths SVG de `src/components/icons.ts`), `WebComponents` (`WebFocusBox`, `WebDetailButton`, `WebTabButton`, `WebPosterTile`, `webFocusRing` = `[data-focusable].focused`). No `IptvTheme`: texto sem `letterSpacing` e sem `lineHeight` fixo do Material, rolagem "nearest" em vez do pivô padrão do Compose para TV.
- [x] **T7.5 — Detalhe do filme** (tela 2) — `MovieDetailScreen.kt`; trocar de versão chama `AppViewModel.switchMovieVersion`. Comparado lado a lado com o webOS no mesmo filme: [android/07](design-screenshots/android/07-movie-detail.png).
- [x] **T7.6 — Modal de Elenco** (tela 3) — `CastOverlay` em `MovieDetailScreen.kt`: [android/10](design-screenshots/android/10-cast-overlay.png).
- [x] **T7.7 — Início + abrir em Início** (tela 4) — `HomeScreen.kt` reescrita; `StartSection.coldStartsOnHome` (com teste); padrões `autoPlay`/`livePreview`/`showGuideTab` = desligados como no webOS: [android/01](design-screenshots/android/01-home-top.png), [android/02](design-screenshots/android/02-home-scrolled.png). Falta: transição em fade do hero (`catalog-hero-prev`) e a contagem do trilho após `collapseMovieVersions` (webOS 1742, Android 1857).
- [x] **T7.8 — Menu lateral** (tela 5) — `HiddenSideDrawer.kt` reescrito a partir de `tab-bar.ts`/`tab-bar.css`: painel de 400 px sobre o scrim, ícones de traço, seção ativa em accent, pontos vermelho (Guia) e verde (Buscar), avatar da conta no rodapé com a cor de `avatarColor()` e o menu de contas ao lado. Up/Down troca a seção ao vivo (`AppViewModel.focusSection`), Right/OK devolvem as teclas. O título é o rótulo do APK ("IPTV Player") no lugar de "webOS IPTV Player": [android/03](design-screenshots/android/03-tab-bar.png).
- [x] **T7.9 — Filmes/Séries navegar** (tela 6) — `CatalogBrowse.kt` (porte de `catalog-view.ts` + `catalog-column.ts`): coluna de 440 px com Destaques, Continuar assistindo, Minha lista e categorias com contagem; foco que repousa 350 ms numa entrada mostra o conteúdo e as teclas ficam na coluna; Right/OK entram; Left na borda do conteúdo volta à coluna, Left na coluna abre o menu; Back na grade volta a Destaques. Ao receber as teclas (aberta ou devolvida pelo menu), a tela foca o primeiro título, o mesmo vale para o Início: [android/05](design-screenshots/android/05-movies-browse.png), [android/11](design-screenshots/android/11-series-browse.png).
- [x] **T7.10 — Detalhe da série** (tela 7) — `SeriesDetailScreen.kt` (porte de `Series.renderDetail()`): Continuar `S1 E3` (`resumeEpisodeCode`), marcar série/temporada como assistida (`AppViewModel.setEpisodesWatched`), remover de Continuar assistindo, abas de temporada e episódios com o círculo de assistido: [android/12](design-screenshots/android/12-series-detail.png), [android/12b](design-screenshots/android/12b-series-episodes.png). Também: texto com `line-height: 1.4` herdado do `body` do webOS e a margem de 12 px sob o título dos trilhos.
- [x] **T7.11 — Busca** (tela 8) — `SearchScreen.kt` (porte de `tab-bar.ts` + `search.ts`): a caixa abre sobre a seção de origem (`AppShellState.searchBaseSection`), que fica desenhada por baixo; vazia, mostra "Pesquisas recentes" + limpar histórico sobre o scrim; com texto, os trilhos Filmes/Séries (ou a lista de canais na busca do Ao vivo). Back fecha e devolve a seção (`AppViewModel.closeSearch`). Caixa sem borda de foco, abrindo em largura (260 ms) e painel em fade (150 ms). O painel de recentes fica sob a caixa com a mesma largura e as bordas alinhadas (`search-history-dropdown.ts`); **desvio pedido pelo usuário:** sem o título "Pesquisas recentes" e com o botão só "Limpar" + lixeira: [android/14](design-screenshots/android/14-search-results.png), [android/15](design-screenshots/android/15-search-empty.png).
- [x] **T7.12 — Player VOD** (tela 9) — `PlayerScreen.kt` reescrito com o roteamento de `App.handleAction`/`player.ts` (a raiz tem as teclas e desenha o foco de cada superfície pelo índice, como os escopos do webOS); `PlayerOsd.kt` (título/episódio no topo, selos `.si-pill`, Pular abertura com ponto verde, ajustes com ponto amarelo, pausa central de 104 px, barra fina com bolha de busca, ressincronizar), `PlayerMenu.kt` (`.player-menu` com páginas Áudio/Legendas/Proporção/Velocidade/Pular abertura e o `margin:-20px; padding:20px` da lista) e `PlayerMenuModel.kt` (puro, com teste). Up mostra o OSD e depois foca ajustes; Left/Right buscam com aceleração; OK confirma a busca ou pausa: [android/16](design-screenshots/android/16-player-vod-osd.png), [android/17](design-screenshots/android/17-player-vod-menu.png).
- [ ] **T7.13 — Ao vivo** (tela 10).
- [-] **T7.14 — Player ao vivo** (tela 11) — OSD (número, logo, nome, selos, AGORA/TIMESHIFT, horário, restante, barra de DVR com AO VIVO, A SEGUIR), lista lateral `PlayerSidebar.kt` (título do grupo com chevron, busca, linhas de 84 px com número/logo/programa atual, painel Grupos no Left) e menu (Guia/Favoritos/Configurações): [android/21](design-screenshots/android/21-player-live-osd.png), [android/22](design-screenshots/android/22-player-live-sidebar.png), [android/23](design-screenshots/android/23-player-live-menu.png). Falta: ícones dos grupos, abas de fontes, Assistidos recentemente/replay e ponto de saúde na lista, e o painel `frosted`.
- [ ] **T7.15 — Guia** (tela 12).
- [ ] **T7.16 — Configurações** (tela 13).
- [x] **T7.18 — Back fechava o app** (no player, no detalhe e no modal de Elenco) — o `BackHandler` ficava desligado com subtela aberta e o key-down de Back não consumido ia para a plataforma, que encerrava a Activity. Agora o app sempre fica com o Back (`SystemBack.kt`, com teste); a saída é só o duplo Back no menu. Conferido no emulador: Elenco → detalhe → Início → menu, e player → lista de canais.
- [ ] **T7.19 — Detalhe parado no primeiro pré-carregamento do catálogo** — com o catálogo de 185 mil itens ainda gravando, info/versões/elenco ficaram mais de 1 min sem chegar; depois do pré-carregamento carregam em menos de 1 s. Medir (consulta, OkHttp `maxRequestsPerHost` = 5 com o pré-carregamento no mesmo host) e corrigir.
- [ ] **T7.20 — "Títulos semelhantes" diferentes do webOS** — mesmo filme, outra seleção; portar a escolha de `movies.ts`/`related-titles.ts` 1:1.
- [x] **T7.21 — Busca sem resultados com a lista real** — não era falta de resultado: o `JOIN` com a tabela FTS fazia o SQLite refazer o `MATCH` para cada um dos 57 mil filmes (31 s para "ba"), e cada tecla prendia uma thread do Room. As três buscas (`CatalogSearchSql`) usam `rowId IN (SELECT docid … MATCH …)` (9 ms), com teste do plano em `IptvDataRepositoryTest`.
- [x] **T7.22 — Home: abas ↔ trilhos** — com a nova Home, o foco começa no primeiro pôster e Up/Down vai e volta entre abas e trilhos (conferido no emulador).
- [x] **T7.23 — Fonte** — decidido com o usuário: Liberation Sans (métricas da Arial, SIL OFL 1.1, `core/designsystem/LIBERATION-SANS-LICENSE.txt`) como fonte padrão (`WebFontFamily`), para o texto quebrar onde quebra nas referências.
- [ ] **T7.24 — Configurações em inglês fixo e senha visível** (junto com T7.16).
- [ ] **T7.25 — Toasts em inglês fixo** — `AppViewModel.showToast("...")` tem 29 textos fixos (ex.: "Loaded 9356 channels", "Press Back again to exit"); passar para as chaves do `:core:i18n` (o webOS usa `t('app.exitHint')`, etc.).
- [ ] **T7.26 — Painel de filtros do catálogo** — o ícone de filtros já está no lugar, mas o painel (`.catalog-filters`: ordenar, gênero, mostrar ocultos/assistidos, buscar na categoria) ainda não foi portado; a ordenação segue a preferência salva.
- [ ] **T7.27 — Contagens e trilhos sob demanda** — o webOS carrega os trilhos de categoria perto do foco e conta após `collapseMovieVersions`; o Android usa os 15 primeiros trilhos pré-carregados e a contagem bruta do banco.
- [x] **T7.28 — Animações** — `WebMotion.kt` (curvas CSS `ease`/`ease-out`, modo `essential` sem movimento): modais (`TvModalContainer`, inclusive Elenco) com `catalog-fade-in` + `catalog-panel-in`; menu lateral deslizando 220 ms com scrim em fade de 200 ms só no modo `full`; lista de canais e ajustes do player deslizando 250 ms; OSD em fade de 200 ms (**desvio pedido pelo usuário**: o webOS mostra o OSD sem transição).
- [x] **T7.29 — Pular abertura** — como no webOS: o botão do OSD (Left a partir de ajustes) e a tecla Verde abrem a página "Pular abertura" do menu no tempo salvo da série; escolher um tempo salva e pula na hora (até o fim menos 2 s); Verde de novo pula com o tempo focado: [android/16b](design-screenshots/android/16b-player-skip-intro.png). `episodeTitle` passou a guardar só o título do episódio, como o webOS.
- [ ] **T7.17 — Gate**: percorrer as 13 telas no emulador com a lista real, capturas em `design-screenshots/android/` com o mesmo nome da referência, e revisar lado a lado.

---

## 7. Estratégia de Testes e Paridade com o webOS

Para cada módulo portado de `src/` para `:core:parsers` e `:core:domain`, portar os testes unitários correspondentes usando **somente identificadores sintéticos** (`http://host/a`, `ch1`, `ch2`, `Track 1`):

| Teste webOS de referência | Teste Kotlin equivalente |
| --- | --- |
| `src/parsers/m3u-parser.test.ts` | `M3uParserTest.kt` |
| `src/parsers/xmltv-parser.test.ts` | `XmltvParserTest.kt` |
| `src/parsers/mpd-manifest.test.ts` | `MpdManifestTest.kt` |
| `src/utils/catchup-url.test.ts` | `CatchupUrlTest.kt` |
| `src/utils/xtream-url.test.ts` | `XtreamUrlTest.kt` |
| `src/utils/movie-versions.test.ts` | `MovieVersionsTest.kt` |
| `src/utils/arabic-script.test.ts` | `ArabicScriptTest.kt` |
| `src/utils/related-titles.test.ts` | `RelatedTitlesTest.kt` |
| `src/utils/catalog-sort.test.ts` | `CatalogSortTest.kt` |
| `src/utils/seek-scrub.test.ts` | `SeekScrubTest.kt` |
| `src/utils/dvr.test.ts` | `DvrTest.kt` |
| `src/services/parental-control.test.ts` | `ParentalControlTest.kt` |
| `src/services/channel-customization.test.ts` | `ChannelCustomizationTest.kt` |
| `src/services/subtitle-search/*.test.ts` | `SubtitleSearchTest.kt` |

### Comandos ADB de diagnóstico (base do `android-tv/scripts/atv.sh`)

```bash
adb connect <tv-ip>:5555                                 # Conectar via rede
adb logcat -s IptvApp:V ExoPlayerImpl:W                  # Logs filtrados
adb shell dumpsys meminfo com.lennylxx.iptv.tv           # Memória PSS / heap / native
adb shell dumpsys gfxinfo com.lennylxx.iptv.tv framestats # Auditoria de 60 fps / jank
adb shell input keyevent KEYCODE_DPAD_DOWN               # Simular controle remoto
adb exec-out screencap -p > screen.png                   # Captura de tela
```

---

## 8. Riscos Técnicos e Mitigações

| Risco | Impacto | Mitigação |
| --- | --- | --- |
| **Legendas ASS/SSA em Media3** | Alto em séries/animes | Parser/fallback inicial + módulo `libass` JNI atrás da interface `SubtitleRenderer` na Fase 5. |
| **Streams IPTV fora do padrão** (MPEG-TS sem áudio decodificável em HW, redirects 302 descartando headers) | Alto | Extensão FFmpeg áudio no Media3, `OkHttp` com controle de headers em redirect e watchdogs configuráveis. |
| **Foco D-pad perdido em listas virtuais** (EPG / 10k canais) | Alto | Chaves estáveis (`key = { item.id }`), `focusRestorer`, `FocusRequester` memoizado e testes UI de foco. |
| **OOM por pôsteres** em TV boxes de 1 GB RAM | Médio-Alto | Cache memória Coil limitado a 15–20% do heap + `Size(w, h)` exato nos cards. |
| **Controles sem teclas coloridas/números** | Médio | Toda ação colorida acessível via UI focável e **long-press OK** (menu de contexto). |
| **HTTP cleartext bloqueado no Android 9+** | Médio | `network_security_config.xml` com `cleartextTrafficPermitted="true"`. |
| **Divergência entre webOS e Android TV** | Médio | Mesma pasta no repo, script `sync-i18n.mjs`, matriz de referência por tarefa e testes espelhados. |

---

## 9. Decisões Fixadas na Implementação

- [x] **Application ID:** `com.lennylxx.iptv.tv` (definido em `android-tv/app/build.gradle.kts`).
- [x] **Ambiente local & toolchain:** Gradle `9.6.0` + AGP `9.5.3` (built-in Kotlin) + Kotlin `2.4.21` + KSP `2.3.15` + Hilt `2.61` + Room `2.8.4` + Media3 `1.8.0` + Compose BOM `2025.12.01`, `compileSdk = 36`, `targetSdk = 36`, `minSdk = 24`, rodando com JBR 25 (`/home/levi/.local/share/JetBrains/Toolbox/apps/android-studio/jbr`) e Android SDK em `/home/levi/Android/Sdk`.
- [x] **Escopo da Fase 5 (ASS/SSA):** implementado `AssDocumentParser` completo (`PlayRes`, `[V4+ Styles]`, tags `\an1..9`, `\pos(x,y)`, `\c`/`\1c`/`\3c`, `\alpha`, `\fs`, `\b`/`\i`/`\u`/`\s`, filtro `\p1..`) + `StyledAssSubtitleOverlay` em Compose atrás da interface `SubtitleCueRenderer` (zero sobrecarga de binários nativos no APK de 6,2 MB; substituição futura por `libass` JNI sem alterar chamadas).

---

## 10. Log de Decisões & Handoff entre Sessões

> Toda IA que trabalhar neste projeto deve acrescentar uma linha abaixo ao encerrar a sessão.

| Data | Sessão / Agente | Tarefas tocadas | Decisões & Estado atual | Próximo passo |
| --- | --- | --- | --- | --- |
| 2026-12-08 | Planejamento inicial | Criação da branch `android-tv` (a partir de `layout-2`) e `android-tv/PLAN.md` | Arquitetura definida (Kotlin + Compose for TV + Media3 + Room/FTS + Ktor CIO), auditoria completa de todos os módulos de `src/` e `bundled-service/` incorporada, checks `T0.1`–`T6.7` criados com protocolo de handoff. Ainda não commitado. | Responder Seção 9 e iniciar `T0.1`. |
| 2026-12-08 | Implementação Fases 0, 1 e 2 | `T0.1`–`T0.7`, `T1.1`–`T1.11`, `T2.1`–`T2.11` | **Fases 0, 1 e 2 concluídas.** 12 módulos Gradle ativos; 11 locales (530 strings + 14 plurals) sincronizados via `sync-i18n.mjs`; 15 temas portados; parsers (M3U, XMLTV+GZIP, MPD, SRT/VTT/ASS, ZIP, JSON stream) + domínio + Room (`user_data.db` + `cache.db` com FTS4) + `XtreamClient`/`PlaylistLoader`/`EpgLoader` + Media3 (`SharedPlayerSession`, headers OkHttp, DRM, tracks, watchdogs) + UI Compose TV (`HiddenSideDrawer`, `LiveScreen`+`LivePreview`, `PlayerScreen`+OSD+Sidebar+Menu+NumberEntry+QuickSettings). Todos os testes unitários e `:app:assembleDebug` (`app-debug.apk`) verdes; `npm run typecheck`, `typecheck:tests`, `lint` e `vitest` do webOS 100% intactos. **Nota técnica para a próxima IA:** rodar Gradle com `JAVA_HOME=/home/levi/.local/share/JetBrains/Toolbox/apps/android-studio/jbr ANDROID_HOME=/home/levi/Android/Sdk`; AGP 9.5.3 usa built-in Kotlin (não aplicar `kotlin.android`). | Criar módulo `:feature:epg` e iniciar `T3.1` (Fase 3: EPG, Catch-up, DVR, Seek Previews e Lembretes). |
| 2026-12-08 | Revisão Fases 0–2 + Implementação Fases 3 e 4 | Revisão + 6 bug fixes (`PlayerScreen`, `XtreamClient`, `M3uParser`, `SharedPlayerSession`, `TvComponents`) + `T3.1`–`T3.7`, `T4.1`–`T4.9` | **Revisão corrigiu 6 bugs reais:** (1) `PlayerScreen` root `Box` sem `.focusable()` perdia eventos de controle ao esconder OSD; (2) `PlayerScreen` interceptava `Back` antes dos sub-painéis do `PlayerMenuOverlay`; (3) `XtreamClient` acumulava todos os lotes VOD/Series em RAM em vez de gravar em streaming no Room; (4) `M3uParser` carregava arquivo inteiro em `lines` e dividia `\|` literal em query sem checar header HTTP conhecido; (5) `SharedPlayerSession` comparava só `url` em vez de `channelExactStreamIdentity` + `ChannelSidebarOverlay` não rolava até o canal ativo; (6) `TvFocusableSurface` retornava `false` em `KeyDown` de OK. **Fases 3 e 4 concluídas (17 módulos Gradle):** `:feature:epg`, `:feature:reminders` (`AlarmManager` + `ReminderAlarmReceiver` + `ReminderManager`), `:feature:home`, `:feature:catalog` (Movies/Series + Details + Versões + TMDB `More like this` + `CastOverlay`), `:feature:search` (FTS + histórico), `SeekPreviewResolver`, `LostAccents`, `RelatedTitles`, `VodQueueBuilder`, `TmdbClient`, seek acelerado + DVR + Up Next + Skip Intro por série. Todos os testes e `:app:assembleDebug` verdes sem warnings. | Iniciar **Fase 5 (`T5.1`)**: Busca online de legendas (SubDL/OpenSubtitles/Assrt), `SubtitleOffsetOverlay`, ASS/SSA, `:feature:parental`, `ChannelListEditor` + `ChannelHealth`, Settings completo e `:core:lan-server` (Ktor CIO + QR). |
| 2026-12-08 | Auditoria Fases 3–4 + Implementação Fases 5 e 6 | Auditoria + 13 bug fixes críticos/altos + `T5.1`–`T5.9` + `T6.1`–`T6.7` | **Auditoria Fases 3–4 corrigiu 13 bugs reais (com testes de regressão):** (1) `XmltvParser`/`MpdManifestParser` usavam StAX `javax.xml.stream` (inexistente no ART Android → reescritos em `SAXParserFactory`); (2) `java.time`/`java.util.Base64` quebravam API 24–25 (substituídos por `GregorianCalendar` UTC + `kotlin.io.encoding.Base64` + `coreLibraryDesugaring`); (3) OOM/freeze em catálogo 185k (`AppViewModel` não coleta mais `SELECT *` em RAM — usa queries SQL paginadas/limitadas); (4) preload limpava cache bom antes do HTTP 200 e tratava `count=0` como fresh; (5) `PlayerScreen` sequestrava Left/Right no OSD e usava `KeyUp` (quebrando aceleração por hold); (6) FTS removia caracteres não-latinos (`[^a-z0-9]` → `[^\p{L}\p{N}]`); (7) `CatchupUrlBuilder` sem Xtream `timeshiftUrl` + `correctionHours` não deslocava `nowSecs` + `Back` no `CatchupResumePrompt` iniciava do zero; (8) `IptvDataRepository` descartava aliases EPG e `tzOffsetMinutes`; (9) `ReminderAlarmReceiver` colidia `notificationId`, perdia lembretes no reboot (`ReminderBootReceiver` adicionado) e race no cold-start deep-link; (10) `TmdbClient` falhava em Bearer v4 JWT, fixava `en-US` e não tinha fallback local de `RelatedTitles`; (11) busca do menu incluía canais ao contrário do webOS, histórico não salvava, `HomeScreen` não abria drawer dos rails, `Skip Intro` aparecia em filmes, `resumeContinueEntry` perdia fila de episódios e `exitPlayerFullscreen`/`onPlaybackEnded` não davam flush imediato; (12) `TvModalContainer`/`HiddenSideDrawer` sem `.focusGroup()` vazavam foco D-pad para trás dos modais (detectado pelo `DpadFocusInvariantsTest`!). **Fases 5 e 6 concluídas (20 módulos Gradle):** `:core:lan-server` (Ktor CIO + ZXing QR + `setup-page.html`), `:feature:parental`, `:feature:settings` (15 seções + `ChannelListEditor` + `LiveCategoryPicker` + `ChannelHealthModal` + `DeviceSetupQrModal`), `OnlineSubtitleClient` (SubDL/OpenSubtitles/Assrt), `SubtitleOffsetOverlay`/`SubtitleSearchOverlay`/`StyledAssSubtitleOverlay`, `CatalogRefreshWorker` (WorkManager), `WatchNextPublisher` (`TvProvider`), Auto Frame Rate (`Display.Mode` API 30+ + `MediaSession`), Coil RGB_565 + LeakCanary + `compose-stability.conf` + `baseline-prof.txt` + R8 + `DpadFocusInvariantsTest`. Verificado: `./gradlew test testDebugUnitTest :app:assembleDebug :app:assembleRelease -PsplitAbis=true :app:bundleRelease` 100% verde (`6,2 MB` por ABI, `6,3 MB` universal, AAB gerado). | Executar `android-tv/scripts/atv.sh profile` e soak de 30 min em TV box física (1–2 GB RAM) quando disponível; configurar `IPTV_KEYSTORE_*` para assinatura de produção. |
| 2026-12-09 | Smoke em emulador | Verificação em AVD `Television_1080p` (API 36, x86) | Debug APK instalado e testado: cold start 1,2 s, PSS 135 MB (144 MB após zapping), sem crashes. Fluxo verificado via D-pad: Settings (navegação e teclado), adicionar M3U sintética, Live com EPG + preview HLS, player em tela cheia com OSD, zapping CH+/CH-. Dedup de canais por URL igual ao webOS. `monkey` com `LEANBACK_LAUNCHER` pode abrir a `LeakLauncherActivity` do LeakCanary (só debug); usar `am start -n`. | Soak de 30 min em TV box física de 1–2 GB e assinatura de produção (`IPTV_KEYSTORE_*`). |
| 2026-12-09 | Fase 7 aberta: paridade visual real | `T7.1`–`T7.3` | Referências refeitas com o webOS atual e conta Xtream real (as anteriores eram sintéticas, tema errado, sem Versões/Elenco). Testando com a lista real: OOM ao carregar `get.php` (corrigido com filtro só-ao-vivo no parser) e crash ao abrir filme por chave duplicada nas versões (corrigido portando `movieVersions()`). Unidade de medida fixada: 1 px CSS do webOS = 0,5 dp. | `T7.4` em diante. |
| 2026-12-09 | Fase 7: design system web + Detalhe, Elenco e Início | `T7.4`–`T7.7` | Detalhe do filme, modal de Elenco e Início refeitos a partir do CSS do webOS e conferidos no emulador com a lista real, lado a lado com o webOS no mesmo título. Achados com a lista real e registrados como `T7.18`–`T7.24`. Capturas do Android em `design-screenshots/android/` com o nome da referência. | `T7.8` (menu lateral), depois `T7.9`. |
| 2026-12-09 | Back + fonte | `T7.18`, `T7.22`, `T7.23` | Back nunca mais encerra o app fora do duplo Back do menu; Liberation Sans como fonte padrão (escolha do usuário); separador da meta do detalhe com espaço simples, como o HTML colapsa. | `T7.8` (menu lateral). |
| 2026-12-09 | Menu lateral + Filmes/Séries | `T7.8`, `T7.9` | Menu e catálogo portados do webOS e conferidos no emulador com a lista real; foco devolvido ao conteúdo quando o menu fecha. Painel de filtros e trilhos sob demanda ficaram como `T7.26`/`T7.27`. | `T7.10` (detalhe da série). |
| 2026-12-09 | Detalhe da série + entrelinha | `T7.10` | Detalhe da série portado e conferido lado a lado no mesmo título; entrelinha padrão 1,4 em como o `body` do webOS, o que acertou as alturas em todas as telas já portadas. | `T7.11` (busca, com `T7.21`). |
| 2026-12-09 | Busca, player e animações | `T7.11`, `T7.12`, `T7.14` (parcial), `T7.21`, `T7.28`, `T7.29` | Busca sobre a seção de origem; FTS em subconsulta (31 s → 9 ms com 57 mil filmes); player reescrito a partir de `player.ts`/`player-osd.ts`/`player-menu.ts`/`sidebar.ts` e conferido no emulador com a lista real (filme, episódio e canal com DVR); animações em `WebMotion.kt`. A tela Ao vivo (T7.13) e Configurações (T7.16) ainda são as antigas. | `T7.13` (Ao vivo), depois o resto de `T7.14`. |
| 2026-12-09 | Revisão da busca/player | correções da revisão | Clique só com o aperto e a soltura no mesmo item (o OK que abria um painel clicava no primeiro item dele); Back num resultado volta ao campo; pesquisa recente foca o primeiro resultado (`app.ts`); a seção sob a busca não recebe foco (`Modifier.focusBlocked`); voltar do detalhe reabre a busca no título aberto, sem a animação; menu lateral sem foco nem clique enquanto desliza para fora; CH+/CH− trocam de episódio (`VodQueueBuilder.stepEpisode`, com os anteriores em `vodPrevious`); números ignorados em filme/episódio; retomada com o título do episódio (`VodQueueBuilder.episodeItem`); seletor de pular abertura fecha com o "A seguir"; rádio sem o status cru. Testes em `SearchAndPlayerRegressionTest` (cada um falha sem a correção). Ficaram de fora, por escolha do usuário: devolver o foco ao player após um modal, EPG do player pelo resolvedor do Guia, Back extra com erro e pausa, foco nas listas que encolhem. | `T7.13` (Ao vivo). |
| 2026-12-27 | Cartão do próximo episódio + foco do Assistir | paridade com `next-episode-card.ts` (webOS) | Nos últimos 45 s de um episódio, `NextEpisodeCard` aparece 7 s sozinho e depois só com o OSD; Baixo foca, OK toca (`stepEpisode`), Cima/Back soltam. Regra em `EpisodeCredits` (`:core:domain`): sair nesse trecho, inclusive por Home (`onStop`), marca como assistido e põe a série no episódio seguinte, como `advanceSeriesResume`. `WebDetailButton` primário ganha anel na cor do texto com folga (`webPrimaryFocusRing`), pois o de destaque sumia sobre o preenchimento. Conferido no emulador com a lista real; testes em `NextEpisodeCardTest` e `Phase3And4DomainTest`. O Gradle precisa de um JDK completo (`JAVA_HOME` no `jbr` do Android Studio). | `T7.13` (Ao vivo). |
