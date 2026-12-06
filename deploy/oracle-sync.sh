#!/usr/bin/env bash
set -euo pipefail
umask 077

root=/opt/glow
: "${GH_REPO:?Set GH_REPO to owner/repository}"
: "${STORE_ORIGIN:?Set STORE_ORIGIN to the public HTTPS origin}"
cd "$root"
exec 9>.oracle-deploy.lock
flock -n 9 || exit 0

main_sha() { gh api "repos/$GH_REPO/commits/main" --jq .sha; }
sha=$(main_sha)
[[ $sha =~ ^[0-9a-f]{40}$ ]]
if [[ -L current && $(readlink current) == releases/"$sha"-* ]]; then exit 0; fi

# Match the push, workflow and exact revision. Ignore PR and manual builds.
run=$(gh api "repos/$GH_REPO/actions/workflows/ci.yml/runs?branch=main&event=push&head_sha=$sha&per_page=1" \
  --jq '.workflow_runs[0] | select(.conclusion == "success") | .id // empty')
if [[ -z $run ]]; then echo "Waiting for successful CI on $sha"; exit 0; fi

for file in .env Caddyfile compose.override.yaml; do test -s "$root/$file"; done
mkdir -p releases backups
release=$(mktemp -d "$root/releases/$sha-XXXXXX")
# Active containers may bind-mount files from this directory after rollout starts.
keep=false
trap 'if [[ $keep == false ]]; then rm -rf -- "$release"; fi' EXIT
cd "$release"
gh run download "$run" --repo "$GH_REPO" --name "oracle-$sha" --dir .
(umask 022; tar -xzf store.tar.gz)
rm store.tar.gz
for file in .env Caddyfile compose.override.yaml; do ln -s "$root/$file" "$file"; done
sed -e 's/X-Forwarded-For \$remote_addr/X-Forwarded-For $http_x_forwarded_for/' \
    -e 's/X-Forwarded-Proto \$scheme/X-Forwarded-Proto $http_x_forwarded_proto/' \
    deploy/nginx.conf > nginx.oci.conf
chmod 644 nginx.oci.conf
dc=(sudo -n docker compose -p glow-and-wick)
"${dc[@]}" config --quiet
"${dc[@]}" build backend frontend
if [[ $(main_sha) != "$sha" ]]; then echo "main advanced during build"; exit 0; fi
backup="$root/backups/pre-$sha-$(date -u +%Y%m%dT%H%M%SZ).dump"
"${dc[@]}" exec -T postgres sh -ec 'pg_dump -Fc -U "$POSTGRES_USER" "$POSTGRES_DB"' > "$backup.partial"
mv "$backup.partial" "$backup"
keep=true
"${dc[@]}" up -d --no-build --wait --wait-timeout 300 postgres redis backend frontend edge
"${dc[@]}" restart frontend
curl --fail --silent --show-error --retry 8 --retry-all-errors http://127.0.0.1:8080/actuator/health/readiness
curl --fail --silent --show-error --max-time 30 --retry 3 "$STORE_ORIGIN/api/v1/products" |
  python3 -c 'import json,sys; json.load(sys.stdin)'
ln -sfn "releases/${release##*/}" "$root/.next-current"
mv -Tf "$root/.next-current" "$root/current"
echo "Deployed $sha from Actions run $run"
