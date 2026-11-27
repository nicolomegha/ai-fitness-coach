# AI Fitness Coach — scaffold Release 0.1

Monorepo iniziale per web app fitness. Non è pronto per produzione.

## Stato reale
**Backend** (Spring Boot 3.4, Java 21, PostgreSQL + Flyway, autenticazione JWT Bearer stateless):

| Metodo | Path | Autenticazione | Note |
|---|---|---|---|
| `POST` | `/api/v1/auth/register` | No | Body `{email, password}` (password 12–128 caratteri). `201` con `{id, email}`; `409` con `{"error":"EMAIL_ALREADY_REGISTERED"}`. |
| `POST` | `/api/v1/auth/login` | No | Body `{email, password}`. `200` con `{id, email, accessToken, tokenType:"Bearer"}`; `401` con `{"error":"INVALID_CREDENTIALS"}`. |
| `GET` | `/api/v1/users/me` | Sì (Bearer) | Restituisce `{id, email}` letti dal token. |
| `GET` | `/api/v1/fitness/profile` | Sì (Bearer) | Profilo fitness dell'utente autenticato. `200` con il profilo; `404` se non è ancora stato compilato. |
| `PUT` | `/api/v1/fitness/profile` | Sì (Bearer) | Crea/aggiorna il profilo fitness (`heightCm`, `weightKg`, `birthDate`, `fitnessGoal`, `experienceLevel`, `trainingDaysPerWeek`). |
| `GET` | `/actuator/health` | No | Health check. |

Tutti gli altri path sono negati (`denyAll`). Il token JWT è firmato HS256, scade dopo 60 minuti e ha issuer `ai-fitness-coach`; non esistono refresh token né logout lato server.

Schema Flyway: `V1__initial_schema.sql` (users, user_profiles, user_goals, training_preferences, body_measurements) e `V2__create_fitness_profiles.sql` (fitness_profiles). Solo `users` e `fitness_profiles` sono usate dal codice.

**Frontend** (React + Vite): una pagina con due schede, **Accedi** e **Registrati**. Dopo la registrazione si passa al login con l'email già compilata; dopo il login il pannello carica il profilo fitness (`GET /api/v1/fitness/profile`): se manca mostra l'**onboarding** (altezza, peso, data di nascita, obiettivo, esperienza, allenamenti a settimana, con gli stessi limiti del backend), altrimenti un riepilogo con **Modifica profilo**. Email e **Esci** sono sempre in fondo al pannello. Il token è salvato in `sessionStorage` (sparisce chiudendo la scheda), la sessione si chiude da sola alla scadenza del JWT e se il backend risponde `401`. La dashboard non è ancora presente (l'anteprima è un placeholder statico).

**Non ancora implementati:** refresh token e logout lato server, API misurazioni, dashboard reale e AI.

## Prerequisiti
- Node.js 20+ e npm
- Java 21, Maven 3.9+
- Docker Desktop con Docker Compose

## Variabili d'ambiente
Le variabili vanno in un file `.env` nella root (già escluso da `.gitignore`). Parti dal modello:
```bash
cp .env.example .env
```
| Variabile | Usata da | Note |
|---|---|---|
| `POSTGRES_PASSWORD` | `docker-compose.yml` | Obbligatoria: senza, `docker compose up` fallisce. |
| `DB_PASSWORD` | backend | Deve coincidere con `POSTGRES_PASSWORD` (default `local_dev_only`, che non funziona con un DB creato con un'altra password). |
| `JWT_SECRET` | backend (`app.jwt.secret`) | Obbligatoria: stringa Base64 che decodifica ad almeno 32 byte, altrimenti il backend non parte. |
| `DB_URL` | backend | Facoltativa. Default `jdbc:postgresql://localhost:5433/fitness` (porta esposta da Compose). |
| `DB_USER` | backend | Facoltativa. Default `fitness`. |

Docker Compose legge `.env` automaticamente. **Il backend no:** `application.yml` non importa il file `.env`, quindi con `mvn spring-boot:run` le variabili vanno impostate nella shell prima dell'avvio. Esempio PowerShell (stessi valori del tuo `.env`):
```powershell
$env:DB_PASSWORD = '<stessa-password-di-POSTGRES_PASSWORD>'; $env:JWT_SECRET = '<stringa-base64-di-almeno-32-byte>'
mvn spring-boot:run
```
Per generare un `JWT_SECRET` adatto: `openssl rand -base64 32`.

## Avvio
Terminale 1, nella root (con `.env` presente):
```bash
docker compose up -d
```
Terminale 2 (con `DB_PASSWORD` e `JWT_SECRET` impostate come sopra):
```bash
cd backend
mvn spring-boot:run
```
Terminale 3:
```bash
cd frontend
npm install
npm run dev
```
Apri http://localhost:5173. Vite inoltra `/api` a `http://localhost:8080`.

## Prova endpoint
Registrazione:
```bash
curl -i -X POST http://localhost:8080/api/v1/auth/register -H 'Content-Type: application/json' -d '{"email":"test@example.com","password":"UnaPasswordLunga123!"}'
```
Login (la risposta contiene `accessToken`):
```bash
curl -s -X POST http://localhost:8080/api/v1/auth/login -H 'Content-Type: application/json' -d '{"email":"test@example.com","password":"UnaPasswordLunga123!"}'
# {"id":"...","email":"test@example.com","accessToken":"eyJ...","tokenType":"Bearer"}
```
Chiamata autenticata con il token:
```bash
TOKEN="<accessToken ottenuto dal login>"
curl -i http://localhost:8080/api/v1/users/me -H "Authorization: Bearer $TOKEN"
```

## Limitazioni e sicurezza
- **Solo sviluppo locale.** Le credenziali in `.env` sono dimostrative; non committare mai `.env`.
- Registrazione senza verifica email, rate limit o controllo race condition personalizzato; login senza rate limit né blocco dopo tentativi falliti: non esporre su Internet.
- JWT stateless senza revoca, logout o refresh token: un token resta valido fino alla scadenza (60 minuti).
- CSRF è disabilitato perché l'API usa solo token Bearer; andrà rivisto se si passerà a cookie.
- Il database contiene dati personali: non usare dati sanitari reali durante lo sviluppo iniziale.
- Non sono stati eseguiti test end-to-end.

## Prossimi incrementi
1. Chiarire il rapporto tra le tabelle di V1 non usate e `fitness_profiles`; valutare un vincolo di età minima lato backend.
2. API misurazioni autorizzate e trend.
3. Dashboard reale e test di integrazione.
