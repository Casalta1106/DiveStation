# Apps Android do DiveStation

Um projeto, três aplicativos:

| App | Abre | Pacote |
|---|---|---|
| DiveStation | a escola (pergunta o código na primeira vez) | `br.com.divestation.app` |
| DiveStation Suporte | `suporte.divestation.com.br` | `br.com.divestation.suporte` |
| DiveStation Painel | `divestation.com.br/painel/` | `br.com.divestation.painel` |

Os três convivem no mesmo celular.

## 1. Chave fixa (uma vez só)

Sem ela, cada versão nova obriga a desinstalar a anterior.

1. No Windows, abra a pasta `chave` e dê dois cliques em `CRIAR-CHAVE.bat`.
2. Ele cria a pasta `Documentos\chave-divestation` com três arquivos.
3. No GitHub: **Settings › Secrets and variables › Actions › New repository secret**. Crie dois:
   - `KEYSTORE_BASE64`: cole o conteúdo de `KEYSTORE_BASE64.txt`
   - `KEYSTORE_PASS`: cole o conteúdo de `KEYSTORE_PASS.txt`
4. Guarde uma cópia da pasta em lugar seguro. **Nunca** envie esses arquivos para o repositório, que é público, nem por mensagem.

## 2. Gerar os APKs

**Actions › Gerar APK › Run workflow**, escolha o app (ou `todos`) e espere uns 5 minutos.
Na execução, baixe **DiveStation-apk** em *Artifacts*.

## 3. Avisos do app Suporte

- Funcionam sem configurar nada: o app pergunta à Central a cada 15 minutos (o Android pode atrasar).
- Para chegarem na hora, ligue o Firebase na Central: **Ajustes › Aplicativo**. O passo a passo está na tela.
  Não é preciso gerar outro APK: o app recebe a configuração da Central.
- O aparelho guarda uma chave que só serve para receber avisos. Trocar a senha ou desativar a pessoa corta os avisos.

## Técnico

- `minSdk 24` (Android 7), `targetSdk 36` (Android 16), Java puro, uma dependência (firebase-messaging).
- Diferenças entre os apps: `productFlavors` em `app/build.gradle`; ícones em `app/src/suporte` e `app/src/painel`.
- `versionCode` = número da execução + 100.
