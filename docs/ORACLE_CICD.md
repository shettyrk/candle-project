# GitHub main → Oracle Compute

Every push to `main`, including a merged pull request, runs the existing Java, frontend, Compose, browser and persistence tests on GitHub. A successful run packages the tested source as `oracle-<commit SHA>`. A systemd timer on the VM checks GitHub every two minutes, downloads the successful artifact for the current tip, builds on the VM's architecture, backs up PostgreSQL, applies the release and checks the public catalog. The timer can catch up after a VM restart. A failed build on GitHub leaves the running release in place. The VM needs outbound HTTPS to GitHub and its artifact download hosts. Production secrets stay on the VM.

## 1. Publish the project

The intended destination is the **private** repository `shettyrk/candle-project`. From a terminal with GitHub access, check the signed-in account. If the session expired, run `gh auth login --hostname github.com` and select the intended account.

```bash
gh api user --jq .login
gh auth setup-git
```

If you received the prepared Git bundle, start in a **new directory** by cloning the bundle with its absolute path. The bundle contains the initial main commit. Your VM environment file is provisioned separately.

```bash
git clone -b main /absolute/path/to/candle-project.bundle candle-release
cd candle-release
git remote remove origin
gh repo create shettyrk/candle-project --private --source=. --remote=origin --push
```

If you already have the project in a Git working tree with these changes committed on main, run just the `gh repo create` command there after checking `git remote -v`. If GitHub already created the intended repository, verify its owner and contents and use its HTTPS URL as `origin`, then `git push -u origin main`. Preserve existing remote history if Git reports divergence.

In **Settings → Actions → General**, enable Actions and allow the GitHub-owned and Docker actions used in the workflows. Confirm the default branch is main. The Oracle workflow uses read-only repository permissions. Image publication to GHCR runs in the separate `release.yml` workflow with its own package permissions.

## 2. Apply the branch rules

The supplied ruleset blocks force pushes and deletion of main. It permits normal direct pushes as requested. CI gates production deployment for both direct pushes and merges. A failing direct push can therefore appear on main while the last verified version keeps serving.

Run this once from the checkout with repository administration permission. On a later run, list existing rules first to avoid creating duplicates.

```bash
gh api --method POST repos/shettyrk/candle-project/rulesets \
  --input .github/rulesets/main.json --jq '{id,name,enforcement}'
gh api repos/shettyrk/candle-project/rulesets --jq '.[] | [.name,.enforcement] | @tsv'
```

Look for `Protect main history` with enforcement `active`. Private repositories need a GitHub plan that supports branch rulesets. If GitHub rejects the request, keep the repository private and check the account plan and admin permissions. The Actions deployment gate operates independently. [GitHub ruleset availability](https://docs.github.com/en/repositories/configuring-branches-and-merges-in-your-repository/managing-rulesets/about-rulesets)

## 3. Prepare the Oracle VM once

Complete steps 1–5 of the [Oracle deployment guide](ORACLE_DEPLOYMENT.md) on the target VM. The deployment agent expects a working `glow-and-wick` Compose project, a running PostgreSQL service, and `.env`, `Caddyfile` and `compose.override.yaml` under `/opt/glow`. Verify the public HTTPS catalog before enabling automatic releases. Use the same Ubuntu user that owns `/opt/glow`.

On GitHub, create a **fine-grained personal access token** limited to this repository with **Actions: Read** and **Contents: Read**. Record its expiry. This credential lets the VM check commits and download private workflow artifacts. [GitHub token permissions](https://docs.github.com/en/rest/authentication/permissions-required-for-fine-grained-personal-access-tokens)

From the workstation checkout, copy the deployment agent using the VM and SSH key from the Oracle guide.

```bash
scp -i "$KEY" deploy/oracle-sync.sh "ubuntu@$VM:/tmp/oracle-sync.sh"
```

On the VM, install the agent, verify noninteractive Docker access, and create its private environment file. These commands assume the standard OCI Ubuntu account with passwordless sudo. Changes to this account's code or Docker access can affect production.

```bash
sudo apt-get update
sudo apt-get install -y gh curl python3
sudo install -m 0755 /tmp/oracle-sync.sh /usr/local/bin/glow-oracle-sync
sudo -n docker compose version
sudo install -d -m 0700 /etc/glow
sudo touch /etc/glow/deploy.env
sudo chmod 600 /etc/glow/deploy.env
sudoedit /etc/glow/deploy.env
```

Enter these three lines, replacing the token and domain. Use the HTTPS origin without a trailing slash.

```dotenv
GH_REPO=shettyrk/candle-project
GH_TOKEN=YOUR_READ_ONLY_TOKEN
STORE_ORIGIN=https://shop.example.com
```

Install the service and timer on the VM.

```bash
sudo tee /etc/systemd/system/glow-deploy.service >/dev/null <<'UNIT'
[Unit]
Description=Deploy verified Glow and Wick main revision
After=network-online.target docker.service
Wants=network-online.target
Requires=docker.service

[Service]
Type=oneshot
User=ubuntu
EnvironmentFile=/etc/glow/deploy.env
ExecStart=/usr/local/bin/glow-oracle-sync
UNIT

sudo tee /etc/systemd/system/glow-deploy.timer >/dev/null <<'UNIT'
[Unit]
Description=Check GitHub for a verified store release

[Timer]
OnBootSec=1min
OnUnitInactiveSec=2min
Unit=glow-deploy.service

[Install]
WantedBy=timers.target
UNIT

sudo systemctl daemon-reload
sudo systemctl enable --now glow-deploy.timer
sudo systemctl start glow-deploy.service
sudo journalctl -u glow-deploy.service -n 30 --no-pager
```

## 4. Verify the first release and operate the pipeline

1. On your workstation, run `gh run list --workflow ci.yml --branch main`. Open the push run with `gh run view RUN_ID --web`. Both `test` and `Package verified main for Oracle` must pass. Pull requests run tests and produce no Oracle artifact.
2. On the VM, inspect `systemctl list-timers glow-deploy.timer` and `sudo journalctl -u glow-deploy.service -f`. A completed deployment logs the commit SHA. Compare `readlink /opt/glow/current` with `git rev-parse origin/main` after a fetch. GitHub reports packaging success; the VM journal and the public catalog confirm rollout.
3. For subsequent changes, commit and push normally to main or merge a pull request. If several commits arrive together, the timer targets the newest main tip. Use `cd /opt/glow/current` for Compose operations after the first automated release.
4. If CI fails, inspect the failed step and push a fix or rerun the failed jobs. For authentication failures, renew the read-only token in `/etc/glow/deploy.env` and restart the service. If a release artifact has expired, push a new commit to main to generate a fresh one.
5. For a failed VM rollout, inspect the journal and `sudo docker compose -p glow-and-wick ps -a` in the attempted release directory under `/opt/glow/releases`. Builds finish before service replacement. An error during migrations or container replacement can leave a partial rollout. Pause retries with `sudo systemctl stop glow-deploy.timer`, allow an active deployment to finish, and inspect service health. The `current` link identifies the last revision that passed the public check.
6. For a compatible rollback, revert the offending commit on main, push, and re-enable the timer with `sudo systemctl start glow-deploy.timer`. For incompatible schema changes, use the separate recovery VM and payment reconciliation procedure in the [Oracle recovery guide](ORACLE_DEPLOYMENT.md#6-back-up-restore-and-update). Before each rollout a database dump is written to `/opt/glow/backups`. Copy backups off-host, test restoration and set retention for old dumps, releases and build cache.
7. The VM agent is installed independently of releases. When `deploy/oracle-sync.sh` itself changes, review it and repeat the copy/install step. Host secrets, the Caddyfile and Compose override are managed on the VM.
