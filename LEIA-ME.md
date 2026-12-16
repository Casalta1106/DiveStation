# DiveStation — app Android

Aplicativo que abre o sistema DiveStation da escola dentro do celular (WebView).
Não guarda dados: tudo continua no servidor.

## Gerar o APK pelo GitHub (sem instalar nada no PC)

1. Crie o repositório no GitHub (público ou privado).
2. Envie o conteúdo desta pasta (botão *Add file → Upload files*; arraste tudo, inclusive a pasta `.github`
   e o arquivo `release.keystore`). Se a pasta `.github` não subir pelo navegador, use o GitHub Desktop ou `git push`.
3. Aba **Actions → Gerar APK → Run workflow**.
   - Deixe "escola_host" **vazio** para o app genérico (pergunta o código da escola na 1ª abertura), ou
   - preencha, ex.: `estacao.divestation.com.br`, para um app travado numa escola, e ponha o nome dela em "app_nome".
4. Ao terminar (uns 3–5 min), abra a execução e baixe **DiveStation-apk** (zip) em *Artifacts*. Dentro está o `.apk`.
5. Passe o `.apk` ao celular (WhatsApp/Drive), toque nele e permita "instalar de fonte desconhecida".

Para testar antes do domínio existir: no app, digite o endereço completo, ex.: `teste1.129-148-50-187.sslip.io`.

## O que o app faz
- Pede o código da escola uma vez (ex.: `estacao` → `estacao.divestation.com.br`) e lembra.
- Foto de cliente/produto: câmera ou galeria; anexos de documentos: seletor de arquivos.
- Baixa e abre PDFs/anexos; exporta CSV/backup para a pasta Downloads; imprime (window.print → impressão do Android).
- Tela "Sem conexão" com botão de tentar de novo; botão Voltar navega no sistema.
- Links para fora do sistema (WhatsApp, e-mail, sites) abrem no app correspondente.

## Assinatura
O repositório pode ser público: a chave NÃO fica nele.
- Sem configurar nada, cada build gera uma chave temporária. O APK instala normalmente, mas para instalar uma
  versão nova é preciso desinstalar a anterior antes.
- Para o APK novo atualizar o antigo, crie uma chave fixa uma vez e guarde nos Secrets
  (Settings → Secrets and variables → Actions): `KEYSTORE_BASE64` (o arquivo .keystore em base64) e `KEYSTORE_PASS` (a senha; alias `divestation`).
  Comando para criar (Windows PowerShell, com Java instalado):
  `keytool -genkeypair -keystore release.keystore -alias divestation -keyalg RSA -keysize 2048 -validity 12000`
  e `[Convert]::ToBase64String([IO.File]::ReadAllBytes("release.keystore"))`.
- Guarde o .keystore e a senha fora do repositório.

## Versão
`versionCode` = número da execução no GitHub (sempre cresce). Nome: 1.0.

## App do Painel (criar escolas pelo celular)
Actions → **Gerar APK do Painel** → Run workflow. Informe o endereço do painel
(`painel.divestation.com.br`, ou `painel.129-148-50-187.sslip.io` para testar).
Baixe **DiveStation-Painel-apk**. Ele instala como um app separado ("DiveStation Painel", ícone com a faixa PAINEL)
e convive com o app das escolas.
