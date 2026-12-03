#!/usr/bin/env bash
# Prepara un server Ubuntu 24.04 appena creato. Da eseguire una volta come root:
#   bash setup-server.sh
# Installa Docker, attiva firewall e aggiornamenti di sicurezza automatici, crea l'utente "formaai"
# (con la stessa chiave SSH di root) e disattiva l'accesso SSH con password.
set -euo pipefail

if [ ! -s /root/.ssh/authorized_keys ]; then
  echo "Manca una chiave SSH per root: aggiungila prima, altrimenti perderesti l'accesso." >&2
  exit 1
fi

apt-get update
DEBIAN_FRONTEND=noninteractive apt-get -y upgrade
DEBIAN_FRONTEND=noninteractive apt-get -y install docker.io docker-compose-v2 git ufw unattended-upgrades fail2ban
systemctl enable --now docker
dpkg-reconfigure -f noninteractive unattended-upgrades

# Firewall: solo SSH e web. (Docker pubblica solo le porte 80 e 443 di Caddy; il database non è esposto.)
ufw default deny incoming
ufw default allow outgoing
ufw allow OpenSSH
ufw allow 80/tcp
ufw allow 443/tcp
ufw allow 443/udp
ufw --force enable

# Utente per l'app
if ! id formaai >/dev/null 2>&1; then
  adduser --disabled-password --gecos "" formaai
  usermod -aG docker formaai
  install -d -m 700 -o formaai -g formaai /home/formaai/.ssh
  install -m 600 -o formaai -g formaai /root/.ssh/authorized_keys /home/formaai/.ssh/authorized_keys
fi

# SSH solo con chiave
cat > /etc/ssh/sshd_config.d/10-formaai.conf <<'CONF'
PasswordAuthentication no
KbdInteractiveAuthentication no
PermitRootLogin prohibit-password
CONF
systemctl reload ssh

# Swap da 2 GB: margine per la compilazione delle immagini sui server con poca memoria
if ! swapon --show | grep -q /swapfile; then
  fallocate -l 2G /swapfile && chmod 600 /swapfile && mkswap /swapfile && swapon /swapfile
  echo '/swapfile none swap sw 0 0' >> /etc/fstab
fi

echo "Server pronto. Ora entra come utente formaai:  ssh formaai@$(hostname -I | awk '{print $1}')"
