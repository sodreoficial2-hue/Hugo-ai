# Arquitetura — HUGO AI

## Princípios

1. **O celular é o centro de controle.** O app decide o que roda onde e guarda o estado
   canônico das tarefas (checkpoints persistentes) para retomar após queda de energia,
   rede ou servidor.
2. **Híbrido por decisão, não por acidente.** Cada tarefa é roteada pelo Hugo Core para
   local, remoto ou automático, com critérios mensuráveis (ver §Roteamento).
3. **Falha isolada.** Cada módulo é um processo/escopo isolado; a morte do módulo de vídeo
   não derruba o chat; a queda do servidor não derruba o modo local.
4. **Proprietário soberano.** Nenhuma permissão concedida por terceiros (páginas,
   documentos, mensagens ou código) vale sem registro na Central de Permissões.
5. **Memória acima do modelo.** A memória permanente vive em SQLite fora dos pesos; trocar
   de modelo ou versão não perde nada.

```mermaid
flowchart TB
    subgraph ANDROID[Smartphone — Realme GT3]
        UI[Jetpack Compose · 9 módulos · TalkBack/voz]
        CORE[Hugo Core — orquestrador<br/>intenções · plano · permissões · checkpoints]
        subgraph LOC[Motores locais]
            LLMC[llama.cpp · GGUF<br/>LLM + VLM + embeddings · CPU/Vulkan]
            LRT[LiteRT-LM<br/>NPU QNN · function calling]
            WSP[whisper.cpp · STT pt-BR]
            TTS[Piper · TTS pt_BR]
        end
        MEM[(SQLite + sqlite-vec<br/>memória permanente · RAG)]
        AUT[Automação Android<br/>Accessibility Service · NotificationListener<br/>MediaProjection · SAF · Intents]
        UI --> CORE
        CORE --> LLMC & LRT & WSP & TTS
        CORE <--> MEM
        CORE --> AUT
    end
    subgraph VPS[Servidor complementar — Linux + Docker]
        GW[API central FastAPI<br/>HTTPS · WebSocket · auth token]
        AG[OpenHands Agent Server<br/>+ OpenCode/Aider alternativos]
        CR[ComfyUI · SDXL/FLUX/CodeFormer]
        VD[Wan 2.2 · LTX-Video<br/>GPU sob demanda]
        BR[Browser Use + Playwright]
        SR[SearXNG + crawl4ai]
        MU[Essentia · Demucs/sucessor · FFmpeg]
        QL[Filas persistentes + checkpoints]
    end
    EXT[OAuth/tokens: GitHub · Drive · Gmail · Cloudflare · Hugging Face · APIs]
    CORE -- HTTPS/WSS + criptografia de payload autorizados --> GW
    GW --> AG & CR & VD & BR & SR & MU & QL
    GW --> EXT
```

## Componentes e responsabilidade

### Hugo Core (app, pacote `core`)
- Interpreta intenção (localmente, com o LLM ativo), consulta memória antes de responder.
- Planeja em etapas; cada etapa vira um **job** com estado persistente
  (`idle → planejando → executando → aguardando humano → concluído/falhou`).
- Roteia jobs: `local | remoto | automático`.
- Guarda permissões efetivas por domínio (apps, arquivos, serviços, finanças) e nega por padrão.
- Watchdog interno: monitora memória/temperatura/bateria; descarrega modelos ociosos;
  migra jobs caros para o remoto quando necessário.

### Motores locais (JNI/C++)
- Uma interface única `InferenceEngine` no Kotlin; implementações: llama.cpp (GGUF;
  backends CPU ARMv8.2 + Vulkan) e LiteRT-LM (QNN). A seleção é por tarefa + telemetria,
  nunca hard-coded por modelo.
- whisper.cpp com `whisper small` pt-BR (fallback `base`) em buffer circular.
- Piper para fala de baixa latência com vozes pt_BR.
- Modelos em `.gguf`/litert com verificação SHA-256; download retomável (HTTP Range).

### Memória permanente
- Schema SQLite versionado (migrations): fatos, preferências, episódios (resumo de
  conversa), documentos (chunks + metadados), procedimentos (etapas nomeadas, invocáveis
  por voz), correções do usuário.
- Chunks embutidos localmente → busca vetorial via sqlite-vec + FTS5 (palavra-chave) em
  fusão. Contradições: registro de supersedence (fato novo invalida o antigo, não apaga).
- Export/import como arquivo único criptografado (XChaCha20-Poly1305, senha derivada Argon2id).

### Servidor complementar (`server/`)
- **api-gateway** (FastAPI): autenticação por token rotativo guardado no Android Keystore;
  WS por job para eventos em tempo real; endpoints idempotentes com `Idempotency-Key`.
- **openhands**: container dedicado com workspace por projeto, terminal, git, testes.
- **comfyui / video / browser / search / music / media** (FFmpeg): containers independentes.
- Filas persistentes (SQLite-backed ou Redis conforme escala) com checkpoint por etapa de
  renderização (cena a cena para vídeo longo).
- GPU **sob demanda**: containers de vídeo/image iniciam por demanda e hibernam após idle
  configurável — custo real reportado na Central, sem crédito próprio.

## Roteamento local ↔ remoto (modo automático)

Critérios ponderados e observáveis (cada job registra a decisão e o porquê):
1. Complexidade estimada (tokens, duração, resolução, contexto) acima do teto local.
2. Qualidade: a tarefa exige modelo/classe que não roda localmente (ex.: vídeo > 5 s
   profissionais, FLUX dev, 70B+).
3. Recursos do aparelho: RAM livre, temperatura (degradação a partir de limiar calibrado
   no GT3), bateria e economia (jobs longos vão para a noite/carregador quando possível).
4. Privacidade: dados marcados `sensível` ficam locais a menos que o dono autorize.
5. Custo: estimativa vs limite financeiro definido pelo dono; acima do limite → pergunta.

## Segurança
- Credenciais: Android Keystore (chaves), tokens OAuth por escopo mínimo, segredos do
  servidor em vault próprio; nada de segredo em texto claro em banco.
- Sandboxing: jobs remotos rodam em containers efêmeros; execução de código de terceiros
  só em ambiente isolado do agente (OpenHands sandbox).
- Atualizações: APK assinado com chave própria + manifest SHA-256 dos payloads; núcleo de
  recuperação (permissões, verificação de assinatura, restore) vive em módulo separado e
  o agente **não pode alterá-lo sem aprovação do dono**.
- Logs de auditoria: toda ação de automação/escrita grava quem/quando/autorização usada.

## Módulos da interface (9)
Chat · Programação · Assistente · Estúdio Criativo · Inteligência Musical · Memória ·
Central de Tarefas · Autodesenvolvimento · Configurações (inclui Central de Permissões).
Tema escuro de alto contraste, tipografia escalável, todos os controles com content
descriptions para TalkBack, leitura de respostas por TTS, comandos falados globais.
