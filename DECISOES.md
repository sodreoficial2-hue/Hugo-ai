# Registro de decisões (ADR)

Formato curto: **D-n** — decisão — justificativa — alternativas.

## Etapa 1 (2026-11-30)

- **D-01 · Motor LLM local primário = llama.cpp (GGUF).** Maior ecossistema de modelos
  prontos (Qwen3, Gemma, Llama, Mistral; VLMs; embeddings), API C estável p/ JNI,
  Vulkan em Adreno. Alternativas: LiteRT-LM (mantida como 2º backend), MLC (validar).
- **D-02 · LiteRT-LM como 2º backend** para function calling e rota NPU
  (onnxruntime-qnn após o reorg. da org onnxruntime). Mesma interface `InferenceEngine`.
- **D-03 · App próprio em Kotlin/Jetpack Compose** (não fork do Google AI Edge Gallery).
  Motivo: controle total de acessibilidade e arquitetura modular; o Gallery serve de
  referência e de bateria de benchmark no GT3. Licença dele (Apache-2.0) permitiria fork,
  mas a dependência cresceria demais.
- **D-04 · Memória local-first em SQLite + sqlite-vec.** Zero serviço obrigatório externo;
  qdrant fica reservado para escala futura. Padrões de categorização inspirados em mem0.
- **D-05 · OpenHands como agente de programação principal** (servidor Docker com Agent
  Server REST+WS validado na doc oficial). `openhands-mobile` = referência de transporte
  apenas (cliente Expo de 3 stars, papel declarado de "segunda tela").
- **D-06 · ComfyUI = orquestrador de imagem no servidor** (GPL-3.0 isolada por processo,
  sem linkagem). SDXL + FLUX schnell (Apache-2.0); FLUX [dev] só para uso não-comercial
  até revisão. Real-ESRGAN arquivado → CodeFormer/GFPGAN no lugar.
- **D-07 · Wan 2.2 = vídeo primário; LTX-Video para iteração; HunyuanVideo suspenso**
  (licença própria Tencent, revisar). Vídeo longo por cenas + composição FFmpeg.
- **D-08 · demucs arquivado (2024-04): avaliar H-DEMucs/demucs v4 standalone em teste.**
  Essentia (AGPL) como processo isolado. basic-pitch + librosa locais/VPS.
- **D-09 · SearXNG próprio na VPS do dono** (AGPL isolada por processo) + crawl4ai para
  extração; MCP como padrão de extensão de ferramentas (sem acoplamento forte).
- **D-10 · Chrome do aparelho via Accessibility Service + MediaProjection**; navegador
  remoto via Playwright. As duas rotas têm capacidades diferentes e são expostas como
  ferramentas distintas ao Hugo Core.
- **D-11 · Sem limite comercial algum** (mensagens, créditos, duração, memória): o único
  teto é o hardware/contratos externos, reportado com transparência (custos reais na
  Central, limites financeiros definidos pelo dono).
- **D-12 · Núcleo de recuperação independente** (módulo `recovery` fora do escopo de
  escrita do agente): guarda permissões, chaves de assinatura, política de atualização e
  restore. Atualização autogerada só entra após CI verde + assinatura válida + aprovação.

## Pendentes de decisão

- P-01 · Variante exata do GT3 do dono (RAM 8/12 GB, Android atual) — confirma telemetria.
- P-02 · Modelo LLM "grande" do servidor (candidatos: Qwen3 32B/72B, DeepSeek, Mistral) —
  benchmark por tarefa (chat pesado, programação, visão) antes de fixar.
- P-03 · Piper vs sherpa-onnx TTS para voz do Hugo — teste cego de naturalidade/latência
  em pt-BR.
- P-04 · Sucessor do demucs — decisão após comparar em amostras reais.
