# Resultados de testes

## v0.1.3 — em validação (CI)

Interface reorganizada e modo Chat funcional com provedor remoto configurável implementados.
Validação pendente: build no GitHub Actions + teste de atualização/abertura/navegação no
emulador Android 16 + teste físico no Realme GT3. Nada é considerado concluído sem esta evidência.

## Validação da Release v0.1.1

Actions 46692052601: artefato de origem conferido, assinatura verificada com apksigner, ZIP íntegro e download da Release idêntico byte a byte. SHA-256 `9f78ccc24dcd381ca34cdd88d2e152c07fb33f471351f12ea833d82bd0c6f988`. Sem testes unitários nos módulos app e core (NO-SOURCE). Emulador API 35 não ficou disponível ao ADB no prazo; instalação e abertura pendentes, inclusive no GT3.

Regras: cada entrada tem data, ambiente (**[E]** emulador/sandbox, **[V]** VPS, **[G]** GT3
físico), comando/artefato e resultado. Falha registrada é resultado também.

| Data | Ambiente | Item | Resultado |
|---|---|---|---|
| 2026-11-30 | [E] sandbox | Validação de existência/atividade/licença dos 49 repositórios-candidato via API GitHub | ✅ 47 OK; 2 repos movidos identificados (onnxruntime→org `onnxruntime`; stable-diffusion.cpp→`leejet/`); `Qwen2.5-VL` redireciona p/ `Qwen3-VL`; 3 arquivados sinalizados |
| 2026-11-30 | [E] sandbox | Verificação de function calling on-device (LiteRT-LM/Gallery) | ✅ documentado oficialmente (FunctionGemma ~270M; ToolSet Kotlin) |
| 2026-11-30 | [E] sandbox | Transporte OpenHands (REST+WS, streams de eventos) | ✅ confirmado na doc oficial; cliente mobile = referência só |
| 2026-11-30 | [E] sandbox | Build do app no emulador | ⏳ pendente (esqueleto criado, ainda não compilado — SDK Android no ambiente de build) |
| 2026-11-30 | [G] GT3 | Qualquer item | ⏳ aparelho ainda não disponível neste ambiente; nenhuma medição de perf/RAM/temp feita |

## Estimativas NÃO verificadas (uso interno, jamais promessa)
- LLM 7–8B Q4 no GT3: faixa esperada ~15–30 tok/s (CPU big-core); >30 com Vulkan — validar.
- whisper small pt-BR: tempo real confortável em CPU moderna — validar em gravações reais.
- SDXL local (rascunho, 512 px): viável em Adreno 730 com Vulkan, lento — validar.
- Vídeo: 100% servidor na fase atual.


## v0.1.2 — inicialização no Android 16

O Logcat da v0.1.1 registrou exceção SQLite em JobStore ao executar PRAGMA journal_mode=WAL via execSQL durante a criação do aplicativo. A correção usa enableWriteAheadLogging e adia a inicialização de serviços. Na execução 46701198731, o emulador API 36 aceitou a atualização sobre a v0.1.1, abriu a tela principal e respondeu ao toque em Programação sem exceção fatal ou ANR do aplicativo. Teste físico no Realme GT3 pendente. Release v0.1.2, versionCode 2. SHA-256 do APK: 7892a194f46b84428d1fc9f4e067408e5b1b7d3212816200178f7daaab4db82d.
