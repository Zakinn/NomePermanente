# NomePermanente v2.0 — Auth (`/registrar` / `/login`) + Nome Permanente (Bukkit 1.20.1)

Plugin completo para Arclight / Spigot / Paper 1.20.1:

- **Sistema de login e registro (`/registrar <senha> <senha>` e `/login <senha>`):**
  - Ao entrar, o jogador fica travado **no exato ponto onde estava, sem cair** (`gravity` desativada e movimento bloqueado), imune a dano e impedido de interagir, abrir inventário, quebrar/colocar blocos, falar no chat ou usar outros comandos.
  - Senhas salvas com hash seguro **PBKDF2WithHmacSHA256 + salt** em `plugins/NomePermanente/senhas.yml`.
- **Escolha de nome permanente com confirmação tripla logo após o primeiro `/registrar`:**
  1. `/nome Noah` → pergunta se deseja usar `"Noah"` (`[SIM, QUERO ESSE]` / `[ESCOLHER OUTRO]`).
  2. Clique em `[SIM, QUERO ESSE]` → aviso de troca **PERMANENTE** (`[CONFIRMAR]` / `[NEGAR]`).
  3. Clique em `[CONFIRMAR]` → salva permanentemente por UUID em `plugins/NomePermanente/nomes.yml`, aplica no **Tab** (mantendo o rosto da skin) e no chat, e libera o jogador!
- **Totalmente personalizável:** edite `plugins/NomePermanente/config.yml` e use `/authreload` sem precisar reiniciar o servidor.
- **Comandos de admin (OP):**
  - `/nomereset <jogador>` — reseta o nome permanente.
  - `/loginreset <jogador>` — reseta a senha.
  - `/authreload` — recarrega o `config.yml`.

## Como compilar o `.jar`
Igual à v1: suba a pasta para o mesmo repositório do GitHub (substituindo os arquivos antigos) → aba **Actions** → **Build NomePermanente** → **Run workflow** → baixe o `NomePermanente-1.20.1.jar`.

Ou localmente com JDK 17 + Maven:
```bash
mvn clean package
```
