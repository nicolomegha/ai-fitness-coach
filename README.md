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
| `PUT` | `/api/v1/fitness/profile` | Sì (Bearer) | Crea/aggiorna il profilo fitness (`heightCm`, `weightKg`, `birthDate`, `fitnessGoal`, `experienceLevel`, `trainingDaysPerWeek`). Tutti obbligatori; `birthDate` deve corrispondere a un'età tra **18 e 120 anni** (l'app è per maggiorenni). Valori non validi → `400`. |
| `POST` | `/api/v1/measurements` | Sì (Bearer) | Nuova misurazione `{measuredAt?, weightKg?, waistCm?, hipCm?, chestCm?}`: almeno un valore; peso 20–500 kg, circonferenze 30–300 cm; `measuredAt` facoltativo (default: adesso), non nel futuro. `201` con la misurazione e header `Location`. |
| `GET` | `/api/v1/measurements?limit=100` | Sì (Bearer) | Storico dell'utente dal più recente; `limit` 1–365 (default 100). |
| `GET` | `/api/v1/measurements/trend?days=30` | Sì (Bearer) | Andamento negli ultimi `days` giorni (7–365, default 30): per ogni metrica `start`, `latest`, `change` (`latest − start`), date e `count`; `null` se nel periodo non ci sono valori. |
| `DELETE` | `/api/v1/measurements/{id}` | Sì (Bearer) | Elimina una propria misurazione: `204`; `404` se non esiste o è di un altro utente. |
| `GET` | `/api/v1/coach/advice/latest` | Sì (Bearer) | Ultimo consiglio del coach: `200`, oppure `404` se non ne è mai stato generato uno. |
| `POST` | `/api/v1/coach/advice` | Sì (Bearer) | Genera un nuovo consiglio (vedi "Coach"): `201` con `source` `RULES` o `AI`; `409 PROFILE_REQUIRED`; solo con Claude `429 COACH_COOLDOWN` con `Retry-After` e `502 COACH_UNAVAILABLE` se il servizio AI fallisce. |
| `GET` | `/actuator/health` | No | Health check. |

Tutti gli altri path sono negati (`denyAll`); `/error` è aperto solo perché Spring possa restituire il codice d'errore corretto (es. `400`) invece di `403`, senza esporre dettagli. Il token JWT è firmato HS256, scade dopo 60 minuti e ha issuer `ai-fitness-coach`; non esistono refresh token né logout lato server.

Schema Flyway: `V1__initial_schema.sql` (users e prime tabelle), `V2__create_fitness_profiles.sql` (fitness_profiles), `V3__cleanup_schema.sql` (rimuove le tabelle di V1 mai usate — user_profiles, user_goals, training_preferences — e rende obbligatori i campi del profilo), `V4__weight_from_measurements.sql` (crea la prima misurazione per i profili che non ne hanno e allinea il peso dei profili), `V5__create_coach_advice.sql` (consigli del coach). Tabelle attuali: `users`, `fitness_profiles`, `body_measurements` (misurazioni corporee) e `coach_advice`.

**Coach:** due implementazioni dietro la stessa API, scelte **solo da configurazione** (nessuna modifica al codice per passare dall'una all'altra in rilascio):
- **A regole (predefinito, gratuito):** il backend stima l'andamento del peso con una retta di regressione sulle ultime 4 settimane (o sui 90 giorni se i dati sono pochi), lo confronta con obiettivo, esperienza e giorni di allenamento e produce sintesi, osservazioni, 2-4 suggerimenti e un'avvertenza se il peso cambia più dell'1% a settimana o se c'è sottopeso con obiettivo di dimagrimento. Nessun servizio esterno, risposta immediata, nessun intervallo minimo.
- **Claude (facoltativo, a pagamento):** con `ANTHROPIC_API_KEY` impostata, invia a `claude-opus-5-5` (SDK Java ufficiale `com.anthropic:anthropic-java`) gli stessi dati come testo — **niente email, nome o identificativi** — e riceve un consiglio con output strutturato garantito conforme a `CoachAdvice`. Il system prompt vieta diagnosi, farmaci e diete drastiche; è attivo il fallback lato server in caso di rifiuto. Tra due consigli dello stesso utente c'è un intervallo minimo (default 10 minuti) per contenere i costi.

`COACH_PROVIDER`: `auto` (default: Claude se c'è la chiave, altrimenti a regole), `rules` (sempre gratuito, anche con la chiave), `anthropic` (sempre Claude: il backend non parte senza chiave). Ogni consiglio viene salvato e riletto senza rigenerarlo; l'interfaccia indica se è "Automatico" o "AI · Claude".

**Peso unico:** la fonte di verità del peso sono le misurazioni; `fitness_profiles.weight_kg` ne è una copia allineata dal backend. Una nuova misurazione con il peso, se è la più recente, aggiorna il profilo (una retrodatata no); eliminando l'ultima, il profilo torna alla precedente. Salvare il profilo con un peso diverso dall'ultima misurazione crea una misurazione di adesso (così il peso dell'onboarding compare nel grafico).

**Frontend** (React + Vite):
- **Da non autenticati:** pagina di presentazione con due schede, **Accedi** e **Registrati**; dopo la registrazione si passa al login con l'email già compilata.
- **Dopo il login — dashboard:** selettore di periodo (7/30/90 giorni, 1 anno); riquadri con peso attuale, vita e numero di misurazioni, con le variazioni del periodo da `GET /measurements/trend` (neutre, senza verde/rosso: se calare è un bene dipende dall'obiettivo); grafico SVG del peso con crosshair, tooltip e navigazione da tastiera (frecce, Inizio/Fine, Esc); storico in tabella, che è anche la vista accessibile dei dati, con eliminazione a conferma in due passaggi.
- **Colonna laterale:** modulo **Nuova misurazione** (data, peso, vita, fianchi, petto; almeno un valore) e pannello profilo: **onboarding** se il profilo manca, altrimenti riepilogo con **Modifica profilo**; email ed **Esci** in fondo.
- Il token è salvato in `sessionStorage` (sparisce chiudendo la scheda); la sessione si chiude alla scadenza del JWT o se il backend risponde `401`.

**Non ancora implementati:** refresh token e logout lato server; storico dei consigli del coach (oggi si vede solo l'ultimo).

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
| `ANTHROPIC_API_KEY` | backend (`app.coach.anthropic-api-key`) | Facoltativa: con `COACH_PROVIDER=auto` attiva il coach Claude al posto di quello a regole. Si crea su console.anthropic.com; ogni consiglio con Claude è a pagamento. |
| `COACH_PROVIDER` | backend | Facoltativa: `auto` (default), `rules` o `anthropic` (vedi "Coach"). |
| `COACH_COOLDOWN_MINUTES` | backend | Facoltativa. Minuti minimi tra due consigli con Claude dello stesso utente (default `10`). |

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
Misurazioni:
```bash
curl -i -X POST http://localhost:8080/api/v1/measurements -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' -d '{"weightKg":77.2,"waistCm":87}'
curl -s http://localhost:8080/api/v1/measurements -H "Authorization: Bearer $TOKEN"
curl -s "http://localhost:8080/api/v1/measurements/trend?days=30" -H "Authorization: Bearer $TOKEN"
```

## Limitazioni e sicurezza
- **Solo sviluppo locale.** Le credenziali in `.env` sono dimostrative; non committare mai `.env`.
- Registrazione senza verifica email, rate limit o controllo race condition personalizzato; login senza rate limit né blocco dopo tentativi falliti: non esporre su Internet.
- JWT stateless senza revoca, logout o refresh token: un token resta valido fino alla scadenza (60 minuti).
- CSRF è disabilitato perché l'API usa solo token Bearer; andrà rivisto se si passerà a cookie.
- Il database contiene dati personali: non usare dati sanitari reali durante lo sviluppo iniziale.
- Il coach a regole non invia dati all'esterno. Con il coach Claude, profilo e misurazioni (senza dati identificativi) vengono inviati ad Anthropic: prima di attivarlo con utenti reali servono informativa privacy e consenso per i dati relativi alla salute.
- I consigli del coach (a regole o AI) non sostituiscono un medico; l'interfaccia lo dice esplicitamente.

## Test
**Backend** (cartella `backend`):
```bash
mvn test     # test unitari e di sicurezza (MockMvc), veloci, senza Docker
mvn verify   # in più i test di integrazione *IT.java: richiedono Docker in esecuzione
```
I test di integrazione (`ApiIT`) avviano un PostgreSQL 16 in Docker con Testcontainers, applicano le migrazioni Flyway e chiamano l'API con richieste HTTP vere: schema, autenticazione, profilo, misurazioni, isolamento tra utenti, peso unico e codici d'errore reali (`400` e non `403`). Testcontainers è fissato alla 1.21.4 perché la 1.20.x non è compatibile con Docker 29.

**Frontend** (cartella `frontend`):
```bash
npm test             # una volta
npm run test:watch   # in ascolto durante lo sviluppo
```
Vitest + Testing Library (jsdom): funzioni di calcolo (età, formattazione, scala del grafico) e componenti (login/registrazione, modulo profilo, modulo misurazioni, storico, grafico con tastiera). Le chiamate al backend sono simulate.

**End-to-end nel browser** (cartella `frontend`, con database e backend avviati):
```bash
npm run test:e2e
```
Playwright esegue nel browser vero, su desktop e su telefono (Pixel 7), il percorso completo: registrazione, login, onboarding, peso dell'onboarding nel grafico, nuova misurazione, eliminazione, ricaricamento, uscita; più credenziali sbagliate e assenza di scorrimento orizzontale. Ogni test crea un utente nuovo. In locale usa il Chrome installato; avvia il frontend se non è già attivo.

**CI su GitHub Actions** (`.github/workflows/ci.yml`): a ogni push su `main` e a ogni pull request partono tre job — *Backend* (`mvn verify`, con i test di integrazione), *Frontend* (test e build) e, se passano, *End-to-end* (PostgreSQL come servizio, backend dal jar, Playwright con Chromium). In caso di errore i report vengono allegati all'esecuzione.

## Prossimi incrementi
1. Rate limit su login e registrazione, verifica email.
2. Informativa privacy e consenso esplicito, necessari prima di attivare il coach Claude con utenti reali.
3. Storico dei consigli e valutazione della loro qualità su un insieme di casi di prova (eval).
