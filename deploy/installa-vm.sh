#!/bin/bash
# =====================================================================
#  Prepara la VM per un ambiente della Pro Loco. Da lanciare con sudo da una
#  copia del repository sulla VM:
#
#    sudo deploy/installa-vm.sh staging 8092
#
#  Si può rilanciare (per esempio dopo aver aggiornato compose.yaml o
#  proloco-deploy): NON sovrascrive .env, dati, backup né authorized_keys.
#  Non tocca niente degli altri progetti presenti sulla VM.
# =====================================================================
set -euo pipefail

AMBIENTE="${1:-}"
PORTA="${2:-}"

[[ $EUID -eq 0 ]] || { echo "Lancialo con sudo" >&2; exit 1; }
case "$AMBIENTE" in staging|prod) ;; *) echo "Uso: $0 staging|prod <porta>" >&2; exit 2 ;; esac
[[ "$PORTA" =~ ^[0-9]{4,5}$ ]] || { echo "Uso: $0 staging|prod <porta>" >&2; exit 2; }

SORGENTE="$(cd "$(dirname "$0")/.." && pwd)"
DIR="/opt/proloco-$AMBIENTE"

docker compose version >/dev/null 2>&1 || { echo "Serve Docker con il plugin compose" >&2; exit 1; }

# --- Utente deploy: niente password, niente gruppo docker --------------
if ! id deploy >/dev/null 2>&1; then
    useradd --create-home --shell /bin/bash deploy
    echo "Creato l'utente deploy (password bloccata)"
fi
install -d -m 700 -o deploy -g deploy /home/deploy/.ssh
[[ -f /home/deploy/.ssh/authorized_keys ]] || install -m 600 -o deploy -g deploy /dev/null /home/deploy/.ssh/authorized_keys

# --- Script di deploy e permesso sudo limitato a quello ----------------
install -m 755 -o root -g root "$SORGENTE/deploy/proloco-deploy" /usr/local/bin/proloco-deploy

SUDOERS=/etc/sudoers.d/proloco-deploy
cat > "$SUDOERS.tmp" <<'EOF'
# L'utente deploy può lanciare come root solo lo script di deploy della Pro Loco
deploy ALL=(root) NOPASSWD: /usr/local/bin/proloco-deploy staging *, /usr/local/bin/proloco-deploy prod *
EOF
chmod 440 "$SUDOERS.tmp"
visudo -cf "$SUDOERS.tmp" >/dev/null
mv "$SUDOERS.tmp" "$SUDOERS"

# --- Cartella dell'ambiente --------------------------------------------
install -d -m 750 "$DIR" "$DIR/initdb"
install -d -m 700 "$DIR/backup"
install -m 644 "$SORGENTE/deploy/compose.yaml" "$DIR/compose.yaml"
install -m 755 "$SORGENTE/docker/01-crea-utenti.sh" "$DIR/initdb/01-crea-utenti.sh"

if [[ ! -f "$DIR/.env" ]]; then
    install -m 600 "$SORGENTE/deploy/env.esempio" "$DIR/.env"
    sed -i \
        -e "s/^AMBIENTE=.*/AMBIENTE=$AMBIENTE/" \
        -e "s/^PORTA_APP=.*/PORTA_APP=$PORTA/" \
        -e "s/^POSTGRES_PASSWORD=$/POSTGRES_PASSWORD=$(openssl rand -hex 24)/" \
        -e "s/^DB_OWNER_PASSWORD=$/DB_OWNER_PASSWORD=$(openssl rand -hex 24)/" \
        -e "s/^DB_APP_PASSWORD=$/DB_APP_PASSWORD=$(openssl rand -hex 24)/" \
        "$DIR/.env"
    echo "Creato $DIR/.env con password del database generate: compila le righe PROLOCO_ADMIN_*"
else
    echo "$DIR/.env esiste già: non lo tocco"
fi

# --- Aggiornamenti di sicurezza automatici ----------------------------
if ! dpkg -s unattended-upgrades >/dev/null 2>&1; then
    apt-get update -q && apt-get install -y -q unattended-upgrades
fi

cat <<EOF

Fatto. Prossimi passi per $AMBIENTE:
  1. Compila le righe PROLOCO_ADMIN_* in $DIR/.env
  2. Aggiungi la chiave pubblica di GitHub Actions in /home/deploy/.ssh/authorized_keys:
     command="sudo -n /usr/local/bin/proloco-deploy $AMBIENTE \"\$SSH_ORIGINAL_COMMAND\"",restrict ssh-ed25519 AAAA... github-$AMBIENTE
EOF
