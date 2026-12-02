# Changelog

## [0.1.9] — publicada (2026-12-02)
### Corrigido (Chat encerrava o app ao enviar mensagem)
- **Motor nativo reescrito:** o laço de geração usava `llama_batch_get_one` reaproveitado de forma
  inválida (sem logits marcados e sem posições por token), o que levava a SIGSEGV na inferência.
  Agora usa `llama_batch` explícito, `logits` só na última posição do prompt, `pos`/`seq_id`
  por token, `llama_sampler_accept` e liberação garantida do batch e do sampler.
- **Concorrência:** `std::mutex` serializa carregar/descarregar/gerar (antes havia
  use-after-free se o modelo fosse descarregado durante a geração).
- **Memória (provável causa do app "sumir"):** contexto era fixo em 4096 → KV cache grande e
  processo morto por OOM. Agora o contexto é escolhido pelo tamanho do modelo
  (≥2,5 GB → 1024; ≥900 MB → 1536; resto → 2048) com queda progressiva.
- **Erros nativos:** `ChatFlow` captura `Throwable` (antes só `Exception`), cobrindo
  `UnsatisfiedLinkError` e `OutOfMemoryError`.
- **Build:** erro de compilação corrigido (`Diagnostico.texto` não existia).
- **CI:** passa a clonar o llama.cpp se ausente e o CMake agora **falha** se o motor não estiver
  presente (antes gerava APK sem motor em silêncio). Teste de fumaça passou a enviar uma mensagem
  e a exigir que o processo continue vivo (detecta crash nativo e OOM).
- **Diagnóstico acessível:** novo botão **"Copiar diagnóstico"** nas mensagens de erro
  (aparelho, Android, ABI, memória livre, biblioteca nativa e última saída anormal via
  `ApplicationExitInfo`), sem expor credenciais.

### Pendente
- Inferência offline real no Realme GT3 ainda **não comprovada** (teste físico).
- Teste automatizado de envio cobre o painel Programação; o Chat local precisa de teste próprio.

## [0.1.8] — publicada e validada (2026-12-02)
### Corrigido (modelos baixados não eram reconhecidos)
- **Causa raiz:** `recalcular()` (varredura do disco) só era chamado dentro de `baixar()`.
  Em app recém-aberto, `estados` ficava vazio e `motorProntoParaChat()` não encontrava nenhum
  modelo — mesmo com os arquivos já no disco. O Chat então dizia "não há IA disponível".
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
- **Causa raiz**: URLs do catálogo com nomes de arquivo inexistentes no Hugging Face
  (`qwen3-1.7b-q4_k_m.gguf` em minúsculas, repo errado do Whisper) → HTTP 404 silencioso e progresso
  eternamente em 0%. Corrigidas para os nomes reais: `Qwen3-1.7B-Q4_K_M.gguf`, `Qwen3-4B-Q4_K_M.gguf`,
  `ggerganov/whisper.cpp/ggml-small.bin`, `Qwen/Qwen3-Embedding-0.6B-GGUF`.
- Requisições com `User-Agent`, seguindo redirecionamentos; fontes alternativas por modelo.
- Erros de download agora são propagados e exibidos (não mais engolidos no `catch`).
- `retomar()` adicionado; progresso exposto (percentual, MB, velocidade, tempo restante).
### Adicionado
- **Janela de download acessível** (`ui/JanelaDownload.kt`): diálogo centralizado de alto contraste,
  percentual em fonte grande, barra ampla, MB/total, velocidade, tempo restante, botões grandes
  Pausar/Retomar/Cancelar/Minimizar e anúncio por TalkBack.
### Validação
- CI #37/#38 PASS: build com motor nativo, assinatura, atualização sobre a v0.1.6, abertura e
  navegação no Android 16. Release v0.1.7 publicada.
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
