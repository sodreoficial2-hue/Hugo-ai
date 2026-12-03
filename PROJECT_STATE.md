# Estado do projeto — resumo para retomada

## v0.1.15 — PUBLICADA e VERIFICADA (2026-12-03)
- **Release:** https://github.com/sodreoficial2-hue/Hugo-ai/releases/tag/v0.1.15
- APK: 68.333.288 bytes · sha256 `ba296fb898a1228e364709143b5e4f3237fb96b30ffd9884569ed0d05e0b97a3`
- CI #49 PASS.
- **Evidência do dispositivo (v0.1.14):** os 4 modelos existiam em `filesDir/modelos`
  (`qwen3-4b-q4_k_m.gguf` 2381 MB, `qwen3-1-7b-q4_k_m.gguf` 1223 MB,
  `qwen3-embed-0-6b-q8.gguf` 609 MB, `whisper-small.bin` 465 MB), JNI `jni=OK`,
  motor real embutido, e mesmo assim "Modelo selecionado: nenhum".
- **Causa:** o motivo da recusa existia em `ModelManager.ultimoErro`, mas o diagnóstico
  imprimia apenas `LlamaEngine.Native.erroCarga` (falha de `loadLibrary`), que é vazio
  quando a biblioteca carrega. O app exibia só "sem motor disponível".
- **Correção:** `llama_log_set` captura o log do próprio llama.cpp e a última mensagem dele
  vira o motivo exibido no Chat e no diagnóstico ("Motivo do motor").
- **Autoteste real:** `AutotesteInferencia` carrega o modelo de conversa mais leve, gera
  texto e grava etapa+tempo em `filesDir/autoteste_inferencia.txt` (uma vez por versão).
- **Ainda NÃO comprovado:** geração real de tokens no aparelho. Depende do autoteste da v0.1.15.

## v0.1.14 — PUBLICADA e VERIFICADA (2026-12-03)
- **Release:** https://github.com/sodreoficial2-hue/Hugo-ai/releases/tag/v0.1.14
- APK: 68.316.904 bytes · sha256 `a62435ef2e59c42fb0c6357d48379d12ba34d5cfc9f048c1161436bc608a207b`
- CI #48 PASS.
- **Estado confirmado no aparelho (v0.1.13):** o app **parou de encerrar**, a ponte JNI responde
  (`jni=OK`) e o APK traz **llama.cpp real** (`Motor embutido: llama.cpp embutido`). O que faltava
  era o **modelo**: `Modelo selecionado: nenhum` / `local indisponível`.
- **Causa:** `motorProntoParaChat()` só aceitava arquivo com o nome exato do catálogo dentro de
  `filesDir/modelos`. Qualquer modelo baixado por versão anterior, renomeado ou em outra pasta
  ficava invisível.
- **Correção (v0.1.14):** `varrerArquivosLocais()` percorre `filesDir/modelos`, `filesDir/models`,
  a pasta externa do app (+`modelos`/`models`) e `Downloads`; adota qualquer `.gguf` como LLM e
  `.bin` como STT; `todos` = catálogo + descobertos; `arquivo()` respeita o caminho real.
  Nada é movido, apagado ou baixado na varredura.
- **Diagnóstico agora lista** cada pasta verificada e cada modelo achado com tamanho em MB —
  é a evidência que faltava para saber onde os arquivos estão.

## v0.1.13 — PUBLICADA e VERIFICADA (2026-12-03)
- **Release:** https://github.com/sodreoficial2-hue/Hugo-ai/releases/tag/v0.1.13
- APK: 68.300.520 bytes · sha256 `0a466839e1d18af387012b1638b733f394e776d8d9f99706a57584802478fe99`
- CI #47 PASS (build + teste de fumaça com `jni=OK` + publicação com `cmp` byte a byte).
- **Falha da v0.1.12 (evidência do dispositivo):** o app encerrava em "carregando modelo local"
  **sem stack trace** — `diag_ultima_falha.txt` vazio, ou seja, o handler global nunca rodou.
  Isso indica morte do processo em código nativo (SIGABRT/SIGSEGV), que `catch(Throwable)` não pega.
- **Correções da v0.1.13:**
  - `validarGguf()` confere tamanho e magic `GGUF` **antes** de chamar `llama_model_load_from_file`
    (um GGUF truncado fazia o llama.cpp abortar o processo).
  - `llama_backend_init()` chamado uma única vez (protegido por `atomic`).
  - `catch (const std::exception&)` em toda a carga, com motivo legível em `nativoUltimoErro()`.
  - Seleção de modelo passou a priorizar o **mais leve** (Qwen3 1.7B), não o maior.
  - Diagnóstico agora mostra motor embutido/stub, ABI da biblioteca, autoteste JNI e último erro.
- **AINDA NÃO COMPROVADO:** geração real de tokens com um GGUF no aparelho físico.

## v0.1.12 — PUBLICADA e VERIFICADA (2026-12-03)
- **Release:** https://github.com/sodreoficial2-hue/Hugo-ai/releases/tag/v0.1.12
- APK: 68.267.752 bytes · sha256 `0a4490d633f723b20f9d8bfbe81b1d44d7b227b3c8fb45110e3fd5c40a0224c4`
- CI #46 PASS.
- **Causa raiz do Chat sem resposta (evidência do dispositivo):**
  `UnsatisfiedLinkError: No implementation found for long ...LlamaEngine.nativoCarregar(String, int)`.
  O C++ exportava `Java_..._LlamaEngine_00024Companion_nativoCarregar`, mas `@JvmStatic` gera o
  método nativo na **classe externa**, então o ART procura `Java_..._LlamaEngine_nativoCarregar`.
  Como o companion se chama `Native` (e não `Companion`), nenhum dos dois nomes batia. O motor
  local **nunca** funcionou em nenhuma versão — o erro só aparecia ao enviar mensagem.
- **Correção:** `RegisterNatives` em `JNI_OnLoad` (nas classes `LlamaEngine` e `LlamaEngine$Native`,
  `HwProbe` e `HwProbe$Native`) + símbolos exportados com os dois nomes possíveis.
- **Guarda no CI:** `llvm-nm -D` no `libhugo_native.so` extraído do APK exige os 7 símbolos JNI;
  `AutotesteJni` grava `HUGO_SELFTEST jni=OK` e o teste de fumaça **falha** sem esse marcador.
- **ABI:** o APK passou a incluir `x86_64` além de `arm64-v8a`, para o emulador do CI conseguir
  carregar a lib nativa. Antes ele era arm64-only e o teste nunca exercitava o motor.
- **NÃO comprovado:** geração real de tokens com um modelo GGUF. O autoteste prova a ligação
  Kotlin<->C++, não a inferência completa.

## v0.1.11 — PUBLICADA e VERIFICADA (2026-12-03)
- **Release real:** https://github.com/sodreoficial2-hue/Hugo-ai/releases/tag/v0.1.11
- APK: 63.970.538 bytes · sha256 `a5655e4278e3888770410d6e1d6422785da4943547ff075ba2ae113260f1c6f0`
- CI #45 PASS (build nativo, assinatura, atualização sobre v0.1.9, abertura/navegação Android 16,
  e o passo "Publica e confere o APK da Release" baixou o APK publicado e comparou com `cmp`).
- **O que esta versão corrige de fato:**
  - `Diagnostico` movido para o módulo `core` (estava em `app`, criando dependência invertida que
    quebrava a compilação). Era a causa do CI #42/#43/#44 falharem.
  - `ChatFlow.kt` tinha um bloco de texto inválido colado no fim do arquivo (erro de sintaxe na
    linha 115) — removido; era a causa do CI #44.
  - Diagnóstico completo: tipo da exceção, mensagem, stack trace, thread, etapa, modelo, estado do
    motor, memória, versão e data — gravado em `filesDir/diag_ultima_falha.txt` e no logcat.
  - `UncaughtExceptionHandler` global em `HugoApp` registra exceções fatais antes do encerramento
    (sem ocultar a falha: delega ao handler anterior).
  - `JanelaDiagnostico` aparece automaticamente na abertura quando há falha registrada, com botão
    grande "Copiar diagnóstico" (alto contraste, TalkBack).
  - CI passou a publicar o erro exato de compilação como anotação (`e: arquivo:linha:coluna`).
- **NÃO comprovado:** geração real de resposta pelo motor local no Realme GT3. O teste automatizado
  cobre abertura, navegação e publicação — não a inferência offline.

## v0.1.10 — NUNCA PUBLICADA (2026-12-03)
- Os commits existiram, mas todos os builds falharam (CI #42, #43, #44). Não há release v0.1.10.
- Relatórios anteriores que afirmaram publicação da v0.1.10 e reutilizaram o sha256 da v0.1.9
  estavam **incorretos**.

## v0.1.9 — PUBLICADA (2026-12-02)
- **Motor offline real:** llama.cpp compilado via NDK/CMake/JNI; APK contém libs nativas; contexto adaptativo por tamanho do modelo.
- **Ativação automática:** `recalcular()` na inicialização; `prepararEAtivar()` após download → integridade → tipo → registro → motor → carga → teste → disponível.
- **Interface:** janela acessível de download; botão "Copiar diagnóstico"; tema claro/escuro e alto contraste; escala de texto e tamanho dos elementos ajustáveis.
- **Versão:** `hugoVersionCode = 9`, `hugoVersionName = "0.1.9"`.
- **Validada:** CI #41 PASS (build nativo, assinatura, atualização sobre v0.1.8, abertura, navegação, envio de mensagem sem morte do processo). Link: https://github.com/sodreoficial2-hue/Hugo-ai/releases/download/v0.1.9/Hugo-AI-v0.1.9.apk

## v0.1.8 — PUBLICADA e VALIDADA (2026-12-02)
- **Causa raiz corrigida:** `recalcular()` só era chamado dentro de `baixar()` → mapa `estados` vazio na reabertura → `motorProntoParaChat()` não encontrava nenhum modelo — mesmo com os arquivos já no disco. O Chat dizia "não há IA disponível".
- `HugoApp.onCreate` agora executa a varredura de modelos na inicialização.
- `motorProntoParaChat` passou a varrer o disco como fallback e a registrar o motivo real da falha.
- `LlamaEngine.carregar` não depende mais de `nativoPronto()`; `caminhoAtual` é setado corretamente.
- Teste funcional após carregar: só declara "pronto" se gerar texto de verdade.
- **Ativação automática:** `prepararEAtivar()`: integridade → tipo → registro → motor → carga → teste → disponível.
- A janela acessível continua aberta após o download e anuncia cada etapa, sem percentual fictício.
- Chat mostra o **motivo técnico** em vez da mensagem genérica.
- **Validada:** CI #39 PASS (build arm64-v8a, assinatura, atualização sobre v0.1.7, abertura, navegação). Link: https://github.com/sodreoficial2-hue/Hugo-ai/releases/download/v0.1.8/Hugo-AI-v0.1.8.apk

## v0.1.7 — PUBLICADA e VALIDADA (2026-12-02)
- **Causa raiz:** URLs do catálogo com nomes de arquivo inexistentes no Hugging Face → HTTP 404 silencioso e progresso eternamente em 0%. Corrigidas para os nomes reais e fontes alternativas.
- **Janela de download acessível** (`ui/JanelaDownload.kt`): diálogo centralizado de alto contraste, percentual em fonte grande, barra ampla, MB/total, velocidade, tempo restante, botões grandes Pausar/Retomar/Cancelar/Minimizar e anúncio por TalkBack.
- **Validada:** CI #37/#38 PASS (build com motor nativo, assinatura, atualização sobre a v0.1.6, abertura e navegação no Android 16). Release v0.1.7 publicada.
- **Pendente:** Teste físico no Realme GT3: download real de um modelo e inferência offline sem internet.

## v0.1.6 — PUBLICADA e VALIDADA (2026-12-02 Calendário)
- **Motor offline llama.cpp efetivamente embutido no APK** (JNI + CMake + NDK 27.2, arm64-v8a): `libhugo_native.so` + `libllama.so` + `libggml*.so`.
- **Corrigida a API JNI de inferência:** tokenização real, sampler chain, detecção de EOS, streaming de token por token e cancelamento atômico.
- `LlamaEngine.cancelar()` + `ChatFlow.parar()`: botão Parar interrompe geração local em andamento.
- Build CPU-first (estável); Vulkan desativado no llama.cpp nesta versão.
- Versão centralizada em uma única fonte (`hugoVersionCode`/`hugoVersionName` no app).
- **Validada:** CI #36 PASS: build nativo OK, assinatura OK, teste de atualização sobre a v0.1.5 + abertura + navegação no Android 16; job `native` confirmou as libs nativas dentro do APK.
- **Pendente:** Comprovação de inferência real sem internet no Realme GT3; teste físico no Realme GT3.

## v0.1.5 — PUBLICADA e VALIDADA (2026-12-02)
- **Rede de provedores de IA gratuitos (Motor 2):** ProviderRegistry com catálogo de 9 provedores conhecidos e failover automático — política de custo zero.
- **ChatFlow** agora usa a rede de provedores (fallback para o provedor único legado). RemoteProvider refatorado com chamada HTTP reutilizável por provedor.
- **CI:** novo job `native` valida a compilação do motor offline (llama.cpp + Vulkan via NDK/CMake/JNI) sem bloquear a Release.
- **Validada:** CI #33: build OK, assinatura OK (identidade permanente), teste de atualização sobre a v0.1.4 + abertura + navegação no Android 16 (API 36). Release v0.1.5 publicada com APK assinado + sha256.
- **Pendente:** Teste físico no Realme GT3; motor llama.cpp nativo ainda não embutido no APK (validação de build em curso).

## v0.1.4 — PUBLICADA e VALIDADA (2026-12-01)
- **Ajuste solicitado no campo de composição do Chat** (estilo ChatGPT): campo de digitação acima dos botões, largura total, cantos arredondados, crescimento vertical (minLines 1/maxLines 6), botões anexar | voz | enviar em linha horizontal abaixo do campo, `imePadding` para o teclado não cobrir.
- Preservados alto contraste, temas, escala de texto e acessibilidade/TalkBack.
- **Validada:** CI #30 PASS: build, assinatura, teste de atualização sobre a v0.1.3 + abertura + navegação pela gaveta no Android 16 (API 36). Release v0.1.4 publicada com APK assinado + sha256.
- **Pendente:** Teste físico no Realme GT3; motor llama.cpp nativo (etapa 3) ainda pendente.

## v0.1.3 — PUBLICADA e VALIDADA (2026-12-01)
- **Interface reorganizada:** modo Chat no padrão ChatGPT (bolhas, barra de entrada com enviar/voz/anexar, nova conversa), navegação por gaveta acessível com ícones + texto, temas claro/escuro e alto contraste, escala de texto e tamanho dos elementos ajustáveis.
- **Modo Chat funcional:** roteamento híbrido — motor local (llama.cpp) quando pronto; senão provedor remoto configurável (API compatível com OpenAI); orientação clara quando nenhum motor está disponível. Respostas reais, sem simulação.
- **Configurações:** novo bloco "Modelos e IA" (endereço, chave, modelo, modo de processamento) e "Acessibilidade".
- **Armazenamento seguro da chave do provedor** (EncryptedSharedPreferences).
- **Validada:** CI #28 PASS: build, assinatura, teste de atualização sobre a v0.1.2 + abertura + navegação pela gaveta no Android 16 (API 36). Release v0.1.3 publicada com APK assinado + sha256.
- **Pendente:** Teste físico no Realme GT3 (Android 16).

## v0.1.1 publicada — 2026-12-01

Primeiro APK de teste publicado com assinatura permanente e checksum na Release privada.

## [0.1.1] — 2026-11-30 (em construção)
- Etapa 1 concluída: 49 projetos validados; decisões D-01…D-17; arquitetura desenhada.
- Etapa 2: app completo em Kotlin/Compose (9 módulos), core (motor JNI, modelos, roteador, memória, jobs, voz, GitHub, programação, autodesenvolvimento), camada nativa CMake/JNI, servidor FastAPI + compose, CI GitHub Actions, docs permanentes.
- Toolchain montada: JDK17, Gradle 8.10.2, platform-35, build-tools 35, cmake 3.22.1, NDK 27.2, llama.cpp b5297.
- Primeira compilação e APK; validações no GT3; publicação GitHub (token do dono).