# Estado da implementação de imagens

- Testada na v0.1.29, via emulador Android 16 offline. Tratamento convencional no chat, ajuste de brilho, recorte central, continuidade da edição, preservação do original e criação de PNG válido. Contraste, saturação, correção de cor, nitidez, prévias, cancelamento cooperativo e controle térmico básico implementados, com validação individual ainda pendente.
- Implementada na v0.1.30. Integração FLUX.2 Klein 4B via Cloudflare para geração e edição por descrição, até quatro referências, proporções 1:1, 4:3, 3:4, 16:9 e 9:16. Seleção de provedor com política de custo existente, reutilização do arquivo da conversa, validação e exportação. A qualidade, a franquia real e a disponibilidade do modelo dependem da conta.
- Pendente de teste autenticado. As credenciais do aplicativo ficam no dispositivo. Continuar com conta Workers Free verificável e token autorizado para catálogo, assinaturas da conta e execução. OpenRouter conserva o suporte anterior sujeito a preço zero confirmado. O Gemini atual oferece análise via modelos textual/visual autorizados, sem geração ou edição de imagens habilitada. OpenAI, Mistral, NVIDIA, Groq, Cerebras e Hugging Face não foram validados para saída de imagens neste aplicativo.
- Pendente. Geração offline, variantes, seleção de estilo/modelo, img2img offline, inpainting com máscara, outpainting, composição controlada e preservação determinística de regiões. Próxima implementação neural nativa deve fixar backend, pesos, licenças, formatos e benchmark. stable-diffusion.cpp (MIT) é candidato; o Local Dream consultado tem licença não comercial e dependência QNN.
- Pendente. Restauração conservadora completa, restauração facial, riscos, manchas, compressão, ruído, desfoque, danos localizados, reconstrução generativa, colorização, ampliação neural, segmentação de objetos, fundo transparente, seleção por descrição. Avaliar Real-ESRGAN, GFPGAN, LaMa e modelos usados pelo rembg separadamente, incluindo licença dos pesos.
- Pendente. Exposição dedicada, rotação, redimensionamento livre, espelhamento, perspectiva, conversão de formatos configurável, composição convencional, transparência, texto sobre foto e recorte inteligente.
- Pendente. Pipeline colaborativo de ferramentas especializadas, avaliação de descrições visuais, desfazer vários passos, fila persistente e retomada de inferência.
- Bloqueada nesta execução. Validação de TalkBack, tempo e memória máximos sob carga real, bateria, comportamento térmico e aceleração Adreno/Hexagon do RMX3709. O aparelho físico não está conectado ao ambiente de execução.
- Nenhum código ou peso externo novo foi incorporado. A integração remota segue o protocolo publicado pelo provedor e reutiliza Android SDK, Kotlin, coroutines e clientes do Hugo AI.

## Validação da v0.1.30

- Testada em emulador Android 16. A requisição multipart continha os pixels da imagem de referência e as dimensões pedidas. O arquivo gerado a partir da resposta de teste foi validado e comparado byte a byte. O CI também executou chat local e edição offline com a rede desligada.
- Geração ou edição efetiva nos servidores da Cloudflare continua sem teste autenticado. O teste do formato usa uma imagem de referência gerada no próprio emulador.
- [GitHub Actions](https://github.com/sodreoficial2-hue/Hugo-ai/actions/runs/49195272576) e [Release assinada](https://github.com/sodreoficial2-hue/Hugo-ai/releases/tag/v0.1.30). O APK baixado da Release corresponde ao APK validado no CI.

## Referências de licenciamento consultadas

- SDAI-KMP `83f38992e623d2d1f510365a387a29aa0993e2b1` (AGPL-3.0) e ComfyUI `e9046258e6b3b08f4b22e7b1cd6c99dca31b6d69` (GPL-3.0). Nenhum código incorporado.
- Real-ESRGAN-ncnn-vulkan `37026f49824c5cf84062e7c6a5dd71445dcf610f` (MIT), LaMa `786f5936b27fb3dacd2b1ad799e4de968ea697e7` (Apache-2.0) e GFPGAN `7552a7791caad982045a7bbe5634bbf1cd5c8679` (Apache-2.0 com componentes de terceiros). Ainda é preciso verificar pesos e dependências antes de incorporar.

## v0.1.31

- Corrige a seleção de modelos por operação e melhora o diagnóstico dos catálogos e requisições. Acrescenta análise visual via Workers AI em contas elegíveis. O modelo Llama Vision exige aceite prévio dos termos da Meta na conta.
- O teste de provedores consulta catálogos sem execução de inferência. Testes autenticados de imagem continuam dependentes de credenciais no dispositivo.
