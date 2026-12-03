# FormaAI in produzione (un server, Docker)

Tutto su un piccolo server Linux: **Caddy** (HTTPS automatico, serve l'app e inoltra `/api`), **backend** Spring Boot
e **PostgreSQL**. Solo le porte 80 e 443 sono pubbliche; il database non è raggiungibile da Internet.
In esecuzione occupa circa 450 MB di memoria: basta un server da 2 vCPU e 4 GB.

```
Internet ──443──▶ web (Caddy) ──/api──▶ backend:8080 ──▶ db:5432
                      └── app (file statici, PWA)
```

## Cosa serve

| | Esempio | Costo indicativo |
|---|---|---|
| Server Ubuntu 24.04, 2 vCPU, 4 GB, in UE | Hetzner Cloud CX23 (Norimberga, Falkenstein o Helsinki) | circa 6 €/mese + IVA |
| Dominio | `tuodominio.it` da un registrar qualsiasi | circa 10 €/anno |
| SMTP per le email di servizio | Brevo, piano gratuito | 0 € |
| Chiave AI | Groq (quella che usi già) | 0 € (limiti gratuiti) |

## 1. Server e dominio

1. Crea il server (Ubuntu 24.04) aggiungendo la tua **chiave SSH pubblica**. Se non ne hai una, su Windows:
   `ssh-keygen -t ed25519`, poi carica il contenuto di `%USERPROFILE%\.ssh\id_ed25519.pub`.
2. Dal registrar del dominio aggiungi un record **A** (ed eventualmente **AAAA**) che punta all'IP del server,
   per esempio `app.tuodominio.it`.
3. Prepara il server (una volta sola):

   ```bash
   scp deploy/setup-server.sh root@IP_DEL_SERVER:
   ssh root@IP_DEL_SERVER "bash setup-server.sh"
   ```

   Installa Docker, firewall, aggiornamenti di sicurezza automatici e fail2ban; crea l'utente `formaai`;
   disattiva l'accesso SSH con password.

## 2. Codice sul server (repository privato)

Il server legge il repository con una **deploy key** in sola lettura, valida solo per questo repository:

```bash
ssh formaai@IP_DEL_SERVER
ssh-keygen -t ed25519 -N "" -f ~/.ssh/github_deploy
cat ~/.ssh/github_deploy.pub
```

Su GitHub: repository → **Settings → Deploy keys → Add deploy key**, incolla la chiave, **senza** permesso di scrittura. Poi:

```bash
printf 'Host github.com\n  IdentityFile ~/.ssh/github_deploy\n' >> ~/.ssh/config
git clone git@github.com:nicolomegha/ai-fitness-coach.git
cd ai-fitness-coach/deploy
```

## 3. Configurazione e segreti

```bash
cp .env.example .env
bash generate-secrets.sh >> .env   # password del database, JWT, chiavi VAPID
nano .env
```

In `.env`:

- **togli le righe vuote** dei segreti in cima (restano quelli aggiunti in fondo da `generate-secrets.sh`);
- `DOMAIN`, `GROQ_API_KEY`, i dati SMTP e i contatti (`VAPID_SUBJECT`, `MAIL_FROM`, `OFF_USER_AGENT`).

`.env` resta solo sul server: non va su git e non va condiviso. Conservane una copia in un posto sicuro (es. un
password manager): senza `POSTGRES_PASSWORD` e le chiavi VAPID il ripristino è più complicato.

**Email (Brevo):** crea l'account, verifica il dominio aggiungendo i record DNS che indica (SPF, DKIM, DMARC),
poi prendi i dati SMTP da *SMTP & API*. Senza dominio verificato le email finiscono nello spam.

## 4. Avvio

```bash
docker compose up -d --build
docker compose ps        # backend "healthy" dopo circa un minuto
docker compose logs -f backend
```

Apri `https://DOMAIN`: il certificato HTTPS arriva da solo al primo accesso. Le migrazioni del database partono
all'avvio del backend.

**Solo per te:** registra il tuo account e conferma l'email, poi in `.env` metti `REGISTRATION_OPEN=false` e
riavvia il backend con `docker compose up -d backend`. Da quel momento nessuno può più iscriversi; tu accedi come sempre.

## 5. Aggiornare l'app

```bash
cd ~/ai-fitness-coach && git pull && cd deploy && docker compose up -d --build
```

Il backend resta fermo qualche decina di secondi mentre riparte. Gli utenti ricevono la nuova versione dell'app
alla riapertura (il service worker si aggiorna da solo).

## 6. Backup

Copia giornaliera del database, conservata 14 giorni in `~/backups`:

```bash
crontab -e
# aggiungi:
30 3 * * * /home/formaai/ai-fitness-coach/deploy/backup.sh >> /home/formaai/backup.log 2>&1
```

Ripristino: `gunzip -c ~/backups/formaai-AAAA-MM-GG.sql.gz | docker compose exec -T db psql -U fitness -d fitness`.

I backup sullo stesso server non proteggono dalla perdita del server: attiva anche i **backup automatici del
provider** (su Hetzner circa +20% del prezzo) o copia periodicamente `~/backups` altrove.

## Controlli utili

| Cosa | Comando |
|---|---|
| Stato dei servizi | `docker compose ps` |
| Log del backend | `docker compose logs --tail 200 backend` |
| Salute del backend | `docker compose exec backend wget -qO- http://127.0.0.1:8081/actuator/health` |
| Memoria usata | `docker stats --no-stream` |
| Spazio disco | `df -h` e `docker system df` |
| Pulizia immagini vecchie | `docker image prune -f` |

## Prima di aprire agli utenti

- L'app tratta dati sulla salute (categoria particolare per il GDPR): aggiorna l'informativa privacy con titolare,
  contatto e fornitori reali (hosting, SMTP, Groq negli USA) e falla rivedere.
- Prova da telefono: registrazione con email vera, conferma, accesso, installazione, notifiche.
- Parti con pochi utenti di fiducia e controlla log e memoria per qualche giorno.
