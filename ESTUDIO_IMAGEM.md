# Estúdio Criativo — geração e edição profissional de imagens

Objetivo: equivalência com a experiência observada no Drael (geração, recuperação,
tratamento e edição por linguagem natural, com referências e edições sucessivas),
reproduzida com software livre e modelos hospedáveis pelo proprietário. Sem limites
comerciais, de quantidade ou de resolução impostos pelo app; sem filtro de conteúdo
aplicado pelo Hugo AI — o dono decide o conteúdo (obrigações legais e consentimento
pertencem ao dono; proteções legítimas de terceiros são respeitadas, não contornadas).

## Roteador de ferramentas (decisão automática por tipo de pedido)

1. **Tratamento tradicional determinístico** (preferido quando preserva melhor o original):
   iluminação, contraste, cor, nitidez, ruído, crop/redimensionamento, lote →
   OpenCV/Pillow + pipelines de restauração (Real-ESRGAN para upscaling geral;
   CodeFormer/GFPGAN para rostos). Real-ESRGAN está arquivado mas os pesos seguem
   disponíveis (BSD-3); alternativas mantidas serão validadas em teste.
2. **Generativo controlado** (quando o pedido muda o conteúdo):
   - edição por instrução natural: Qwen-Image-Edit / FLUX (schnell Apache-2.0; dev
     não-comercial até revisão) / SDXL (OpenRAIL++-M);
   - inpainting/outpainting: máscara SAM + pipeline generativo apenas onde mascarado;
   - identidade facial preservada: IP-Adapter FaceID / reference-only em lotes;
   - composição e pose: ControlNet (openpose/canny/depth) sobre o gerador escolhido;
   - remoção/adicion de objetos, troca de fundo/cenário/vestuário: máscara + inpaint.
3. **Híbrido** (padrão para "retoque estético" e recuperação de fotos antigas):
   clássico primeiro (cor/ruído/nitidez), depois restauração facial (CodeFormer),
   depois upscale (ESRGAN/sucessor), gerativo só nas áreas mascaradas.

## Sessões de edição (contexto persistente)

Cada imagem em edição vira uma **sessão** no VPS: `{id, bytes_atuais, ops[], seed,
latentes?, modelo_por_op}`. Pedidos sucessivos aplicam-se sobre o estado anterior;
o histórico de ops permite desfazer a última etapa sem recomeçar.

## Infraestrutura

- **ComfyUI no servidor** (GPL isolado por processo): workflows profissionais
  versionados em `server/modelos/fluxos/estudio/*.json` (text2img, edit-instrução,
  inpaint-máscara, restauração-facial, upscale, referência/IPA, lotes).
- **GT3 local**: operações clássicas (Bitmap/OpenCV JNI) desde já; difusão local
  experimental (sd.cpp/MNN) só após benchmark — rascunho, não qualidade final.
- **Batches**: mesmo tratamento em N fotos com fila persistente e checkpoint por item.
- **Exportação**: alta resolução, formato/qualidade escolhidos pelo dono (PNG/JPEG/WEBP,
  tamanho alvo), sem marca d'água do app.

## Seleção de modelos (P-06 — a validar em teste real)

SDXL base + refiner · FLUX schnell/dev · Qwen-Image / Qwen-Image-Edit ·
Real-ESRGAN + CodeFormer + GFPGAN · SAM (segmentação) · IP-Adapter FaceID ·
ControlNet suites. Licenças conferidas no momento da implantação dos pesos;
modelo de maior qualidade licenciado disponível vence em teste cego.
