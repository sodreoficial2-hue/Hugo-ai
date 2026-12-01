# Agente de pesquisa — metodologia investigativa persistente

Objetivo: pesquisa que investiga, não apenas busca: estratégias múltiplas, reformulação
de termos, múltiplos idiomas, cruzamento de fontes, hipóteses, checagem de datas e
autenticidade, continuação após interrupção exata do último ponto seguro.

## Estado persistido (tabela `pesquisa` + checkpoint no JobStore)

```
objetivo_original · estratégia_atual · termos_usados[] · fontes[{url, acesso_em, hash, relevancia}]
afirmacoes[{texto, classe: comprovado|indicio|hipotese|nao_verificado, evidencias[], contradicoes[]}]
hipoteses[] · pistas[] · descartadas[{item, motivo}] · pendencias[] · proximas_strategias[]
```
A cada rodada termina com checkpoint: se cair (energia/rede/servidor), retoma daqui —
fontes já consultadas não são repetidas. **Nada é apresentado como resultado sem fonte
verificável**; classes epistêmicas sempre marcadas.

## Ferramentas modulares (MCP; novas entram sem reconstruir)

- **Busca**: SearXNG próprio (agregador multi-motor, multi-idioma; JSON) — nunca
  dependência de um único mecanismo.
- **Navegação autônoma**: Browser Use + Playwright (sessões autorizadas, formulários,
  downloads, multi-etapas); capacidade `.onion` (Tor) quando autorizada pelo dono —
  deep web incluída nas consultas quando relevante; conteúdos vazados/fontes secundárias
  são admissíveis, classificados pela classe epistêmica correspondente.
- **Extração**: crawl4ai / Trafilatura / BeautifulSoup (páginas completas → texto
  estruturado); Scrapy para varreduras; seguir links relevantes e referências citadas.
- **Documentos**: Tika (PDF/Office/legados), Tesseract/PaddleOCR (digitalizados e
  imagens), análise de arquivismo (APIs públicas de acervos/bancos de dados oficiais).
- **Histórico**: Wayback Machine API e acervos públicos para verificações temporais.
- **Síntese**: LLM local/servidor para organizar evidências e propor a próxima rodada.

## Modalidades (escolha automática + manual)

1. **Rápida**: 1–2 consultas + resposta objetiva com fontes (perguntas simples, cifras).
2. **Aprofundada**: plano multi-fonte, comparação estruturada, tabela de divergências.
3. **Investigativa**: ciclo hipótese→evidência→validação/descarte, pistas, fontes
   oficiais + secundárias, múltiplos idiomas, persistência prolongada.
4. **Contínua**: monitoramento agendado (WorkManager + diff de SearXNG), novas
   informações notificadas segundo instruções do dono.
