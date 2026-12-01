# HUGO AI

Inteligência artificial pessoal completa para Android — inicial otimizada para **Realme GT3**
(Snapdragon 8+ Gen 1, Adreno 730, Hexagon, 12 GB LPDDR5X, UFS 3.1).

Não é um chatbot: é um agente multimodal, híbrido (local + nuvem própria), extensível e com
autodesenvolvimento, sem limites comerciais artificiais. O proprietário controla modelos,
permissões, memória, integrações e custos reais de infraestrutura.

## Estado atual

**Etapa 1 (pesquisa e arquitetura) concluída em 2026-11-30.** Etapa 2 iniciada (esqueleto do
app em `android/`, servidor em `server/`). Detalhes em `PROJECT_STATE.md`.

## Layout

| Diretório | Conteúdo |
|---|---|
| `android/` | Aplicativo Kotlin + Jetpack Compose (módulo `:core` com o Hugo Core) |
| `native/` | Camada C/C++ (JNI): `llama.cpp` via submódulo, `whisper.cpp` |
| `server/` | Infraestrutura complementar (FastAPI, Docker Compose) |
| `data/` | Artefatos de pesquisa (metadados dos repositórios validados) |

## Documentação obrigatória (seção 28 do briefing)

- `ARCHITECTURE.md` — arquitetura e fluxo híbrido
- `EVALUACAO_PROJETOS.md` — matriz técnica dos 49 projetos analisados
- `DECISOES.md` — registro de decisões (ADR)
- `ROADMAP.md` — plano de execução em 9 etapas com critérios de aceite
- `TEST_RESULTS.md` — resultados de testes por ambiente
- `RECOVERY.md` — backup, recuperação e atualização
- `CHANGELOG.md` / `PROJECT_STATE.md` — continuidade entre sessões

## Regras inegociáveis

1. Sem limites artificiais de mensagens, créditos, duração ou memória.
2. O agente não concede permissões a si próprio nem altera o núcleo de recuperação.
3. Dados privados só saem do aparelho com autorização explícita do proprietário.
4. Processamento local quando satisfatório; remoto quando necessário.
5. Nenhuma funcionalidade é "concluída" sem evidência registrada em `TEST_RESULTS.md`.
