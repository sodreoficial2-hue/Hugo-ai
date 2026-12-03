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
