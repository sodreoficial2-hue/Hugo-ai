# Matriz técnica de avaliação — Etapa 1

Validação executada em **2026-11-30** via API do GitHub (dados brutos em `data/github_meta.json`).
Existência, licença SPDX, atividade, estrelas e status de arquivo foram conferidos um a um.
Estrelas medem adoção, não adequação; a decisão de cada linha é a última coluna.

## Notas de integridade encontradas na validação

1. `microsoft/onnxruntime` **não existe mais nesse endereço** (404): o projeto migrou para a
   organização dedicada `onnxruntime` (github.com/onnxruntime), que hoje inclui o
   `onnxruntime-qnn` (execution provider Qualcomm QAIRT/NPU).
2. `ggml-org/stable-diffusion.cpp` **mudou para `leejet/stable-diffusion.cpp`**.
3. `QwenLM/Qwen2.5-VL` **redireciona para `QwenLM/Qwen3-VL`** — o nome antigo foi substituído.
4. `facebookresearch/demucs` e `xinntao/Real-ESRGAN` estão **arquivados**;
   `cbarkinozer/pocket-agents-lab` está arquivado **sem licença**.
5. `shippopotamuslabs/enclave` (0 stars) e `OpenHands/openhands-mobile` (3 stars) são
   muito jovens: apenas referência, nunca dependência de estabilidade.
6. Licenças com restrição identificadas: **ComfyUI GPL-3.0**, **SearXNG AGPL-3.0**,
   **Essentia AGPL-3.0**, **HunyuanVideo licença própria**, **FLUX [dev] não-comercial**,
   FFmpeg LGPL/GPL conforme build. Todas são tratadas como **processos/serviços isolados**
   comunicando por API — sem linkagem com o aplicativo —, o que preserva o licenciamento
   do app e dos módulos Android.

| Projeto | Papel | Avaliação e decisão |
|---|---|---|
| `google-ai-edge/gallery` | Base/referência Android local | Usado como **referência arquitetural**, não como fork: gestão de modelos, benchmarks, LiteRT-LM, *on-device function calling* (FunctionGemma, ~270 M parâmetros, validado via docs oficiais). A interface do Hugo AI é própria (Jetpack Compose) com acessibilidade nativa; padrões do Gallery são reaproveitados nos testes de GT3.  
*(repositorio: 25,526 stars · Apache-2.0 · último push 2026-11-30)* |
| `shippopotamuslabs/enclave` | Referência IA híbrida | Projeto pequeno (0 stars, ativo, 0BSD). Serve apenas como referência de ponte local↔remoto; não há massa crítica para incorporar código. Arquitetura de roteamento própria no Hugo Core.  
*(repositorio: 0 stars · 0BSD · último push 2026-11-01)* |
| `Tiggy-Chan/omni-pocket` | Multimodal local em Android | Repositório válido e ativo, porém novo e pouco consolidado (36 stars). Inspira o pipeline local de geração (MNN/Vulkan); **nenhum resultado dele é presumido no GT3** — tudo passa por benchmark próprio antes de entrar em produção.  
*(repositorio: 36 stars · Apache-2.0 · último push 2026-11-29)* |
| `Aatricks/llmedge` | Biblioteca multimodal Android | Componentes experimentais (GPU, OCR, vídeo). Usado pontualmente onde suprir lacunas (ex.: OCR), nunca como motor principal.  
*(repositorio: 74 stars · Apache-2.0 · último push 2026-08-11)* |
| `a-ghorbani/pocketpal-ai` | UX conversacional mobile | Referência de UX: UI de chat, importação de modelos, personalização offline (MIT). Evita duplicar motor de inferência: o motor do Hugo AI é único.  
*(repositorio: 9,930 stars · MIT · último push 2026-11-30)* |
| `alibaba/MNN` | Motor de inferência | Candidato a aceleração de modelos de difusão locais no GT3 (Vulkan/OpenCL). Entra só se benchmark superar alternativa equivalente.  
*(repositorio: 16,666 stars · Apache-2.0 · último push 2026-11-30)* |
| `ggml-org/llama.cpp` | MOTOR LOCAL PRINCIPAL | Selecionado: maior ecossistema GGUF (LLM, VLM, embeddings), backends CPU/Vulkan, API C estável p/ JNI, `llama serve` compatível com OpenAI. MIT, altamente mantido.  
*(repositorio: 136,764 stars · MIT · último push 2026-11-30)* |
| `mlc-llm/mlc-llm` | Motor alternativo | Alternativa validada via benchmark; não incorporada na fase 1 (evitar dois motores de LLM ativos simultaneamente). |
| `google-ai-edge/LiteRT-LM` | MOTOR LOCAL SECUNDÁRIO | Validado: function calling no dispositivo e rota Qualcomm NPU (QNN/QAIRT) — relevante pois o reorg. do ONNX Runtime criou o EP dedicado `onnxruntime-qnn`. Incorporado como segundo backend atrás da mesma interface de motor.  
*(repositorio: 6,970 stars · Apache-2.0 · último push 2026-11-30)* |
| `microsoft/onnxruntime → org onnxruntime` | Execução EPs | **Reorganizado em 2026**: o repositório saiu da organização `microsoft` para a org dedicada `onnxruntime` (URL antiga dá 404). Inicialmente só via sherpa-onnx (STT/TTS); EP QNN em avaliação. |
| `pytorch/executorch` | Motor futuro | Avaliado; NÃO incorporado agora — terceira runtime LLM duplicaria trabalho. Revisitar para rede multimodal futura.  
*(repositorio: 5,202 stars · NOASSERTION · último push 2026-11-30)* |
| `OpenHands/OpenHands` | AGENTE DE PROGRAMAÇÃO PRINCIPAL | Servidor Docker com Agent Server (REST + WebSocket, streams de eventos validados na doc oficial). Integração principal do Modo Programação; aceita múltiplos backends de LLM.  
*(repositorio: 94,623 stars · MIT · último push 2026-11-30)* |
| `OpenHands/software-agent-sdk` | SDK de agentes | Usado para automatizar tarefas programáticas do agente (scripting, testes).  
*(repositorio: 1,438 stars · MIT · último push 2026-11-30)* |
| `OpenHands/openhands-mobile` | Referência de transporte | Cliente Expo muito jovem (3 stars, último push 2026-09). **Apesar do nome, seu papel declarado é 'segunda tela'**, não servidor. Só servem seus padrões de WebSocket/credenciais.  
*(repositorio: 3 stars · MIT · último push 2026-09-17)* |
| `anomalyco/opencode` | Agente complementaar | Candidato a agente alternativo (TUI/headless) no VPS e via Termux; arquitetura permite alternar agentes sem tocar no Hugo AI.  
*(repositorio: 230,219 stars · MIT · último push 2026-11-30)* |
| `Aider-AI/aider` | Agente CLI | Útil para sessões interativas de correção no VPS; menor prioridade que OpenHands (último push 2026-05).  
*(repositorio: 50,323 stars · Apache-2.0 · último push 2026-05-22)* |
| `termux/termux-app` | Ambiente local | Terminal + toolchain local no aparelho para compilação leve e rodar agentes CLI autorizados. BSD-3 (NOASSERTION = múltiplos arquivos).  
*(repositorio: 66,055 stars · NOASSERTION · último push 2026-11-05)* |
| `browser-use/browser-use` | Automação web remota | No servidor, sobre Playwright/Chromium headless: navegação autônoma, formulários, downloads, multi-etapas.  
*(repositorio: 122,409 stars · MIT · último push 2026-11-30)* |
| `microsoft/playwright` | Driver de navegador | Base do navegador remoto. Para o Chrome **no aparelho**, o caminho é Accessibility Service + MediaProjection — capacidades diferentes, tratadas separadamente (seção 10 do briefing).  
*(repositorio: 101,415 stars · Apache-2.0 · último push 2026-11-30)* |
| `TencentQQGYLab/AppAgent` | Referência agent Android | **Estagnado (último push 2025-03)**: vale como referência de planejamento VLA para telas, não como dependência.  
*(repositorio: 6,926 stars · MIT · último push 2025-03-19)* |
| `openatx/uiautomator2` | Ferramenta ADB | Somente em ambientes compatíveis/autorizados (Termux com adb, desenvolvimento). Não é a rota primária em produção no GT3.  
*(repositorio: 8,553 stars · MIT · último push 2026-11-30)* |
| `appium/appium` | Automação/testes | Candidato para suíte de automação de testes em servidor contra o app (seção 27).  
*(repositorio: 22,279 stars · Apache-2.0 · último push 2026-11-30)* |
| `cbarkinozer/pocket-agents-lab` | Labs de agentes | Repositório **arquivado sem licença declarada** — referenciável, não incorporável.  
*(repositorio: 0 stars · None · último push 2026-11-20)* |
| `ggml-org/whisper.cpp` | STT LOCAL | Selecionado: reconhecimento offline, modelo `small` (fallback `base`) em pt-BR, CPU do GT3 roda em tempo real com folga estimada (validar em teste).  
*(repositorio: 55,705 stars · MIT · último push 2026-11-30)* |
| `k2-fsa/sherpa-onnx` | STT/TTS alternativo | Backup com mais idiomas e API C limpa; também é a porta para o EP QNN do novo org onnxruntime se NPU for confirmada em ganho real.  
*(repositorio: 16,338 stars · Apache-2.0 · último push 2026-11-30)* |
| `Comfy-Org/ComfyUI` | ORQUESTRADOR DE IMAGEM NO SERVIDOR | Rodado como serviço isolado (API HTTP) — licença **GPL-3.0** isolada por processo, sem linkagem com o app.  
*(repositorio: 149,364 stars · GPL-3.0 · último push 2026-11-30)* |
| `huggingface/diffusers` | Modelos Python | Base p/ carregar modelos de difusão/VLM no servidor e p/ scripts de treino LoRA.  
*(repositorio: 34,992 stars · Apache-2.0 · último push 2026-11-30)* |
| `ggml-org/stable-diffusion.cpp → leejet/` | Difusão local C++ | **Movido para `leejet/stable-diffusion.cpp`** (URL antiga 404). Puro C++, suporta SD/Flux/Wan, API muda frequentemente: candidato a rascunho de imagem no aparelho, em fase experimental. |
| `black-forest-labs/flux` | Modelos FLUX.1 | `schnell` (Apache-2.0) liberado; `[dev]` é **não-comercial** — uso comercial exige revisão por modelo. No servidor, via ComfyUI.  
*(repositorio: 26,091 stars · Apache-2.0 · último push 2025-07-31)* |
| `xinntao/Real-ESRGAN` | Upscaling | **Arquivado (2024-08)**: substituído no pipeline por CodeFormer/GFPGAN dentro do ComfyUI.  
*(repositorio: 37,796 stars · BSD-3-Clause · último push 2024-08-06)* |
| `Wan-Video/Wan2.1` | Vídeo (servidor) | Apache-2.0. Fallback de vídeo; Wan 2.2 é o primário.  
*(repositorio: 17,531 stars · Apache-2.0 · último push 2026-03-05)* |
| `Wan-Video/Wan2.2` | VÍDEO PRIMÁRIO (servidor) | Texto/imagem→vídeo, melhor qualidade atual entre candidatos abertos. Requer GPU (A10G/4090+); rodado sob demanda.  
*(repositorio: 19,053 stars · Apache-2.0 · último push 2026-09-21)* |
| `Lightricks/LTX-Video` | Vídeo rápido | Iteração rápida de cenas/estudos de movimento antes de renderizar Wan (Apache-2.0).  
*(repositorio: 11,547 stars · Apache-2.0 · último push 2026-11-02)* |
| `Tencent-Hunyuan/HunyuanVideo` | Vídeo (candidato) | Licença própria Tencent — avaliar cláusulas comerciais antes de usar em produção. Candidato secundário, não selecionado ainda.  
*(repositorio: 12,850 stars · NOASSERTION · último push 2026-10-08)* |
| `FFmpeg/FFmpeg` | Pós-processamento | Render final, narração, legendas, mixagem, exportação. Licença LGPL/GPL por build — escolher build LGPL quando o uso for utilitário (subprocesso).  
*(repositorio: 68,531 stars · NOASSERTION · último push 2026-11-30)* |
| `asg017/sqlite-vec` | MEMÓRIA LOCAL | Selecionado: busca vetorial dentro do SQLite do app — memória local-first, zero serviços externos.  
*(repositorio: 8,290 stars · Apache-2.0 · último push 2026-05-18)* |
| `qdrant/qdrant` | Busca vetorial remota | Reservado p/ escala futura (milhares de milhares de chunks ou multi-dispositivo). Não inicia instalado.  
*(repositorio: 35,799 stars · Apache-2.0 · último push 2026-11-30)* |
| `mem0ai/mem0` | Arquitetura de memória | Padrões de memória semântica por serviço (fatos, preferências, episódios) adaptados para o módulo local do Hugo AI.  
*(repositorio: 69,730 stars · Apache-2.0 · último push 2026-11-27)* |
| `letta-ai/letta` | Memória agêntica | Referência (stateful agent + memgpt); não incorporado na fase 1.  
*(repositorio: 25,600 stars · Apache-2.0 · último push 2026-10-18)* |
| `unslothai/unsloth` | Treino LoRA | Uso eventual p/ especializações do modelo (ex.: estilo musical do usuário) em GPU nuvem, com autorização.  
*(repositorio: 80,551 stars · Apache-2.0 · último push 2026-11-30)* |
| `huggingface/peft` | Treino LoRA | Alternativa/candidata a unsloth; escolha no momento do primeiro treino real.  
*(repositorio: 21,934 stars · Apache-2.0 · último push 2026-11-27)* |
| `QwenLM/Qwen3` | MODELOS DE LINGUAGEM | Família Qwen3 (0.6B→235B, MoE): candidatos a conversação/programação/raciocínio. Seleção final por benchmark real no GT3 + servidor (tarefa pendente).  
*(repositorio: 27,782 stars · None · último push 2026-01-09)* |
| `QwenLM/Qwen3-VL (ex-Qwen2.5-VL)` | MODELO DE VISÃO | **O repo `Qwen2.5-VL` redireciona para `Qwen3-VL`** (20 k stars, Apache-2.0). Versões pequenas (2–4 B) rodáveis local em GGUF; versões médias no servidor. |
| `searxng/searxng` | Pesquisa na internet | Instância própria na VPS do usuário (**AGPL-3.0** — isolada como serviço separado, consulta por HTTP). Sem metadados de terceiros coletados pela gente.  
*(repositorio: 40,045 stars · AGPL-3.0 · último push 2026-11-30)* |
| `unclecode/crawl4ai` | Extração de páginas | Conversão de página→texto estruturado p/ pesquisa aprofundada, integrado ao pipeline de pesquisa com citações verificáveis.  
*(repositorio: 88,182 stars · Apache-2.0 · último push 2026-11-30)* |
| `librosa/librosa` | Análise musical | Ferramenta padrão para análise de áudio (tempo, energia, espectrogramas) no módulo musical. ISC.  
*(repositorio: 9,283 stars · ISC · último push 2026-11-30)* |
| `MTG/essentia` | Análise acústica | **AGPL-3.0** — rodado como processo/serviço isolado na VPS (chaves, acordes, análise harmônica).  
*(repositorio: 3,826 stars · AGPL-3.0 · último push 2026-11-18)* |
| `facebookresearch/demucs` | Separação de fontes | **Arquivado 2024-04** pelo Facebook Research: avaliar sucessores (H-DEMucs / demucs v4 standalone) em teste; nenhum compromisso agora.  
*(repositorio: 10,432 stars · MIT · último push 2024-04-24, arquivado)* |
| `spotify/basic-pitch` | Transcrição MIDI | Transcrição pitch→MIDI via ONNX, barata de rodar no aparelho/VPS. Apache-2.0.  
*(repositorio: 6,145 stars · Apache-2.0 · último push 2025-11-13)* |

## Seleção consolidada (resumo das decisões)

- **LLM local:** llama.cpp (primário, GGUF) + LiteRT-LM (NPU QNN/function calling) atrás da mesma interface.
- **Visão local:** Qwen3-VL pequeno em GGUF; visão pesada no servidor.
- **STT/TTS local:** whisper.cpp (pt-BR) + Piper (proposto, pt_BR, baixa latência).
- **Embeddings/RAG local:** embedding pequeno via llama.cpp + SQLite (sqlite-vec).
- **Programação:** OpenHands (servidor Docker) + OpenCode/Aider alternativos; Termux local.
- **Web:** Browser Use + Playwright (remoto); Accessibility Service (Chrome do aparelho).
- **Imagem:** ComfyUI no servidor (SDXL/FLUX schnell, CodeFormer); rascunho local p/ validação.
- **Vídeo:** Wan 2.2 primário + LTX-Video para iteração; render/finalização FFmpeg.
- **Musical:** librosa + basic-pitch locais; Essentia e Demucs(-sucessor) na VPS.
- **Pesquisa:** SearXNG próprio + crawl4ai + MCP p/ extensibilidade.
