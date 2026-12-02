#!/usr/bin/env bash
# Pubblica la demo statica su GitHub Pages (repository pubblico separato che contiene solo la build).
#
#   bash scripts/publish-demo.sh
#
# Richiede: gh autenticato, Node. Il codice sorgente resta in questo repository privato: nel repository della
# demo finiscono solo i file compilati di frontend/dist-demo (senza mappe sorgente).
set -euo pipefail

OWNER="${DEMO_OWNER:-$(gh api user --jq .login)}"
REPO="${DEMO_REPO:-formaai-demo}"
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT

(cd "$ROOT/frontend" && npm run build:demo >/dev/null)
if find "$ROOT/frontend/dist-demo" -name '*.map' | grep -q .; then
  echo "La build contiene mappe sorgente: pubblicazione annullata." >&2
  exit 1
fi

cp -r "$ROOT/frontend/dist-demo/." "$WORK/"
touch "$WORK/.nojekyll"
cat > "$WORK/README.md" <<'EOF'
# FormaAI – demo

Demo di **FormaAI**, coach di allenamento e alimentazione: **[apri la demo](https://OWNER.github.io/REPO/)**.

Funziona nel browser con i dati di esempio di un utente inventato; si installa sul telefono come un'app
(Safari → Condividi → Aggiungi alla schermata Home). Le modifiche restano nella pagina e si azzerano ricaricando;
chat e stime con AI rispondono con esempi.

Questo repository contiene solo la versione compilata della demo. Il codice sorgente del progetto non è pubblico.
EOF
sed -i "s#OWNER#$OWNER#g; s#REPO#$REPO#g" "$WORK/README.md"

if ! gh repo view "$OWNER/$REPO" >/dev/null 2>&1; then
  gh repo create "$OWNER/$REPO" --public --description "FormaAI – demo da provare nel browser (solo build, codice privato)" >/dev/null
fi

cd "$WORK"
git init -q -b main
git config user.name "$(git -C "$ROOT" config user.name)"
git config user.email "$(git -C "$ROOT" config user.email)"
git add -A
git commit -q -m "Demo FormaAI ($(git -C "$ROOT" rev-parse --short HEAD))"
git push -q --force "https://github.com/$OWNER/$REPO.git" main

# Pages dal ramo main (la prima volta va attivato).
gh api "repos/$OWNER/$REPO/pages" >/dev/null 2>&1 \
  || gh api -X POST "repos/$OWNER/$REPO/pages" -f "source[branch]=main" -f "source[path]=/" >/dev/null
echo "Pubblicata: https://$OWNER.github.io/$REPO/ (online dopo 1-2 minuti)"
