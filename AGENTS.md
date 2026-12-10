# Hugo AI — notas de engenharia

## Como verificar se um build realmente passou (antes de anunciar qualquer versão)
- Nunca anunciar publicação sem conferir a API do GitHub:
  - `https://api.github.com/repos/sodreoficial2-hue/Hugo-ai/releases` (existe a tag? o asset está `uploaded`?)
  - `https://api.github.com/repos/sodreoficial2-hue/Hugo-ai/actions/runs?per_page=3` (`conclusion`)
- O `digest` do asset no JSON **é** o sha256 do APK publicado — não copiar hash de versão anterior.
- A release só é criada quando o commit contém o marcador `[entrega X.Y.Z]`.

## Como ver o erro exato de compilação sem acesso ao log
- O workflow tem o passo "Publica o erro exato de compilacao como anotacao", que emite `::error::`.
- Ler em: `https://api.github.com/repos/sodreoficial2-hue/Hugo-ai/check-runs/<check_run_id>/annotations`
- O `check_run_id` sai do job em `actions/runs/<run_id>/jobs`.

## Armadilhas conhecidas
- **`git_commit` não faz pull.** Se o remoto andou desde o último commit local, commitar direto pode
  **desfazer** trabalho remoto. Antes de publicar, comparar com o commit remoto
  (`codeload.github.com/<repo>/tar.gz/<sha>`) e mesclar preservando os dois lados. Foi o caso da
  v0.1.17: o remoto tinha tokenização e kernels de CPU que o disco local não tinha.
- `core` é biblioteca Android e **não enxerga o módulo `app`**. Código usado por `core` tem de morar
  em `core`. Foi a causa do build quebrado na v0.1.10.
- Ao editar com `write_file`/`replace_file_content`, conferir o fim do arquivo: um bloco de texto
  inválido colado no final gera "Syntax error: Expecting a top level declaration".
- O sandbox não tem git, g++, cmake, curl, python nem wget — a compilação só é possível no CI.

## JNI (causa do Chat não responder até a v0.1.11)
- Métodos `external` dentro de `object`/`companion object` com `@JvmStatic`: o Kotlin gera o método
  **nativo na classe externa**. O ART procura `Java_<pkg>_<ClasseExterna>_<metodo>`, **não**
  `..._00024Companion_...` nem `..._00024Native_...`.
- Por isso a ponte é registrada em `JNI_OnLoad` com `RegisterNatives` (nas duas formas de classe) e
  os símbolos por nome também são exportados. Não voltar a depender só do nome mangled.
- `AutotesteJni` grava `HUGO_SELFTEST jni=OK`; o teste de fumaça do CI **falha** sem esse marcador.
- O emulador do CI é x86_64: sem `x86_64` em `abiFilters` a lib nativa nunca carrega e o teste não
  exercita o motor. Foi assim que o `UnsatisfiedLinkError` passou por quatro versões.
- O CI confere os símbolos com `llvm-nm -D` no `.so` **extraído do APK** (não no intermediário).
- `AutotesteJni` provoca falhas **propositais** (abre `/nao/existe/...`). Por isso existe
  `nativoLimparErro()`: sem ele o diagnóstico mostrava "arquivo do modelo não pode ser aberto"
  como se fosse erro real. O autoteste agora emite `erroLimpo=true` e o smoke test exige isso.

## Roteamento híbrido (local x nuvem)
- **A nuvem é alternativa, nunca requisito.** No `ChatFlow`, uma falha de provedor externo é
  capturada e registrada em `motivoNuvem`; o fluxo **sempre** segue para o motor local.
  Lançar exceção ali (como fazia a 0.1.21 na linha 98) deixava o usuário sem resposta mesmo com
  os modelos baixados e funcionando.
- Só `modoProcessamento == "local"` (ou `permiteNuvem == false`) bloqueia o envio para fora.
- A busca na memória semântica é envolvida em `runCatching`: falha de memória não pode
  impedir uma conversa normal.
- Provedores remotos ficam restritos a uma lista explícita de ids (`gemini`, `gemini-openai`,
  `openrouter`, `cloudflare`) e a modelos com franquia gratuita confirmada — nunca servidor
  arbitrário. O endpoint OpenAI-compatível do Gemini é
  `https://generativelanguage.googleapis.com/v1beta/openai` com `gemini-2.5-flash`.

## Anexos (fotos e documentos) — v0.1.24
- Anexos são `Anexo` (nome, mime, tamanho, base64, texto) e viajam em `Mensagem.anexos`.
  Múltiplos arquivos por mensagem, com ou sem texto.
- `ExtratorDocumento` extrai texto localmente só de formatos de texto (txt/md/csv/json/xml…).
  Imagens, PDF, Word, Excel e vídeo ficam com `texto` vazio → exigem provedor multimodal autorizado
  (Gemini/OpenRouter). O motor local é textual e **nunca** recebe esses anexos.
- No `ChatFlow`, se há anexo não-extraível e a nuvem não está autorizada/disponível, o app responde
  erro acessível e preserva o anexo na mensagem (não descarta silenciosamente).
- Cuidado: o remoto (main) avançou com a v0.1.23 (Groq nativo, catálogos, `HttpFailure`,
  `CloudCatalog.compatible`). Ao editar `ProviderRegistry`/`RemoteProvider`/`CloudCatalog`, a base
  correta é a versão remota atual — não a local antiga. Sempre conferir `releases` antes de escolher
  o próximo número de versão.

## Conflitos recorrentes de merge (v0.1.23 → 0.1.24)
- **Causa:** `git_commit` não faz pull; o workspace parte de um snapshot que pode estar atrás do
  remoto. Ao editar sobre essa base desatualizada, o Pull posterior gera conflitos nos arquivos
  tocados. Foi o caso dos 7 arquivos da v0.1.24.
- **Regularização:** antes de editar, comparar o HEAD local com o remoto
  (`https://api.github.com/repos/sodreoficial2-hue/Hugo-ai/commits/main`). Se divergir, baixar as
  versões remotas dos arquivos afetados e mesclar preservando os dois lados. Nunca sobrescrever o
  trabalho remoto.
- O workspace contém muitas cópias de backup (`_backup_local_android/`, `_cmp/`, `_main_latest/`,
  `_remote_main/`, `_repo_backup_before_restore/`, tarballs). **Nunca** incluí-las no commit —
  passar apenas os arquivos reais em `git_commit.paths`.

## Falha do publish v0.1.26 (caminho do smoke + digitação Python)
- No job `publish`, o checkout usa `path: source`, então o script de fumaça é
  `source/.github/scripts/startup-smoke.sh` (não `.github/scripts/...`). Caminho errado → exit 127
  "No such file".
- Ao sobrescrever `startup-smoke.sh` com `write_file`, um erro de digitação `xml.2 ElementTree`
  (em vez de `xml.etree.ElementTree`) quebrou o smoke com exit 1. Sempre conferir que os blocos
  `python3 -` do script têm sintaxe válida.
- O `script:` do `android-emulator-runner` roda na raiz do workspace, onde estão os APKs assinados
  (`Hugo-AI-vX.Y.Z.apk`, `anexos-test.apk`) e `anterior/*.apk`.
