# Cria a chave fixa que assina os apps DiveStation. Nao precisa instalar nada.
$ErrorActionPreference = 'Stop'
$pasta = Join-Path ([Environment]::GetFolderPath('MyDocuments')) 'chave-divestation'
if (Test-Path (Join-Path $pasta 'divestation.p12')) {
  Write-Host "A chave ja existe em $pasta. Use a mesma sempre; nao crie outra." -ForegroundColor Yellow
  exit 1
}
New-Item -ItemType Directory -Force $pasta | Out-Null
$letras = 'ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789'
$rng = [Security.Cryptography.RandomNumberGenerator]::Create()
$senha = -join (1..32 | ForEach-Object { $b = New-Object byte[] 4; $rng.GetBytes($b); $letras[[BitConverter]::ToUInt32($b, 0) % $letras.Length] })
$cert = New-SelfSignedCertificate -Type Custom -Subject 'CN=DiveStation, O=DiveStation, C=BR' -FriendlyName 'divestation' `
  -KeyAlgorithm RSA -KeyLength 2048 -HashAlgorithm SHA256 -KeyUsage DigitalSignature -KeyExportPolicy Exportable `
  -NotAfter (Get-Date).AddYears(30) -CertStoreLocation 'Cert:\CurrentUser\My'
$arq = Join-Path $pasta 'divestation.p12'
Export-PfxCertificate -Cert $cert -FilePath $arq -Password (ConvertTo-SecureString $senha -AsPlainText -Force) | Out-Null
Remove-Item "Cert:\CurrentUser\My\$($cert.Thumbprint)"
[IO.File]::WriteAllText((Join-Path $pasta 'KEYSTORE_PASS.txt'), $senha)
[IO.File]::WriteAllText((Join-Path $pasta 'KEYSTORE_BASE64.txt'), [Convert]::ToBase64String([IO.File]::ReadAllBytes($arq)))
Write-Host "Pronto. Tres arquivos em $pasta" -ForegroundColor Green
Write-Host 'Copie o conteudo de KEYSTORE_BASE64.txt e KEYSTORE_PASS.txt para os Secrets do GitHub.'
Write-Host 'Guarde uma copia da pasta em lugar seguro. Se perder, os apps instalados nao poderao mais ser atualizados.'
Start-Process $pasta
