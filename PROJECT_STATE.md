# Estado do projeto — resumo para retomada

## v0.1.10 — EM ANDAMENTO (2026-12-03)
- **Correção do crash no Chat:** `catch (e: Throwable)` agora registra tipo da exceção, stack trace e thread ativa via `Diagnostico.registrarFalha()`; contexto adaptativo por tamanho do modelo evita OOM kill; JNI reescrito com batch explícito, logits marcados e mutex serializando carregar/gerar/descarregar; `ApplicationExitInfo` integrado para identificar causa real na próxima abertura; botão "Copiar diagnóstico" disponível na tela de erro.
- **Modelos já baixados integrados:** `recalcular()` roda na inicialização do app → reconhece modelos existentes sem novo download; `LlamaEngine.carregar()` escolhe contexto conservador (≥2,5 GB → 1024; ≥900 MB → 1536; resto → 2048).
- **Motor nativo compilado no CI:** `llama.cpp` clonado no GitHub Actions; CMake aborta se motor ausente; APK contém `libhugo_native.so` + `libllama.so` + `libggml*.so`.
- **Versão:** `hugoVersionCode = 10`, `hugoVersionName = "0.1.10"`.

## v0.1.9 — PUBLICADA e VALIDADA (2026-12-02)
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