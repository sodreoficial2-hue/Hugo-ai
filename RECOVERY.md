# Backup, recuperação e atualização

## O que é preservado (sempre)
Conversas · memórias (fatos, episódios, documentos, procedimentos) · configurações e
permissões · projetos e workspaces · histórico de tarefas com checkpoints · versões
anteriores de modelos configurados · credenciais (export separadas e criptografadas).

## Mecanismos
1. **Snapshot automático** do banco de memória/config a cada N minutos e antes de qualquer
   atualização (retenção: 10 snapshots locais + 1 remoto).
2. **Export único**: arquivo `.hugobak` = bundle SQLCipher-like (conteúdo cifrado com
   XChaCha20-Poly1305, chave derivada Argon2id da senha do dono) + manifest SHA-256.
   Import valida manifest antes de aplicar (nunca sobrepor sem backup prévio).
3. **Backup remoto opcional** em Google Drive (autorizado explicitamente) ou em pasta do
   VPS; separação física: pessoais | código | credenciais | recovery.
4. **Restauração em outro aparelho**: instalar APK estável + importar 2 artefatos
   (estado e credenciais) + apontar para o VPS. Não depende do agente principal estar
   funcionando: o fluxo de restore roda no núcleo `recovery` antes do core iniciar.
5. **Atualização**: APK/AAB assinado pela chave do projeto + checksums de modelos/payloads;
   canal estável vs canário; restauração de versão anterior pelos mecanismos do Android
   (APK anterior mantido local por 1 versão) e via rollback do servidor (images versionados).
6. **Invariáveis** (a suite de regressão falha o build se mudarem): o módulo `recovery`, a
   tabela de permissões, a política de assinatura e o formato de checkpoint são protegidos
   por hash conhecido; alteração exige aprovação do dono (D-12).
