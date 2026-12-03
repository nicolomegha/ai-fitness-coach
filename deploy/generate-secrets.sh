#!/usr/bin/env bash
# Genera i segreti di produzione e li stampa nel formato di .env:  bash generate-secrets.sh >> .env
# Da fare una sola volta: cambiare JWT_SECRET disconnette tutti, cambiare le chiavi VAPID spegne le notifiche.
set -euo pipefail
echo "POSTGRES_PASSWORD=$(openssl rand -hex 24)"
echo "JWT_SECRET=$(openssl rand -base64 48 | tr -d '\n')"
docker run --rm node:22-alpine node -e "
const c = require('crypto');
const k = c.generateKeyPairSync('ec', { namedCurve: 'prime256v1' }).privateKey.export({ format: 'jwk' });
console.log('VAPID_PUBLIC_KEY=' + Buffer.concat([Buffer.from([4]), Buffer.from(k.x, 'base64url'), Buffer.from(k.y, 'base64url')]).toString('base64url'));
console.log('VAPID_PRIVATE_KEY=' + k.d);"
