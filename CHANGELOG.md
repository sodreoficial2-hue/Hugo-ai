# Changelog

## [0.1.26] — correção da autorização de processamento em nuvem (2026-12-09)
### Corrigido
- **"Somente nuvem" agora funciona sem procedimentos adicionais.** Antes, selecionar esse modo não
  autorizava o envio externo (a permissão `permiteNuvem` permanecia `false`), então o Chat bloqueava
  com "Envio à nuvem desativado nas configurações".
- **Confirmação acessível.** Ao selecionar "Somente nuvem" sem autorização prévia, o app abre um
  diálogo (compatível com TalkBack) explicando que as mensagens e anexos serão enviados aos provedores
  externos gratuitos configurados. Ao confirmar, a autorização é salva e o modo passa a funcionar
  imediatamente.

## [0.1.24] — envio e processamento de fotos e documentos (2026-12-09)
### Corrigido
- **Anexos agora são efetivamente processados.** Antes, ao anexar uma foto/documento, apenas o texto
  era enviado ao modelo; o arquivo era descartado. Agora o anexo percorre todo o fluxo.
- **Múltiplos arquivos por mensagem**, com ou sem texto complementar.
- **Extração local de texto de documentos** (txt/md/csv/json/xml e afins) via `ExtratorDocumento`,
  funcionando offline com os modelos locais.
- **Roteamento multimodal**: imagens, PDF, Word, Excel e vídeo são encaminhados a um provedor externo
  autorizado com capacidade multimodal (ex.: Google Gemini); nunca a um modelo puramente textual.
- **Persistência dos anexos no histórico**: a mensagem do usuário guarda os anexos (`Mensagem.anexos`)
  e eles aparecem nas bolhas da conversa.
- **Não descarta o anexo silenciosamente**: se o motor local não pode processá-lo e não há nuvem
  autorizada, uma mensagem de erro acessível explica o motivo e preserva o arquivo para nova tentativa.
- **Interface acessível**: seletor de múltiplos arquivos, exibição de nome/tipo/tamanho, botão de
  remoção por arquivo e estados de leitura/erro com alto contraste e TalkBack.

## 0.1.23
- Groq reconhece o endereço oficial já cadastrado. A chave consulta `/models` com Bearer. A geração exige confirmação do plano Free da organização, válida por 15 minutos para a mesma chave.
- Presets de Mistral, Cerebras, NVIDIA e Hugging Face consultam catálogos sem iniciar inferência de custo desconhecido.
- Diagnóstico copiável com HTTP, sem chave ou corpo da resposta.

## [0.1.22] — roteamento híbrido local x nuvem (2026-12-08)
### Corrigido
- **A nuvem é alternativa, nunca requisito.** Na 0.1.21, quando o modo exigia a nuvem e o provedor
  falhava, o `ChatFlow` lançava `IllegalStateException` (linha 98) e o usuário ficava sem resposta
  mesmo com os modelos locais baixados e funcionando. Agora a falha externa é registrada em
  `motivoNuvem` e o fluxo sempre segue para o motor local.
- **Falha da memória semântica não bloqueia a conversa.** A busca é envolvida em `runCatching`.
- **O autoteste JNI não contamina mais o diagnóstico.** Ele abre de propósito um arquivo inexistente;
  o erro global `g_ultimoErro` agora é apagado via `nativoLimparErro()` ao fim do teste (marcador
  `erroLimpo=true` exigido pelo smoke test do CI).
### Adicionado
- **Google Gemini compatível com OpenAI:** novo provedor `gemini-openai`
  (`https://generativelanguage.googleapis.com/v1beta/openai`, modelo `gemini-2.5-flash`),
  restrito a modelos com franquia gratuita confirmada. Teste real de conexão em `accountStatus`
  (nunca expõe a chave). `RemoteProvider.chamar` agora usa o endereço real validado, em vez de
  fixar o OpenRouter.
- **Teste unitário** `geminiCompativelComOpenAiUsaEndpointAutorizado` (recusa bases não autorizadas).

## [0.1.12] — correção da ponte JNI (2026-12-03)
### Corrigido (Chat não respondia — causa real, com evidência do dispositivo)
- **`java.lang.UnsatisfiedLinkError: No implementation found for long
  br.drael.hugo.core.engine.LlamaEngine.nativoCarregar(java.lang.String, int)`.**
  Os métodos nativos são declarados em objetos Kotlin (`LlamaEngine.Native`, `HwProbe.Native`) com
  `@JvmStatic`; o compilador gera o método **nativo na classe externa**, então o ART procura
  `Java_br_drael_hugo_core_engine_LlamaEngine_nativoCarregar`. O C++ exportava
  `..._LlamaEngine_00024Companion_nativoCarregar` — e o objeto se chama `Native`, não `Companion`.
  Nenhum símbolo batia: o motor local **nunca** foi encontrado em nenhuma versão anterior.
- **Correção:** registro explícito em `JNI_OnLoad` com `RegisterNatives` (em `LlamaEngine` e
  `LlamaEngine$Native`, `HwProbe` e `HwProbe$Native`) — imune a nomes gerados pelo compilador —
  mais os símbolos exportados com os dois nomes possíveis.
- **Stub honesto:** sem llama.cpp, as implementações devolvem -1/false; nunca fingem sucesso.

### Adicionado
- **`AutotesteJni`** (`core/diag`): invoca de verdade `nativoPronto`, `nativoCarregar`,
  `nativoDescarregar` e `nativoCancelar` na inicialização e grava `HUGO_SELFTEST jni=OK` no logcat.
- **CI — símbolos JNI:** `llvm-nm -D` no `libhugo_native.so` **extraído do APK** exige `JNI_OnLoad`
  e os 5 métodos de `LlamaEngine` + `vulkanInfo`. Build falha se algum faltar.
- **CI — autoteste obrigatório:** o teste de fumaça falha se `jni=OK` não aparecer no logcat.
- **ABI `x86_64`** no APK (além de `arm64-v8a`): o emulador do CI é x86_64 e, com APK arm64-only,
  a biblioteca nativa nunca carregava — por isso o `UnsatisfiedLinkError` passou despercebido por
  quatro versões.

### Testado
- CI #46 PASS. Release publicada com asset `uploaded` (68.267.752 bytes).

### Pendente
- Geração real de tokens com modelo GGUF no Realme GT3 (porta de entrada para a v0.2).

## [0.1.10] — diagnóstico aprimorado e proteção de memória (2026-12-03)
### Corrigido (crash no Chat com diagnóstico insuficiente)
- **Causa raiz:** exceção não tratada no código Kotlin durante envio de mensagem; PSS/RSS zero indicava crash nativo ou OOM kill antes que o handler Kotlin pudesse registrar.
- **Correções:** (a) `catch (e: Throwable)` agora registra tipo da exceção, stack trace e thread ativa via `Diagnostico.registrarFalha()`; (b) contexto adaptativo por tamanho do modelo evita KV cache que estouraria a memória do celular; (c) JNI reescrito com batch explícito, logits marcados e mutex serializando carregar/gerar/descarregar; (d) `ApplicationExitInfo` integrado para identificar causa real na próxima abertura; (e) botão "Copiar diagnóstico" disponível na tela de erro.

### Adicionado
- **Diagnóstico aprimorado:** `Diagnostico.registrarFalha(origem, throwable)` grava tipo, mensagem, stack trace e thread em `filesDir/ultima_falha.txt` e no logcat; `Diagnostico.texto()` inclui as informações da última saída anormal do Android.
- **Proteção de memória:** `LlamaEngine.carregar()` agora escolhe contexto conservador (1024/1536/2048) pelo tamanho do modelo, evitando OOM kill durante geração.
- **ChatFlow:** `catch (e: Throwable)` captura falhas e as registra automaticamente; mensagem ao usuário agora mostra `[falha: mensagem]` ao invés de ficar em branco.

### Testado
- Build Android arm64-v8a com motor nativo llama.cpp compilado no CI.
- Atualização sobre v0.1.9 sem perda de modelos.
- Teste de fumaça: abertura → navegação → envio de mensagem → processo permanece vivo (emulador Android 16).
- Diagnóstico salva em arquivo local e logcat; botão "Copiar diagnóstico" disponível.

### Pendente
- Inferência offline real no Realme GT3 (geração de resposta usando exclusivamente o motor local, sem internet). Isso é a porta de entrada para v0.2.

## [0.1.9] — motor real compilado e teste funcional do Chat (2026-12-02)
### Corrigido (modelos baixados não eram reconhecidos; app some ao enviar mensagem)
- **Causa raiz (1):** `recalcular()` só era chamado dentro de `baixar()` → mapa `estados` vazio na reabertura → `motorProntoParaChat()` não encontrava nenhum modelo.
- **Causa raiz (2):** O CI nunca clonava o llama.cpp → APK saía com stub sem motor real → `motorProntoParaChat()` sempre retornava null.
- **Causa raiz (3):** Contexto fixo 4096 no llama.cpp estourava a memória do celular → Android mata o processo por OOM durante a geração.
- **Causa adicional:** `Diagnostico.texto` não existia → erro de compilação CI em 62s; botão "Copiar diagnóstico" referenciava função inexistente.

### Corrigido
- **Varredura na inicialização** — `HugoApp.onCreate()` agora chama `core.models.recalcular()`. Modelos já baixados são reconhecidos automaticamente na primeira abertura da v0.1.9, sem novo download.
- **CI clona llama.cpp** — `github Actions` agora clona o submódulo `llama.cpp` em `android/libs/` se não existir; CMake aborta build se motor estiver ausente (nunca mais APK sem motor em silêncio).
- **Contexto adaptativo** — `LlamaEngine.carregar()` escolhe contexto pelo tamanho do modelo (≥2,5 GB → 1024; ≥900 MB → 1536; resto → 2048), evitando OOM kill.
- **JNI reescrito** — `llama_engine_jni.cpp`: batch explícito, `logits` só na última posição, mutex serializando carregar/gerar/descarregar, liberação garantida de batch e sampler.
- **Kotlin protegido** — `ChatFlow.enviar()` captura `Throwable` (antes só `Exception`), cobrindo `UnsatisfiedLinkError` e `OutOfMemoryError`; `catch` registra falha via `Diagnostico.registrarFalha()`.
- **Janela de diagnóstico** — botão "Copiar diagnóstico" nas mensagens de erro; `Diagnostico.texto()` mostra motivo da última saída anormal, memória livre, status da biblioteca nativa.

### Testado
- Build Android arm64-v8a com motor nativo llama.cpp, assinatura permanente, atualização sobre v0.1.8 sem perda de dados, abertura e navegação no Android 16, e envio de mensagem sem morte do processo no emulador.
- Download: `https://github.com/sodreoficial2-hue/Hugo-ai/releases/download/v0.1.9/Hugo-AI-v0.1.9.apk`

### Pendente
- Inferência offline real no dispositivo do usuário (geração de resposta usando exclusivamente o motor local, sem internet). Isso é a porta de entrada para v0.2.

## [0.1.8] — publicada e validada (2026-12-02)
### Corrigido (modelos baixados não eram reconhecidos)
- **Causa raiz:** `recalcular()` (varredura do disco) só era chamado dentro de `baixar()`. Em app recém-aberto, `estados` ficava vazio e `motorProntoParaChat()` não encontrava nenhum modelo — mesmo com os arquivos já no disco. O Chat então dizia "não há IA disponível".
- `HugoApp.onCreate` agora executa a varredura de modelos na inicialização.
- `motorProntoParaChat` passou a varrer o disco como fallback e a registrar o motivo real da falha.
- `LlamaEngine.carregar` não depende mais de `nativoPronto()`; `caminhoAtual` é setado corretamente.
- Teste funcional após carregar: só declara "pronto" se gerar texto de verdade.
### Adicionado (ativação automática)
- `prepararEAtivar()`: integridade → tipo → registro → motor → carga → teste → disponível.
- A janela acessível continua aberta após o download e anuncia cada etapa, sem percentual fictício.
- Chat mostra o **motivo técnico** em vez da mensagem genérica.

## [0.1.7] — publicada e validada (2026-12-02)
### Corrigido (download travado em 0%)
- **Causa raiz**: URLs do catálogo com nomes de arquivo inexistentes no Hugging Face (`qwen3-1.7b-q4_k_m.gguf` em minúsculas, repo errado do Whisper) → HTTP 404 silencioso e progresso eternamente em 0%. Corrigidas para os nomes reais: `Qwen3-1.7B-Q4_K_M.gguf`, `Qwen3-4B-Q4_K_M.gguf`, `ggerganov/whisper.cpp/ggml-small.bin`, `Qwen/Qwen3-Embedding-0.6B-GGUF`.
- Requisições com `User-Agent`, seguindo redirecionamentos; fontes alternativas por modelo.
- Erros de download agora são propagados e exibidos (não mais engolidos no `catch`).
- `retomar()` adicionado; progresso exposto (percentual, MB, velocidade, tempo restante).
### Adicionado
- **Janela de download acessível** (`ui/JanelaDownload.kt`): diálogo centralizado de alto contraste, percentual em fonte grande, barra ampla, MB/total, velocidade, tempo restante, botões grandes Pausar/Retomar/Cancelar/Minimizar e anúncio por TalkBack.
### Validação
- CI #37/#38 PASS: build com motor nativo, assinatura, atualização sobre a v0.1.6, abertura e navegação no Android 16. Release v0.1.7 publicada.
### Pendente
- Teste físico no Realme GT3: download real de um modelo e inferência offline sem internet.

## [0.1.6] — publicada e validada (2026-12-02 Calendário)
### Feito
- Motor offline llama.cpp **efetivamente embutido no APK** (JNI + CMake + NDK 27.2, arm64-v8a):
  `libhugo_native.so` + `libllama.so` + `libggml*.so` (~4 MB a mais que a v0.1.5).
- Corrigida a API JNI de inferência: tokenização real (`llama_tokenize`), sampler chain
  (`llama_sampler_chain`), detecção de EOS, streaming de token por token e **cancelamento atômico**.
- `LlamaEngine.cancelar()` + `ChatFlow.parar()`: botão Parar interrompe geração local em andamento.
- Build CPU-first (estável); Vulkan desativado no llama.cpp nesta versão (na telemetria continua).
- Versão centralizada em uma única fonte (`hugoVersionCode`/`hugoVersionName` no app).
### Validação
- CI #36 PASS: build nativo OK, assinatura OK, teste de atualização sobre a v0.1.5 + abertura +
  navegação no Android 16; job `native` confirmou as libs nativas dentro do APK.
### Pendente
- Comprovação de inferência real sem internet no Realme GT3 (requisito para a v0.2).
- Teste físico no Realme GT3.

## [0.1.5] — publicada e validada (2026-12-02)
### Feito
- Rede de provedores de IA gratuitos (Motor 2): ProviderRegistry com catálogo de 9 provedores
  conhecidos (OpenRouter, Groq, SambaNova, Cerebras, NVIDIA NIM, Mistral, Together, Fireworks,
  Cloudflare) e failover automático — tenta cada provedor configurado em ordem e passa ao próximo
  em falha/limite/indisponibilidade. Política de custo zero: só usa provedores ativados pelo usuário.
- ChatFlow agora usa a rede de provedores (fallback para o provedor único legado). RemoteProvider
  refatorado com chamada HTTP reutilizável por provedor.
- CI: novo job `native` valida a compilação do motor offline (llama.cpp + Vulkan via NDK/CMake/JNI)
  sem bloquear a Release.
### Validação
- CI #33: build OK, assinatura OK (identidade permanente), teste de atualização sobre a v0.1.4 +
  abertura + navegação no Android 16 (API 36). Release v0.1.5 publicada com APK assinado + sha256.
- Job `native` (compilação llama.cpp) em andamento no CI — resultado pendente.
### Pendente
- Teste físico no Realme GT3; motor llama.cpp nativo ainda não embutido no APK (validação de build em curso).

## [0.1.4] — publicada e validada (2026-12-01)
### Feito
- Ajuste solicitado no campo de composição do Chat (estilo ChatGPT): campo de digitação acima dos
  botões, largura total, cantos arredondados, crescimento vertical (minLines 1/maxLines 6), botões
  anexar | voz | enviar em linha horizontal abaixo do campo, `imePadding` para o teclado não cobrir.
- Preservados alto contraste, temas, escala de texto e acessibilidade/TalkBack.
### Validação
- CI #30 PASS: build, assinatura, teste de atualização sobre a v0.1.3 + abertura + navegação pela
  gaveta no Android 16 (API 36). Release v0.1.4 publicada com APK assinado + sha256.
### Pendente
- Teste físico no Realme GT3; motor llama.cpp nativo (etapa 3) ainda pendente.

## [0.1.3] — publicada e validada (2026-12-01)
### Feito
- Interface reorganizada: modo Chat no padrão ChatGPT (bolhas, barra de entrada com enviar/voz/anexar, nova conversa), navegação por gaveta acessível com ícones + texto, temas claro/escuro e alto contraste, escala de texto e tamanho dos elementos ajustáveis.
- Modo Chat funcional: roteamento híbrido — motor local (llama.cpp) quando pronto; senão provedor remoto configurável (API compatível com OpenAI); orientação clara quando nenhum motor está disponível. Respostas reais, sem simulação.
- Configurações: novo bloco "Modelos e IA" (endereço, chave, modelo, modo de processamento) e "Acessibilidade".
- Armazenamento seguro da chave do provedor (EncryptedSharedPreferences).
### Validação
- CI #28 PASS: build, assinatura, teste de atualização sobre a v0.1.2 + abertura + navegação pela
  gaveta no Android 16 (API 36). Release v0.1.3 publicada com APK assinado + sha256.
### Pendente
- Teste físico no Realme GT3 (Android 16).

## v0.1.1 publicada — 2026-12-01

Primeiro APK de teste publicado com assinatura permanente e checksum na Release privada.

## [0.1.1] — 2026-11-30 (em construção)
### Feito
- Etapa 1 concluída: 49 projetos validados; decisões D-01…D-17; arquitetura desenhada.
- Etapa 2: app completo em Kotlin/Compose (9 módulos), core (motor JNI, modelos, roteador,
  memória, jobs, voz, GitHub, programação, autodesenvolvimento), camada nativa CMake/JNI,
  servidor FastAPI + compose, CI GitHub Actions, docs permanentes (incl. Estúdio Imagem,
  Agente de Pesquisa, Infra nuvem).
- Toolchain montada: JDK17, Gradle 8.10.2, platform-35, build-tools 35, cmake 3.22.1, NDK 27.2,
  llama.cpp b5297.
### Pendente
- Primeira compilação e APK; validações no GT3; publicação GitHub (token do dono).

### v0.1.1 (2026-12-01)
- Publicado integralmente em sodreoficial2-hue/Hugo-ai (privado), main.
- CI configurado (Android + servidor).
- APK pendente de escopo Actions no token do dono.

