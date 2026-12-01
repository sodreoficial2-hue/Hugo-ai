# Estado do projeto — resumo para retomada

Última sessão: **2026-11-30** · Retomável: ler este arquivo + DECISOES.md e seguir "próximas ações".

## O que existe no disco (verificado)

**Android (app + core):** ~25 arquivos Kotlin — HugoCore, ChatFlow, HwProbe (telemetria/hardware
auto-detectado), ModelManager (catálogo + download retomável + SHA-256), EngineRegistry/LlamaEngine
(JNI), Router (local/remoto), JobStore (fila persistente com checkpoint), MemoryStore/Permissoes/
Auditoria, VoiceKit (STT/TTS pt-BR ponte), GitHubClient (REST+Keystore), CodingService, SelfDev
(branch+PR+CI+merge aprovado), MainScreen com os 9 módulos, serviços Accessibility/Notification.
**Nativo:** CMake + JNI (Vulkan sempre; llama.cpp b5297 quando presente em libs/).
**Servidor:** api-gateway FastAPI (jobs persistente, WSS, custo real, telemetria), docker-compose
(api, searxng, comfyui, openhands, browser/playwright, ffmpeg), Dockerfiles.
**CI:** .github/workflows/ci.yml (APK arm64 + smoke do servidor).
**Documentos permanentes:** todos atualizados nesta sessão (incl. ESTUDIO_IMAGEM.md,
PESQUISA_AGENTE.md, INFRA_NUvem.md).

## Toolchain local (sandbox)

JDK 17 ✓ · Gradle 8.10.2 ✓ · platform-35 ✓ · build-tools 35.0.0 ✓ · cmake 3.22.1 ✓ ·
NDK 27.2.12479018 (download em partes concluído, extração pendente nesta sessão) ·
llama.cpp b5297 no lugar (hugo-ai/android/libs) · `tools/env.sh` prepara o ambiente.

## Pendências reais

1. **Compilação ainda não executada** — primeira `assembleDebug` é a próxima ação.
2. **GitHub**: fluxo de dispositivo iniciado uma vez (processo expirou); o endpoint de device-flow
   via API retornou 404 → **decisão: pedir PAT fine-grained ao dono como caminho principal**;
   device-flow repetido via CLI se ele preferir. Nada foi publicado ainda.
3. **Variantes do GT3** (RAM 8/12, Android) — calibração de telemetria.
4. **P-05 infraestrutura** (nada contratado) · **P-06 URLs/licenças de pesos** · **P-03 voz final**.
5. Nomes das imagens `comfyui:pending` e `openhands-server:pending` no compose — confirmar tag oficial
   na implantação (marcados, não disfarçados).

## Próximas ações (ordem)

1. Extrair NDK/CMake no lugar → `./gradlew :app:assembleDebug` → corrigir erros iterativamente.
2. Entregar APK v0.1.1 (stub de motor) como arquivo instalável.
3. Build v0.2 com `-DHUGO_WITH_LLAMA=ON` (motor real + Vulkan) → teste de inferência no emulador.
4. Publicar repositório GitHub com o token do dono; CI rodando; PRs do autodev visíveis.
5. Modelo padrão baixado (Qwen3-4B Q4_K_M) validado no GT3 (tokens/s, RAM, temperatura).
