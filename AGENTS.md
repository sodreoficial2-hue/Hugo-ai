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
- `core` é biblioteca Android e **não enxerga o módulo `app`**. Código usado por `core` tem de morar
  em `core`. Foi a causa do build quebrado na v0.1.10.
- Ao editar com `write_file`/`replace_file_content`, conferir o fim do arquivo: um bloco de texto
  inválido colado no final gera "Syntax error: Expecting a top level declaration".
- O sandbox não tem git, g++, cmake, curl, python nem wget — a compilação só é possível no CI.
