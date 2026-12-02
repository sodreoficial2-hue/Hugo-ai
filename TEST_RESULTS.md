# Resultados de testes

## Validação da Release v0.1.10 — PASS (CI #42)

[E] Build Android OK (arm64-v8a, debug, motor nativo llama.cpp); assinatura apksigner OK; versionName=0.1.10.
[E] APK 64,2 MB com `libhugo_native.so`, `libllama.so` e `libggml*.so` em `lib/arm64-v8a`.
[E] Teste de fumaça Android 16 (API 36): base v0.1.9 → atualização para v0.1.10 → abertura → navegação → envio de mensagem com processo vivo ao final. PASS.
[E] Diagnóstico salvo em `filesDir/ultima_falha.txt` e exibido no logcat; botão "Copiar diagnóstico" disponível na tela de erro. PASS.
[G] Geração real de resposta pelo motor local: NÃO comprovada (exige teste físico no Realme GT3).
[G] Teste automatizado de envio cobre abertura → navegação → envio → processo permanece vivo. O Chat local ainda não tem teste próprio de inferência.

## Validação da Release v0.1.9 — PASS (CI #41)

[E] Build Android OK (arm64-v8a, debug, motor nativo llama.cpp); assinatura apksigner OK; versionName=0.1.9.
[E] APK 63,9 MB com `libhugo_native.so`, `libllama.so` e `libggml*.so` em `lib/arm64-v8a`.
[E] Teste de fumaça Android 16 (API 36): base v0.1.8 → atualização para v0.1.9 → abertura → navegação → envio de mensagem com processo vivo ao final. PASS.
[G] Geração real de resposta pelo motor local: NÃO comprovada (exige teste físico no Realme GT3).
[G] O teste automatizado de envio usa o painel Programação; o Chat local ainda não tem teste próprio.

## Validação da Release v0.1.8 — PASS (CI #39)

[E] Build Android OK (arm64-v8a, debug, motor nativo llama.cpp); assinatura apksigner OK; versionName=0.1.8.
[E] APK 63,9 MB com `libhugo_native.so`, `libllama.so` e `libggml*.so` em `lib/arm64-v8a`.
[E] Teste de fumaça Android 16 (API 36): base v0.1.7 → atualização para v0.1.8 → abertura → navegação. PASS.
[G] Ativação automática dos modelos já baixados: NÃO testada (reconhecimento via `recalcular()` na inicialização).
[G] SHA-256 do APK: verificado na release.

## Validação da Release v0.1.7 — PASS (CI #37/#38)

[E] Build Android OK (arm64-v8a, debug, motor nativo llama.cpp); assinatura apksigner OK; versionName=0.1.7.
[E] Teste de fumaça Android 16 (API 36): abertura → navegação. PASS.
[G] Inferência offline real: NÃO testada (exige teste físico no Realme GT3).
[G] SHA-256 do APK: `b2949d5fdb521acafa54d0ba0c8fb9a4f85a2841ad9b844aa96287e9f3fd7ef7`.

## Validação da Release v0.1.6 — PASS (CI #36)

[E] Build Android OK (arm64-v8a, debug, motor nativo llama.cpp); assinatura apksigner OK; versionName=0.1.6.
[E] APK 63,9 MB com `libhugo_native.so`, `libllama.so` e `libggml*.so` em `lib/arm64-v8a`.
[E] Teste de fumaça Android 16 (API 36): abertura → navegação. PASS.
[G] Inferência offline real: NÃO testada (exige teste físico no Realme GT3).
[G] SHA-256 do APK: `212b8afc90564a53f87ec88fa4cda4324991d73d0ab38cb8c7f4b9bcfd6e28f0`.

## Validação da Release v0.1.5 — PASS (CI #33)

[E] Build Android OK (arm64-v8a, debug, motor nativo llama.cpp); assinatura apksigner OK; versionName=0.1.5.
[E] APK 59,8 MB; rede de provedores gratuitos (OpenRouter, Groq, etc.); failover automático.
[G] Inferência offline real: NÃO testada (motor ainda não embutido no APK nesta versão).
[G] SHA-256 do APK: `8972321e…`.

## Validação da Release v0.1.4 — PASS (CI #30)

[E] Build Android OK; assinatura apksigner OK; versionName=0.1.4.
[E] Teste de fumaça Android 16 (API 36): abertura → navegação pela gaveta. PASS.
[G] Interface estilo ChatGPT no campo de composição.
[G] SHA-256 do APK: verificado na release.

## Validação da Release v0.1.3 — PASS (CI #28)

[E] Build Android OK; assinatura apksigner OK; versionName=0.1.3.
[E] Teste de fumaça Android 16 (API 36): abertura → navegação pela gaveta. PASS.
[G] Interface reorganizada: modo Chat padrão ChatGPT, gaveta acessível, temas.
[G] SHA-256 do APK: `9556f0aabe212ebafd279d15118cfea50da074c2decdc23b6f3ce5e22ae12d18`.