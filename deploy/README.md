# Deployment manual

How to run ttt-registration with MariaDB on a Contabo VPS (Ubuntu), reachable over HTTPS, with a
database backup every 5 hours uploaded to Google Drive.

```
Internet ──443/80──▶ caddy (HTTPS, Let's Encrypt) ──▶ app:8080 ──▶ db (MariaDB 12.3)
                                                                     ▲
                       Google Drive ◀── rclone ── backup (every 5 h) ┘
```

Only Caddy is reachable from outside. The app and the database live in an internal Docker network.

| File | Purpose |
|---|---|
| `compose.yaml` | The four containers: `caddy`, `app`, `db`, `backup` |
| `Caddyfile` | HTTPS for your domain, blocks `/actuator` |
| `.env.example` | Template for `.env` (versions, domain, passwords) |
| `deploy.sh` | First start and every update; backs up the database before updating |
| `restore.sh` | Lists and restores backups |
| `backup/` | The backup container (`mariadb-dump` → gzip → rclone upload) |

**Never run `docker compose down -v`.** The `-v` deletes the database volume with all tournament data.

---

## 1. One-time server setup

Log in to the Contabo VPS as `root` (credentials come by email from Contabo).

### 1.1 Updates and a non-root user

```bash
apt update && apt upgrade -y
apt install -y unattended-upgrades git fail2ban
dpkg-reconfigure -plow unattended-upgrades   # "Yes": security updates install automatically
adduser ttt                    # choose a strong password, sudo asks for it
usermod -aG sudo ttt
```

`ttt` needs sudo: once root login is disabled (1.2), it is the only account that can log in.

From your laptop, copy your SSH key so you can log in without a password
(no key yet? `ssh-keygen -t ed25519`):

```bash
ssh-copy-id ttt@<server-ip>
```

Then log in as `ttt` (`ssh ttt@<server-ip>`) and check `sudo whoami` prints `root`. Use `ttt` for
everything below.

### 1.2 SSH hardening

Disable password and root login, so only your SSH key gets in.

> **Keep the root session open** until the tests below pass. If you lock yourself out anyway, use
> the VNC console in the Contabo control panel.

```bash
sudo tee /etc/ssh/sshd_config.d/00-hardening.conf > /dev/null <<'EOF'
PermitRootLogin no
PasswordAuthentication no
KbdInteractiveAuthentication no
PubkeyAuthentication yes
AllowUsers ttt
EOF

sudo sshd -t && sudo systemctl restart ssh
```

The `00-` prefix matters: sshd uses the first value it reads, and Ubuntu images often ship
`50-cloud-init.conf` with `PasswordAuthentication yes`. Check the effective settings:

```bash
sudo sshd -T | grep -E 'permitrootlogin|passwordauthentication|kbdinteractive'   # all "no"
```

Test from a **new** terminal on your laptop:

```bash
ssh ttt@<server-ip>                                # works (key)
ssh -o PubkeyAuthentication=no ttt@<server-ip>     # must fail: Permission denied (publickey)
ssh root@<server-ip>                               # must fail
```

Only then close the root session. Finally, let fail2ban block bots that keep trying
(Ubuntu enables the `sshd` jail by default):

```bash
sudo systemctl enable --now fail2ban
sudo fail2ban-client status sshd
```

Store your SSH private key (`~/.ssh/id_ed25519`) safely: without it, only the Contabo VNC console
gets you back in.

### 1.3 Firewall

```bash
sudo ufw allow OpenSSH
sudo ufw allow 80/tcp
sudo ufw allow 443/tcp
sudo ufw allow 443/udp
sudo ufw enable
```

> Docker bypasses ufw for ports it publishes. That is fine here: only Caddy publishes ports (80/443),
> and the database publishes none.

### 1.4 Install Docker

Official Docker packages for Ubuntu:

```bash
sudo apt-get install -y ca-certificates curl
sudo install -m 0755 -d /etc/apt/keyrings
sudo curl -fsSL https://download.docker.com/linux/ubuntu/gpg -o /etc/apt/keyrings/docker.asc
sudo chmod a+r /etc/apt/keyrings/docker.asc
echo "deb [arch=$(dpkg --print-architecture) signed-by=/etc/apt/keyrings/docker.asc] https://download.docker.com/linux/ubuntu $(. /etc/os-release && echo "${UBUNTU_CODENAME:-$VERSION_CODENAME}") stable" \
  | sudo tee /etc/apt/sources.list.d/docker.list > /dev/null
sudo apt-get update
sudo apt-get install -y docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin
sudo usermod -aG docker ttt
```

Log out and back in, then check: `docker run --rm hello-world`.

### 1.5 DNS

At your domain provider, create an **A record** for your subdomain (e.g. `anmeldung.example.de`)
pointing to the server's IPv4 address. If Contabo gave you an IPv6 address, also add an **AAAA record**.
Check from your laptop (can take a few minutes):

```bash
dig +short anmeldung.example.de    # must print the server IP
```

Caddy can only get the HTTPS certificate once this resolves to the server.

---

## 2. Create a release

Releases are built by GitHub Actions and pushed to DockerHub as `holzleube/ttt-registration:<version>`.

1. On GitHub: **Releases → Draft a new release**.
2. **Choose a tag** → type a new tag like `v1.0.0` (format `vMAJOR.MINOR.PATCH`), target `main`.
3. Write release notes (or click *Generate release notes*) → **Publish release**.
4. Watch **Actions → Build and Docker Image**. When it is green, the image `1.0.0` (and `latest`) is on DockerHub.

The server always runs an exact version (`APP_VERSION=1.0.0` in `.env`), never `latest`, so nothing
changes on the server until you deploy it.

---

## 3. Google Drive for backups (rclone)

The backup container uploads with [rclone](https://rclone.org). You log in to Google once on your
**laptop** (it needs a browser) and copy the result to the server.

1. Install rclone on your laptop: https://rclone.org/install/
2. Run `rclone config` and answer:
   - `n` (new remote), name: **`gdrive`**
   - Storage: **`drive`** (Google Drive)
   - `client_id` / `client_secret`: leave empty
   - scope: **`drive.file`** – rclone can then only see files it uploaded itself, not the rest of your Drive
   - `service_account_file`: empty, advanced config: `n`
   - auto config: `y` → the browser opens → log in to Google and allow access
   - shared drive: `n` → confirm with `y`
3. Show the result: `rclone config show gdrive` and copy the whole block, starting with `[gdrive]`.

On the server (after step 4.1 below):

```bash
cd /opt/ttt/ttt-registration/deploy
mkdir -p rclone
nano rclone/rclone.conf        # paste the [gdrive] block
chmod 700 rclone && chmod 600 rclone/rclone.conf
```

Backups land in the folder **`ttt-backups`** in your Google Drive and are deleted after 30 days.

---

## 4. First deployment

### 4.1 Get the deployment files

```bash
sudo mkdir -p /opt/ttt && sudo chown ttt:ttt /opt/ttt
git clone https://github.com/table-tennis-tournament/ttt-registration.git /opt/ttt/ttt-registration
cd /opt/ttt/ttt-registration
git checkout v1.0.0            # the release you want to run
cd deploy
```

### 4.2 Configure

```bash
cp .env.example .env
chmod 600 .env
nano .env
```

| Variable | Value |
|---|---|
| `APP_VERSION` | the release without `v`, e.g. `1.0.0` |
| `DOMAIN` | your subdomain, e.g. `anmeldung.example.de` |
| `MARIADB_ROOT_PASSWORD`, `MARIADB_PASSWORD` | generate each with `openssl rand -base64 24` |
| `ADMIN_PASSWORD` | the password for the `admin` login (used only on the very first start) |
| `SATURDAY_URL`, `SUNDAY_URL` | click-tt tournament export URLs for the automatic import |
| `HEALTHCHECK_URL` | see 4.3 |

Store all passwords in your password manager.

### 4.3 Backup monitoring (healthchecks.io)

1. Create a free account at https://healthchecks.io.
2. **Add Check** → Schedule *Simple*: Period **5 hours**, Grace Time **1 hour**.
3. Copy the ping URL (`https://hc-ping.com/…`) into `HEALTHCHECK_URL` in `.env`.

You get an email when a backup fails or when no backup arrived in time.

### 4.4 Start

```bash
./deploy.sh
```

This pulls the images, builds the backup container, starts everything and waits until the app is
healthy. On the first start:

- Flyway creates the database schema.
- The app creates the user **`admin`** with `ADMIN_PASSWORD`.
- Caddy fetches the HTTPS certificate.

Open `https://<your-domain>` and log in as `admin`.

### 4.5 Check the backup once

```bash
docker compose exec backup backup.sh
```

Then check that a file `ttt-<date>.sql.gz` is in Google Drive under `ttt-backups`, and that
healthchecks.io shows the check as *up*.

---

## 5. Updating to a new release

1. Create a release on GitHub (section 2) and wait for the green Action.
2. On the server:

```bash
cd /opt/ttt/ttt-registration
git fetch --tags
git checkout v1.1.0
cd deploy
./deploy.sh 1.1.0
```

`deploy.sh` first backs up the database, then pulls the new images, and only then writes the new
version to `.env` and restarts. If the backup or the pull fails, nothing is changed. Database
migrations of the new version run automatically on startup.

**Rolling back:** `git checkout v1.0.0 && ./deploy.sh 1.0.0`. This only works if the newer
version did not change the database schema. Otherwise restore the backup made before the update
(section 6).

**Avoid updating during a tournament day.**

---

## 6. Backups and restore

- A backup runs **every 5 hours** (counted from when the backup container started) and **before every
  `./deploy.sh`**.
- Each backup is a complete database dump: players, clubs, disciplines, **payment status** and logins.
- Uploads older than **30 days** are deleted automatically.
- Manual backup at any time: `docker compose exec backup backup.sh`

> Re-importing the click-tt tournament export restores registrations, but **not** payment status
> and not the logins. Only a database backup has those.

### Restore

```bash
cd /opt/ttt/ttt-registration/deploy
./restore.sh --list                                 # backups on Google Drive, newest last
./restore.sh ttt-2026-12-05T15-00-00Z.sql.gz        # downloads it and asks for confirmation
```

The restore stops the app, **replaces all data** with the backup and starts the app again. Type
`restore` when asked.

Restore with the same release that made the backup, or a newer one. Newer releases migrate the
schema forward on startup.

### If the server is lost

1. Order a new VPS and repeat sections 1, 3 and 4 (with the same `.env` values from your password manager).
2. Point DNS to the new IP.
3. `./restore.sh --list` and `./restore.sh <newest file>`.

---

## 7. Everyday commands

Run them in `/opt/ttt/ttt-registration/deploy`:

| What | Command |
|---|---|
| Status | `docker compose ps` |
| App logs | `docker compose logs -f app` |
| Backup logs | `docker compose logs backup` |
| Restart the app | `docker compose restart app` |
| Stop everything (data is kept) | `docker compose stop` |
| Start again | `docker compose up -d` |
| Database shell | `docker compose exec db sh -c 'MYSQL_PWD="$MARIADB_ROOT_PASSWORD" mariadb -uroot ttvettlingen24'` |

## 8. Troubleshooting

| Problem | Check |
|---|---|
| Browser shows a certificate error | DNS points to the server (`dig +short <domain>`), ports 80/443 open (`sudo ufw status`), `docker compose logs caddy` |
| `deploy.sh` says the app did not become healthy | `docker compose logs app`. On a fresh database, `ADMIN_PASSWORD` must be set. |
| Login with `ADMIN_PASSWORD` does not work | `ADMIN_PASSWORD` is only used on the very first start. Changing it later has no effect. |
| healthchecks.io email: backup failed | `docker compose exec backup backup.sh` shows the error. `didn't find section in config file ("gdrive")` means `rclone/rclone.conf` is missing. `invalid_grant` means the Google login expired, so redo section 3. |
| `deploy.sh` fails with `manifest unknown` | The release image does not exist: check the version and the GitHub Action. |
