#!/usr/bin/env bash
set -euo pipefail
umask 077
repo=VanLinux/Calendario-Prive
gh auth status --hostname github.com
dir="$HOME/.local/share/prive-firma"
mkdir -p "$dir"
if [[ ! -e "$dir/prive.p12" ]]; then
  if gh secret list -R "$repo" | grep -q '^PRIVE_KEYSTORE_BASE64'; then
    echo "Ya existe una firma en GitHub. Usa el flujo Distribuir Privé."
    exit 1
  fi
  openssl rand -hex 32 > "$dir/password"
  keytool -genkeypair -alias prive -keyalg RSA -keysize 3072 -validity 12000 -storetype PKCS12 -keystore "$dir/prive.p12" -storepass:file "$dir/password" -dname "CN=VanLinux Prive"
fi
keytool -list -keystore "$dir/prive.p12" -storepass:file "$dir/password" -alias prive
for field in PRIVE_SIGNING_STORE_PASSWORD PRIVE_SIGNING_KEY_PASSWORD; do
  tr -d '\n' < "$dir/password" | gh secret set "$field" -R "$repo"
done
printf prive | gh secret set PRIVE_SIGNING_ALIAS -R "$repo"
base64 -w0 "$dir/prive.p12" | gh secret set PRIVE_KEYSTORE_BASE64 -R "$repo"
gh workflow run distribution.yml -R "$repo" --ref main
echo "Respalda $dir en un lugar seguro."
