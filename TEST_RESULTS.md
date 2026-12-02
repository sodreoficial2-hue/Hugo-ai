# Resultados de testes

## Validação da Release v0.1.9 — PASS (CI #41)

[E] Build Android OK (arm64-v8a, debug, motor nativo llama.cpp); assinatura apksigner OK; versionName=0.1.9.
[E] APK 63,9 MB com `libhugo_native.so`, `libllama.so` e `libggml*.so` em `lib/arm64-v8a`.
[E] Teste de fumaça Android 16 (API 36): base v0.1.8 → atualização para v0.1.9 → abertura → navegação → envio de mensagem com processo vivo ao final. PASS.
[G] Geração real de resposta pelo motor local: NÃO comprovada (exige teste físico no Realme GT3).
[G] O teste automatizado de envio usa o painel Programação; o Chat local ainda não tem teste próprio.

## Validação da Release v0.1.8 — PASS (CI #39)

[E] Build Android OK (arm64-v8a, debug, motor nativo llama.cpp); assinatura apksigner OK; versionName=0.1.8.
[E] Teste de fumaça Android 16 (API 36): base v0.1.7 → atualização para v0.1.8 → abertura → navegação. PASS.
[E] Varredura de modelos na inicialização compila e roda sem crash.
[G] Ativação do modelo e inferência offline no Realme GT3: NÃO testados (pendente de teste físico).
[G] SHA-256 do APK: ver ativo da release v0.1.8.

## Validação da Release v0.1.7 — PASS (CI #37/#38)

[E] Build Android OK (arm64-v8a, debug, motor nativo llama.cpp); assinatura apksigner OK; versionName=0.1.7.
[E] Job `native`: libhugo_native.so + libllama.so + libggml*.so presentes em lib/arm64-v8a.
[E] Teste de fumaça Android 16 (API 36): base v0.1.6 → atualização para v0.1.7 → abertura → navegação. PASS.
[E] Catálogo verificado contra as páginas oficiais do Hugging Face: nomes reais confirmados para
    Qwen3-4B, Qwen3-1.7B, Whisper Small e Qwen3-Embedding-0.6B.
[G] Download real de modelo e inferência offline no Realme GT3: NÃO testados (pendente).
[G] SHA-256 do APK: b2949d5fdb521acafa54d0ba0c8fb9a4f85a2841ad9b844aa96287e9f3fd7ef7

## Validação da Release v0.1.6 — PASS (CI #36)

[E] Build Android OK (arm64-v8a, debug) **com motor nativo llama.cpp** (NDK 27.2 + CMake 3.22.1).
[E] Assinatura apksigner OK; badging versionName=0.1.6 OK; minSdk 30 / targetSdk 35.
[E] Job `native`: libhugo_native.so, libllama.so, libggml*.so presentes em lib/arm64-v8a do APK.
[E] Teste de fumaça Android 16 (API 36): base v0.1.5 → atualização para v0.1.6 → abertura → navegação. PASS.
[G] Inferência real offline no Realme GT3 ainda NÃO comprovada (pendente de teste físico).
[G] SHA-256 do APK: 212b8afc90564a53f87ec88fa4cda4324991d73d0ab38cb8c7f4b9bcfd6e28f0

## Validação da Release v0.1.5 — PASS (CI #33)

[E] Build Android OK (arm64-v8a, debug); assinatura apksigner OK; badging versionName=0.1.5 OK.
[E] Teste de fumaça Android 16 (API 36): instalação da base v0.1.4 → atualização para v0.1.5 →
    abertura (Status: ok) → navegação pela gaveta até o módulo Programação → sem crash/ANR. PASS.
[E] Job `native` (compilação llama.cpp + Vulkan via NDK/CMake/JNI) em andamento no CI — pendente.
[G] Teste físico no Realme GT3 pendente. SHA-256 do APK: 8972321e6b430ef187cddce5300821c65137c9b6949c4db39a9fcd0783e0c79b.

## Validação da Release v0.1.4 — PASS (CI #30)

[E] Build Android OK (arm64-v8a, debug); assinatura apksigner OK; badging versionName=0.1.4 OK.
[E] Teste de fumaça Android 16 (API 36): instalação da base v0.1.3 → atualização para v0.1.4 →
    abertura (Status: ok) → navegação pela gaveta até o módulo Programação → sem crash/ANR. PASS.
[G] Teste físico no Realme GT3 pendente. SHA-256 do APK: 42ef85e7847fd901da61233f724d860248b7705a092d6c30247540767c232b41.

## Validação da Release v0.1.3 — PASS (CI #28)

[E] Build Android OK (arm64-v8a, debug); assinatura apksigner OK; badging versionName=0.1.3 OK.
[E] Teste de fumaça Android 16 (API 36): instalação da base v0.1.2 → atualização para v0.1.3 →
    abertura (Status: ok) → navegação pela gaveta até o módulo Programação → sem crash/ANR. PASS.
[G] Teste físico no Realme GT3 pendente. SHA-256 do APK: 9556f0aabe212ebafd279d15118cfea50da074c2decdc23b6f3ce5e22ae12d18.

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
