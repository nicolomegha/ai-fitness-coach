# AI Fitness Coach — scaffold Release 0.1

Monorepo iniziale per web app fitness. **Stato reale:** pagina React di registrazione, endpoint backend `POST /api/v1/auth/register`, persistenza PostgreSQL e schema Flyway. **Non ancora implementati:** login, sessioni, onboarding, misurazioni API, dashboard reale e AI. Non è pronto per produzione.

## Prerequisiti
- Node.js 20+ e npm
- Java 21, Maven 3.9+
- Docker Desktop con Docker Compose

## Avvio
Terminale 1, nella root:
```bash
docker compose up -d
```
Terminale 2:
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
```bash
curl -i -X POST http://localhost:8080/api/v1/auth/register -H 'Content-Type: application/json' -d '{"email":"test@example.com","password":"UnaPasswordLunga123!"}'
```

## Limitazioni e sicurezza
- **Solo sviluppo locale.** Le credenziali DB in Compose sono dimostrative.
- Registrazione senza verifica email, rate limit o controllo race condition personalizzato: non esporre su Internet.
- Tutti gli endpoint diversi da registrazione e health sono negati; nessuna autenticazione utente è ancora disponibile.
- La configurazione CSRF è temporanea e deve essere rivista insieme al sistema di sessione/cookie.
- Il database contiene dati personali: non usare dati sanitari reali durante lo sviluppo iniziale.
- Non sono stati eseguiti test end-to-end o build Maven in questo ambiente.

## Prossimi incrementi
1. Login/logout con sessione cookie sicura e protezione CSRF.
2. DTO onboarding, vincoli di età e transazione di salvataggio.
3. API misurazioni autorizzate e trend.
4. Dashboard reale e test di integrazione.
