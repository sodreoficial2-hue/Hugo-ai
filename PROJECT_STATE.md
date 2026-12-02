# Estado do projeto — resumo para retomada

## v0.1.9 — PUBLICADA (2026-12-02)

- **Sintoma relatado:** ao enviar mensagem no Chat, o app saía para a tela inicial sem resposta
  (processo vivo nos recentes = morte do processo, não fechamento da Activity).
- **Correções aplicadas:** JNI de geração reescrito (batch/logits/posições corretos, sampler
  aceito, liberação garantida), mutex em todo acesso ao motor, contexto adaptativo por tamanho
  do modelo (evita OOM), captura de `Throwable` no Chat, botão "Copiar diagnóstico"
  (`ApplicationExitInfo` + memória + estado da lib).
- **Build:** CI clona o llama.cpp quando ausente; CMake aborta se o motor faltar (nunca mais APK
  sem motor em silêncio).
- **Release:** https://github.com/sodreoficial2-hue/Hugo-ai/releases/download/v0.1.9/Hugo-AI-v0.1.9.apk
  (63,9 MB, sha256 `180a25e706e5232903e9410662a2e58fa9d105bdb75b644725e1768292090311`).
- **NÃO comprovado:** geração real de resposta offline no aparelho físico. Se o Chat falhar
  novamente, usar "Copiar diagnóstico" na mensagem de erro e enviar o texto.

## v0.1.8 — PUBLICADA e VALIDADA (2026-12-02)

- **Correção da ativação do motor offline (causa raiz):** a varredura de modelos (`recalcular()`)
  só acontecia dentro de `baixar()`. Com o app recém-aberto, `estados` estava vazio, então
  `motorProntoParaChat()` não encontrava nada e o Chat dizia "não há IA" — mesmo com os modelos
  já baixados no aparelho. Agora `HugoApp.onCreate` varre o disco automaticamente.
- **Ativação automática:** `prepararEAtivar()` executa integridade → tipo → registro → motor →
  carga → teste funcional → disponível. A janela acessível continua aberta durante a preparação.
- **Diagnóstico real:** o Chat informa o motivo técnico da falha em vez de mensagem genérica.
- Link APK: https://github.com/sodreoficial2-hue/Hugo-ai/releases/download/v0.1.8/Hugo-AI-v0.1.8.apk
- Pendente: comprovar inferência real offline no Realme GT3 (teste físico do usuário).

## v0.1.7 — PUBLICADA e VALIDADA (2026-12-02)

- **Download de modelos corrigido**: URLs do catálogo davam 404 (nomes de arquivo errados no
  Hugging Face). Nomes reais confirmados e aplicados; progresso, erro, retomada e fontes
  alternativas implementados.
- **Janela de download acessível** (`ui/JanelaDownload.kt`): alto contraste, percentual grande,
  MB/total/velocidade/tempo restante, Pausar/Retomar/Cancelar/Minimizar, anúncio por TalkBack.
- Motor offline llama.cpp embutido no APK (v0.1.6) e validado pelo job `native`.
- Rede de provedores gratuitos com failover (v0.1.5).
- Link APK: https://github.com/sodreoficial2-hue/Hugo-ai/releases/download/v0.1.7/Hugo-AI-v0.1.7.apk
- **Próximo passo**: teste físico — baixar um modelo local e gerar resposta com a internet desligada.
  Com essa evidência, liberar a v0.2.

## v0.1.6 — PUBLICADA e VALIDADA (2026-12-02)

- **Motor offline (Prioridade 1) embutido no APK:** llama.cpp compilado via NDK/CMake/JNI,
  arm64-v8a. Libs no APK: `libhugo_native.so`, `libllama.so`, `libggml*.so`. APK 63,9 MB.
- API JNI corrigida: tokenização (`llama_tokenize`), sampler chain, EOS, streaming token a token,
  cancelamento atômico (`nativoCancelar`). `ChatFlow.parar()` interrompe geração local.
- Build CPU-first (estável). Vulkan ativo na telemetria (HwProbe), desativado no llama.cpp nesta versão.
- Versão centralizada: `hugoVersionCode`/`hugoVersionName` em `android/app/build.gradle.kts`.
- CI #36 PASS: atualização sobre a v0.1.5 + abertura + navegação no Android 16; job `native` validou
  a presença das libs nativas no APK.
- Link APK: https://github.com/sodreoficial2-hue/Hugo-ai/releases/download/v0.1.6/Hugo-AI-v0.1.6.apk
- SHA-256: 212b8afc90564a53f87ec88fa4cda4324991d73d0ab38cb8c7f4b9bcfd6e28f0
- **Pendente para a v0.2:** comprovação de inferência real sem internet no Realme GT3
  (carregar GGUF, gerar resposta offline, streaming, cancelar). Teste físico no GT3 ainda não realizado.
- Próxima ação: instalar v0.1.6 no GT3 → Configurações → baixar um modelo local (1–2 B, Q4) →
  desligar internet → conversar no Chat e confirmar resposta gerada localmente.

- Interface reorganizada (etapa 1): modo Chat no padrão ChatGPT, navegação por gaveta acessível,
  temas claro/escuro + alto contraste, escala de texto e tamanho dos elementos ajustáveis.
- Modo Chat funcional (etapa 2): roteamento híbrido real — motor local quando pronto; senão
  provedor remoto configurável (API compatível com OpenAI, ex.: OpenAI/OpenRouter/Groq/servidor próprio).
  Respostas reais; sem simulação. Sem provedor configurado, o app orienta claramente.
- Configurações: bloco "Modelos e IA" (endereço, chave, modelo, modo de processamento) e "Acessibilidade".
- Chave do provedor criptografada (EncryptedSharedPreferences/Keystore).
- CI #28 PASS: build OK, assinatura OK (identidade permanente), teste de atualização sobre a v0.1.2 +
  abertura + navegação pela gaveta no Android 16. Release v0.1.3 publicada.
- Ajuste de UI (v0.1.4): campo de digitação estilo ChatGPT (campo acima dos botões, cantos
  arredondados, largura total, crescimento vertical, imePadding). CI #30 PASS (atualização sobre a
  v0.1.3 + abertura + navegação no Android 16).
- Rede de provedores gratuitos (v0.1.5): ProviderRegistry com catálogo de 9 provedores + failover
  automático. ChatFlow usa a rede. CI #33 PASS (atualização sobre a v0.1.4 + abertura + navegação
  no Android 16). Job `native` valida o build do llama.cpp (em andamento).
- Link APK: https://github.com/sodreoficial2-hue/Hugo-ai/releases/download/v0.1.5/Hugo-AI-v0.1.5.apk
- Pendente: teste físico no Realme GT3; motor llama.cpp nativo ainda não embutido no APK (validação de build em curso).

## v0.1.1 disponível para instalação

Release privada `v0.1.1`, compilada de `dfa0394d8c5c`. APK de teste assinado, API mínima 30, alvo 35, ARM64. Teste no GT3 pendente. Motor nativo desativado.

## 2026-12-01 (tarde) — token 'drael 2' e status exato do Actions

- Token drael 2: Contents R/W OK (push funciona), Workflows OK (ci.yml aceito), Releases LEITURA OK (/releases -> 200, vazio).
- Actions: 403 em TODOS os endpoints (/actions/runs, /actions/workflows, check-runs, commit statuses):
  'Resource not accessible by personal access token'. Sem esse escopo e sem pagina web visivel pelo token,
  NAO da para monitorar execucoes nem baixar artefatos pela API.
- Evidencia do dono: os 4 commits recentes nao mostram execucoes de CI na UI. Hipotese principal:
  Actions NAO ativadas na conta (planos gratis exigem habilitacao explicita em Billing/Actions para criar execucoes).
- ATOS PENDENTES DO DONO: (1) token drael 2 -> Edit -> Actions: Read and write (+ Releases: Read and write);
  (2) checar aba Actions do repositorio: se aparecer banner de habilitacao/billing, habilitar (gratis no plano free);
  (3) responder 'ok' quando os dois estiverem feitos.
- A partir dai: disparo novo push se necessario, acompanho o run, corrijo erros iterativamente,
  valido o APK (signed debug keystore gerado no runner, arm64-v8a) e crio a Release v0.1.1 com asset.


## 2026-12-01 — Publicacao no GitHub (sodreoficial2-hue/Hugo-ai, privado)

- Repositorio criado pelo dono (privado, branch main). Token fine-grained autorizado para Hugo-ai.
- PUSH COMPLETO: commit v0.1.1 (1.314 arquivos) publicado em main; commit de higiene (remocao tmp_ci) tambem no main.
- Descoberta critica da sandbox: cgroup com teto de 512 MB de RAM -> o daemon do Gradle era morto por OOM local.
  Consequencia: a compilacao oficial acontece no GitHub Actions (runner com ~7 GB); gradle.properties foi ajustado
  (heap 384m, Kotlin in-process, 1 worker) para tentativas locais enxutas.
- CI (.github/workflows/ci.yml): job android (setup-java 17, setup-android, setup-gradle 8.10.2, wrapper,
  :app:assembleDebug -PhugoNative=false, artefato APK) + job server (py_compile main.py).
- PENDENTE: token ainda sem escopo Actions (Read/Write) e Releases (Read/Write) -> a API /actions/* e /releases/* retornam 403.
  Ato do dono: settings/tokens -> token atual -> Edit -> Actions: Read and write; Releases: Read and write -> Save.
- PROXIMOS PASSOS (autonomos apos o escopo): monitorar run do CI -> corrigir erros de compilacao iterativamente ->
  baixar artefato app-debug.apk -> criar Release v0.1.1 com asset APK -> iniciar v0.2 (-PhugoNative=true no CI,
  NDK 27.2.12479018 + CMake no runner, motor llama.cpp real).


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
