# Resultados de testes

Convenção: [E] = evidência verificável (CI, API do GitHub, símbolos no binário). [G] = lacuna real,
não comprovado.

## Validação da Release v0.1.12 — PASS (CI #46)

[E] **Correção da ponte JNI** — causa do Chat não responder.
    `java.lang.UnsatisfiedLinkError: No implementation found for long
    br.drael.hugo.core.engine.LlamaEngine.nativoCarregar(java.lang.String, int)`
    O C++ exportava `Java_..._LlamaEngine_00024Companion_nativoCarregar` (companion inexistente:
    o objeto se chama `Native`), enquanto o ART procura `Java_..._LlamaEngine_nativoCarregar`
    porque `@JvmStatic` gera o método nativo na classe externa. Nenhum símbolo batia.
[E] Correção: `RegisterNatives` em `JNI_OnLoad` (registra em `LlamaEngine` e `LlamaEngine$Native`,
    e em `HwProbe` e `HwProbe$Native`) + símbolos exportados com os dois nomes possíveis.
[E] CI confere os símbolos no `.so` **extraído do APK** com `llvm-nm -D`: `JNI_OnLoad`,
    `..._LlamaEngine_nativoCarregar/Descarregar/Pronto/Cancelar/Completar`, `..._HwProbe_vulkanInfo`.
[E] APK agora inclui `x86_64` além de `arm64-v8a` — o emulador do CI (x86_64) passou a conseguir
    carregar `libhugo_native.so`. Antes o teste de fumaça nunca exercitava o motor nativo.
[E] Autoteste `AutotesteJni` invoca `nativoPronto()`, `nativoCarregar()` (caminho inexistente),
    `nativoDescarregar()` e `nativoCancelar()` na inicialização e grava `HUGO_SELFTEST jni=OK`.
[E] O teste de fumaça **exige** `jni=OK` no logcat; sem isso o job falha.
[E] A release só é criada pelo job `publish`, que roda **depois** de `android` e do emulador.
    Logo, a publicação da v0.1.12 implica que o autoteste JNI passou no emulador.
[E] Release publicada: asset `state=uploaded`, 68.267.752 bytes,
    sha256 `0a4490d633f723b20f9d8bfbe81b1d44d7b227b3c8fb45110e3fd5c40a0224c4`.
[G] **Inferência real com modelo GGUF** (gerar tokens de verdade e exibir no Chat): NÃO comprovada
    neste ambiente. O autoteste prova que os símbolos nativos são resolvidos e executados, mas não
    que um modelo carrega e gera texto. Isso exige o teste no Realme GT3 (ou um modelo no emulador).

## Validação da Release v0.1.11 — PASS (CI #45)

[E] Build Android OK (arm64-v8a, motor nativo llama.cpp); assinatura apksigner OK; versionName=0.1.11.
[E] APK 63.970.538 bytes · sha256 `a5655e4278e3888770410d6e1d6422785da4943547ff075ba2ae113260f1c6f0`.
[E] O passo "Publica e confere o APK da Release" baixou o APK publicado e comparou com `cmp`.
[E] Diagnóstico completo implementado (tipo de exceção, stack trace, thread, etapa, modelo, memória).
[G] Geração real de resposta pelo motor local: NÃO comprovada — e o diagnóstico do dispositivo
    mostrou que falhava antes disso, com `UnsatisfiedLinkError` na ponte JNI.

## v0.1.10 — NUNCA PUBLICADA (CI #42, #43, #44 = failure)

[E] Não existe release v0.1.10. Não existe tag v0.1.10.
[E] CI #42 falhou por erro de compilação: `Diagnostico` estava no módulo `app` e era usado pelo
    módulo `core` (dependência invertida — `core` não enxerga `app`).
[E] CI #43 e #44 falharam por erro de sintaxe: bloco de texto inválido colado no fim de
    `ChatFlow.kt` (linha 115, "Expecting a top level declaration").
[E] Registros anteriores que afirmaram "v0.1.10 PASS (CI #42)" e reutilizaram o sha256 da v0.1.9
    estavam **incorretos**. Corrigido aqui.

## Validação da Release v0.1.9 — PASS (CI #41)

[E] Build Android OK (arm64-v8a, debug, motor nativo llama.cpp); assinatura apksigner OK; versionName=0.1.9.
[E] APK 63,9 MB com `libhugo_native.so`, `libllama.so` e `libggml*.so` em `lib/arm64-v8a`.
[E] Teste de fumaça Android 16 (API 36): base v0.1.8 → atualização para v0.1.9 → abertura → navegação.
[G] Geração real de resposta pelo motor local: NÃO comprovada.
[G] O teste de fumaça rodava em emulador x86_64 com APK só arm64-v8a: a biblioteca nativa nunca era
    carregada, então a ponte JNI jamais foi exercitada. Foi o que permitiu o `UnsatisfiedLinkError`
    passar por 4 versões.

## Validação da Release v0.1.8 — PASS (CI #39)

[E] Build Android OK (arm64-v8a, debug, motor nativo llama.cpp); assinatura apksigner OK; versionName=0.1.8.
[E] Teste de fumaça Android 16 (API 36): base v0.1.7 → atualização para v0.1.8 → abertura → navegação.
[G] Ativação automática dos modelos já baixados: NÃO testada.

## Validação da Release v0.1.7 — PASS (CI #37/#38)

[E] Build Android OK (arm64-v8a, motor nativo llama.cpp); assinatura apksigner OK; versionName=0.1.7.
[E] Teste de fumaça Android 16 (API 36): abertura → navegação. PASS.
[G] Inferência offline real: NÃO testada.

## Validação da Release v0.1.6 — PASS (CI #36)

[E] Build Android OK (arm64-v8a, motor nativo llama.cpp); assinatura apksigner OK; versionName=0.1.6.
[E] APK 63,9 MB com `libhugo_native.so`, `libllama.so` e `libggml*.so` em `lib/arm64-v8a`.
[E] Job `native` confirmou as libs nativas dentro do APK.
[G] Inferência offline real: NÃO testada.

## Validação da Release v0.1.5 — PASS (CI #33)

[E] Build Android OK; assinatura apksigner OK; versionName=0.1.5. APK 59,8 MB.
[E] Rede de provedores gratuitos com failover automático.
[G] Inferência offline real: NÃO testada (motor ainda não embutido no APK nesta versão).
