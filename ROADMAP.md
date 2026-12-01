# Plano de execução

Critério geral: nada é "concluído" sem evidência em `TEST_RESULTS.md`.
Ambientes: **[E]** emulador/sandbox · **[V]** VPS/servidor · **[G]** GT3 físico.

## Etapa 1 — Pesquisa e arquitetura ✅ (2026-11-30)
- [x] 49 repositórios validados (existência, licença SPDX, atividade, status)
- [x] Matriz técnica (`EVALUACAO_PROJETOS.md`) + decisões (D-01…D-12)
- [x] Arquitetura definida (`ARCHITECTURE.md`)
- [ ] Publicar repositório Git no GitHub (requer autenticação do dono)
- [ ] Benchmark comparativo Qwen3-8B vs 14B vs Gemma no GT3 (P-02)

## Etapa 2 — Base Android 🚧
- [x] Esqueleto Gradle + Compose + JNI stub (`android/`, `native/`)
- [ ] Build arm64-v8a do llama.cpp com Vulkan no emulador **[E]**
- [ ] Chat com streaming + histórico (Room/SQLite) **[E]**
- [ ] whisper.cpp small pt-BR: transcrição offline **[E]**, validação qualitativa **[G]**
- [ ] Piper: leitura de respostas com vozes pt_BR **[E]**
- [ ] Gestão de modelos: download retomável, SHA-256, carga/descarga dinâmica **[E]**
- [ ] Memória: schema v1 + sqlite-vec + comando "lembrar isto" + busca **[E]**
- [ ] Acessibilidade: TalkBack completo nos 9 módulos, tema alto contraste **[E]**

## Etapa 3 — Orquestração híbrida
- [ ] Hugo Core: intenções → plano → jobs persistidos com checkpoint **[E]**
- [ ] api-gateway FastAPI + WSS + auth (Keystore↔servidor) **[V]**
- [ ] Roteamento automático com telemetria (RAM/temp/bateria/custo) **[G]**
- [ ] Retomada de jobs após queda (apagão, rede, servidor) **[V]+[G]**

## Etapa 4 — Programação
- [ ] Container OpenHands + workspace por projeto; terminal/editor no app **[V]**
- [ ] GitHub: repositórios, branches, commits, PRs, releases, Actions **[V]**
- [ ] Compilação: APK/AAB no servidor; Termux p/ tarefas locais **[V]+[G]**
- [ ] Teste de aceite: desenvolver + compilar um app Android real de ponta a ponta **[V]**

## Etapa 5 — Assistente Android
- [ ] Accessibility Service: abrir apps, navegar, preencher, ler tela (OCR) **[G]**
- [ ] Notification Listener + resposta/leitura de mensagens (com autorização) **[G]**
- [ ] Gerenciamento de arquivos (SAF): mover, renomear, organizar, excluir autorizada **[G]**
- [ ] Chrome: navegação por acessibilidade + navegador remoto Playwright **[G]+[V]**
- [ ] Modos de autorização (permanente/temporário) + botão de parada imediata **[G]**

## Etapa 6 — Produção multimídia
- [ ] Imagem: ComfyUI (SDXL/FLUX schnell/CodeFormer) via API; edição por prompt **[V]**
- [ ] Vídeo: Wan 2.2 por cenas + LTX iteração + FFmpeg final **[V]**
- [ ] Rascunho de imagem local no GT3 (sd.cpp/MNN) — decidir por benchmark **[G]**
- [ ] Musical: cifras/transposição, acordes/tonalidade (Essentia), MIDI (basic-pitch),
      separação (sucessor demucs), metadados/ISRC **[V]**

## Etapa 7 — Autodesenvolvimento
- [ ] Acesso autorizado ao próprio repositório + docs + logs de erro **[V]**
- [ ] Fluxo: solicitação → branch → patch → CI → testes de regressão → APK assinado →
      instalar aprovado → rollback disponível **[V]**
- [ ] Núcleo de recuperação imutável pelo agente (D-12) testado por suite dedicada **[V]**

## Etapa 8 — Otimização final
- [ ] Perfis de performance no GT3: tokens/s, RAM, temperatura, bateria por módulo **[G]**
- [ ] Estabilidade: watchdog, reconexão, filas persistentes, failover de servidores **[V]+[G]**
- [ ] Auditoria de segurança: permissões mínimas, segredos, superfície de ataque **[V]**

## Etapa 9 — Entrega
- [ ] Código-fonte completo + README/ARCHITECTURE/DEVELOPMENT/ROADMAP/CHANGELOG/
      TEST_RESULTS/PROJECT_STATE/RECOVERY atualizados
- [ ] APK instalável + AAB · infra docker-compose pronta · sistema de atualização e
      recuperação operacionais
- [ ] Relatório de testes + relatório de pendências assinados
