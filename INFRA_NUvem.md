# Infraestrutura em nuvem — pesquisa e recomendação

Pesquisada em 2026-11-30. **Nada contratado; qualquer contratação exige autorização (P-05).**
Preços são faixas colhidas em fontes públicas da data; confirmar na página oficial antes de contratar.

## Candidatos avaliados

| Classe | Opção | Recursos | Faixa de custo | Notas |
|---|---|---|---|---|
| Sempre-ligado grátis | Oracle Cloud Always Free | Arm Ampere A1 (até ~4 OCPU/24 GB em regiões com disponibilidade), 200 GB, 10 TB/mês | R$ 0 | Criação depende de capacidade da região; verificação de conta exigida |
| VPS barata | Hetzner Cloud | AX42 (2 vCPU/4 GB) | ~€ 3–5/mês | Alternativa estável e barata quando o Always Free não aceitar instância |
| VPS barata | Contabo | vários planos | a partir de € 4,40/mês | custo-benefício para múltiplos serviços CPU |
| GPU sob demanda | RunPod (serverless/pods) | RTX 4090, A100, H100 | 4090 ~US$ 0,3–0,7/h; A100 ~US$ 1–2/h | serverless liga/desliga em minutos; bom para vídeo/imagem por demanda |
| GPU sob demanda | Vast.ai (marketplace) | 4090/A100/H100 | 4090 ~US$ 0,3/h (leilão), A100 ~US$ 0,8–1,2/h | mais barato; confiabilidade variável por host |
| Fixo premium | Lambda / Thunder / CoreWeave | H100 US$ 1,99–5,95/h (fonte out/2026) | — | só se a carga de vídeo profissional crescer |
| Grátis pontual | Kaggle Notebooks | T4/P100 ~30 h/semana | R$ 0 | bom para experimentos/validação de modelos de imagem e vídeo |

## Recomendação (aguardando P-05)

1. **Nó principal**: Oracle Always Free (ou Hetzner AX42 como plano B) rodando o
   `docker-compose` do projeto: api-gateway + SearXNG + ComfyUI (CPU para rascunhos)
   + OpenHands + FFmpeg.
2. **GPU sob demanda** (vídeo Wan 2.2, FLUX, upscale pesado): 4090 serverless
   (RunPod ou Vast.ai), iniciado pelo job e hibernado após idle configurável.
3. **Regra de custo**: estimativa antes de cada job GPU; estouro do limite financeiro
   definido pelo dono gera pergunta, não cobrança; custos reais em `/custo` do api-gateway.
