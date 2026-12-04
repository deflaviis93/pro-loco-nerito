# Deploy sulla VM

Staging e produzione girano sulla stessa VM (Ubuntu, ARM), ognuno con il suo progetto
compose e il suo database in `/opt/proloco-<ambiente>/`. L'app è raggiungibile solo
tramite Cloudflare Tunnel, che punta a `127.0.0.1:<porta>`.

| Ambiente | Porta locale |
|---|---|
| produzione (`prod`) | 8091 |
| staging | 8092 |

| File | Dove finisce sulla VM | A cosa serve |
|---|---|---|
| `compose.yaml` | `/opt/proloco-<ambiente>/compose.yaml` | database + app, uguale per i due ambienti |
| `env.esempio` | `/opt/proloco-<ambiente>/.env` (600) | segreti e impostazioni dell'ambiente |
| `proloco-deploy` | `/usr/local/bin/proloco-deploy` | backup → pull → up → health check |
| `installa-vm.sh` | — | prepara (o aggiorna) la VM per un ambiente |

## Come funziona il deploy

1. GitHub Actions, dopo test e build verdi, si collega in SSH come utente `deploy`
   e invia solo il tag dell'immagine (es. `sha-<commit>`).
2. La chiave di GitHub ha una *forced command* in `authorized_keys`: qualunque cosa
   chieda il client, sulla VM parte solo `sudo proloco-deploy <ambiente> <tag>`.
   L'ambiente è fissato dalla chiave (una chiave per ambiente), il tag viene validato.
3. L'utente `deploy` non ha password, non è nel gruppo `docker` e con sudo può
   lanciare soltanto `proloco-deploy`.
4. `proloco-deploy` fa il backup del database (`backup/pre-deploy-*.dump`, ultimi 14),
   scarica l'immagine, riavvia l'app e aspetta che sia sana. Se non lo diventa esce
   con errore **senza tornare indietro da solo** (le migrazioni potrebbero aver già
   cambiato lo schema): si interviene a mano.

## Prima installazione di un ambiente (esempio: staging sulla porta 8092)

### 1. Sulla VM

```bash
git clone https://github.com/deflaviis93/pro-loco-nerito.git ~/pro-loco-nerito
cd ~/pro-loco-nerito
sudo deploy/installa-vm.sh staging 8092
sudo nano /opt/proloco-staging/.env        # compila le righe PROLOCO_ADMIN_* (dati inventati!)
```

Le password del database le genera lo script. Se `/etc/ssh/sshd_config` contiene
`AllowUsers` o `AllowGroups`, aggiungi `deploy`.

### 2. Sul tuo PC: la chiave di GitHub Actions per questo ambiente

```bash
ssh-keygen -t ed25519 -N '' -C github-staging -f proloco-staging-deploy
cat proloco-staging-deploy.pub
```

Sulla VM, in `/home/deploy/.ssh/authorized_keys`, una riga così (tutto su una riga):

```
command="sudo -n /usr/local/bin/proloco-deploy staging \"$SSH_ORIGINAL_COMMAND\"",restrict ssh-ed25519 AAAA... github-staging
```

Prova dal PC: deve rispondere `Tag dell'immagine non valido` e chiudere, senza shell.

```bash
ssh -i proloco-staging-deploy deploy@<host-vm> prova
```

### 3. Su GitHub: segreti dell'environment `staging`

La chiave dell'host si prende **dalla VM** (non da `ssh-keyscan`, che si fiderebbe
di chiunque risponda): `cat /etc/ssh/ssh_host_ed25519_key.pub`, e si scrive come
`<host-vm> ssh-ed25519 AAAA...` (con porta diversa da 22: `[<host-vm>]:<porta> ...`).

```bash
gh secret set DEPLOY_SSH_KEY --env staging < proloco-staging-deploy
gh secret set VM_HOST        --env staging          # indirizzo della VM
gh secret set VM_KNOWN_HOSTS --env staging          # riga della chiave dell'host
gh secret set VM_SSH_PORT    --env staging          # solo se diversa da 22
rm proloco-staging-deploy                           # la chiave privata resta solo su GitHub
```

Facoltativo: la variabile `URL_APP` dell'environment rende cliccabile il link del
deploy nella pagina di Actions.

### 4. Primo deploy

Al primo push su `develop` l'immagine viene creata su GHCR. Se il pacchetto nasce
privato, la VM non può scaricarlo: su GitHub, **Packages → pro-loco-nerito → Package
settings → Change visibility → Public**, poi rilancia il job `deploy-staging`.

## Aggiornare script e compose sulla VM

`installa-vm.sh` si può rilanciare: aggiorna `compose.yaml`, `proloco-deploy` e la
regola sudo, ma non tocca `.env`, dati, backup e `authorized_keys`.

```bash
cd ~/pro-loco-nerito && git pull && sudo deploy/installa-vm.sh staging 8092
```

## Operazioni a mano

```bash
cd /opt/proloco-staging
C="docker compose -p proloco-staging --env-file .env --env-file immagine.env"
$C ps                     # stato
$C logs -f app            # log dell'app
cat deploy.log            # storico dei deploy
# Ripristino di un backup (ATTENZIONE: sovrascrive il database)
$C exec -T db sh -c 'pg_restore -U "$POSTGRES_USER" -d "$POSTGRES_DB" --clean --if-exists' < backup/pre-deploy-AAAAMMGG-HHMMSS.dump
```
