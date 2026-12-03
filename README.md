# FormaAI

**Coach di allenamento e alimentazione che impara dai tuoi dati.** Diario dei pasti con foto e codice a barre, allenamento guidato con progressione dei carichi, check-in settimanale che ricalcola gli obiettivi sul fabbisogno reale, menu e lista della spesa, e un coach in chat che conosce profilo, pasti e allenamenti. Web app installabile sul telefono (PWA), in italiano.

<p align="center">
  <img src="docs/screenshots/demo.gif" alt="FormaAI sul telefono: anelli di oggi, check-in, diario, menu, lista della spesa, progressi e allenamento guidato" width="300">
</p>

| Oggi | Check-in settimanale | Diario | Allenamento guidato |
|---|---|---|---|
| <img src="docs/screenshots/phone-home.png" alt="Pagina Oggi con gli anelli di calorie, proteine e allenamenti" width="200"> | <img src="docs/screenshots/phone-checkin.png" alt="Check-in della settimana con peso medio, calorie, proteine, allenamenti e consigli" width="200"> | <img src="docs/screenshots/phone-diary.png" alt="Diario alimentare di oggi con calorie e macronutrienti" width="200"> | <img src="docs/screenshots/phone-workout.png" alt="Allenamento in corso con i carichi della volta scorsa e il suggerimento di progressione" width="200"> |
| **Menu settimanale** | **Lista della spesa** | **Progressi** | **Coach** |
| <img src="docs/screenshots/phone-menu.png" alt="Menu settimanale generato sugli obiettivi" width="200"> | <img src="docs/screenshots/phone-shopping.png" alt="Lista della spesa divisa per reparto" width="200"> | <img src="docs/screenshots/phone-progress.png" alt="Progressi: peso, vita e obiettivi giornalieri" width="200"> | <img src="docs/screenshots/phone-chat.png" alt="Chat con il coach con domande suggerite" width="200"> |

<img src="docs/screenshots/desktop-home.png" alt="FormaAI su desktop" width="100%">

> Le immagini vengono dall'account demo (dati inventati): `node scripts/seed-demo.mjs`, poi `node frontend/scripts/capture-screenshots.mjs`.

## Cosa fa

- **Obiettivi che si adattano.** Calorie e macro partono dal profilo (Mifflin-St Jeor) e, con abbastanza diario e pesate, passano al fabbisogno osservato: quello che mangi confrontato con come cambia il peso.
- **Diario veloce.** Database alimenti, ricerca, recenti, codice a barre (Open Food Facts, lettore nel browser con fallback WebAssembly) e stima da foto o descrizione con un modello di visione.
- **Allenamento guidato.** Piano costruito su attività, attrezzatura e durata scelte; in palestra mostra i carichi della volta scorsa, suggerisce la progressione (doppia progressione) e tiene il timer di recupero, che resta esatto anche se il telefono va in standby.
- **Check-in del lunedì.** Riepilogo della settimana con cosa è andato bene, fino a 4 consigli concreti e, se gli obiettivi sono cambiati, il perché e la proposta di rigenerare il menu.
- **Menu e spesa.** Menu settimanale sugli obiettivi, sostituzione dei singoli alimenti, lista della spesa per reparto con i cibi cotti convertiti nel peso da comprare.
- **Coach in chat.** Risposte basate sui dati dell'utente; le modifiche al menu proposte in chat si applicano solo dopo conferma.
- **App sul telefono.** Installabile, consultabile offline, promemoria push (diario, allenamento, pesata, check-in).

## Scelte tecniche

- **Privacy by design.** Consensi separati e versionati per dati sanitari e AI (registro storico), nessuna chiamata AI senza consenso (un unico punto di controllo nel backend), export completo dei dati e cancellazione dell'account. Gli alimenti cercati online non portano dati personali.
- **Sessioni sicure.** Token di accesso di 15 minuti e token di rinnovo in cookie HttpOnly SameSite=Strict che ruota a ogni uso; il riuso di un token già usato chiude tutte le sessioni di quel login. Token monouso (verifica email, reset password) salvati solo come hash; limiti ai tentativi persistiti nel database.
- **Web Push senza librerie.** Cifratura RFC 8291 (aes128gcm) e firma VAPID ES256 con la sola JDK, verificate sull'esempio dell'RFC; endpoint ammessi solo verso i servizi push noti (niente SSRF).
- **Robustezza.** Quote AI giornaliere atomiche, request id nei log, metriche Prometheus su porta di gestione separata, errori con codici stabili per il frontend.
- **Qualità.** CI su GitHub Actions: test unitari e di integrazione (PostgreSQL vero) per il backend, test dei componenti per il frontend, end-to-end Playwright su desktop e mobile. I test non fanno chiamate AI reali.

## Architettura

```mermaid
flowchart TB
  subgraph Client["Telefono / browser"]
    direction LR
    UI["React 19 + TypeScript<br/>Vite · PWA installabile"]
    SW["Service worker<br/>offline + notifiche"]
  end
  subgraph Backend["Backend · Spring Boot 3.4 · Java 21"]
    direction LR
    SEC["Spring Security<br/>JWT + refresh a rotazione"]
    MOD["Profilo e obiettivi · diario · allenamento<br/>check-in · menu · coach · privacy"]
    GUARD["Consenso AI<br/>+ quote giornaliere"]
    SCHED["Promemoria"] --> PUSH["Web Push<br/>RFC 8291 + VAPID"]
    SEC --> MOD --> GUARD
  end
  subgraph Ext["Dati e servizi esterni"]
    direction LR
    DB[("PostgreSQL<br/>Flyway")]
    GROQ["Groq<br/>LLM + visione"]
    OFF["Open Food Facts"]
    MAIL["SMTP"]
    PS["Servizi push<br/>Apple · Google · Mozilla"]
  end
  UI -- "REST /api/v1" --> SEC
  MOD --> DB
  MOD --> OFF
  MOD --> MAIL
  GUARD --> GROQ
  PUSH --> PS -.-> SW
```

**Stack:** Java 21 · Spring Boot 3.4 · Spring Security · PostgreSQL · Flyway · React 19 · TypeScript · Vite · Workbox · Vitest · Playwright · Docker Compose · GitHub Actions.

## Avvio rapido

```bash
cp .env.example .env            # poi compila i valori (vedi "Variabili d'ambiente")
docker compose up -d            # PostgreSQL + Mailpit
cd backend && mvn spring-boot:run
cd frontend && npm install && npm run dev   # http://localhost:5173
node scripts/seed-demo.mjs      # facoltativo: account demo con 8 settimane di dati
```

L'account demo è `demo@formaai.test`; la password è in `scripts/seed-demo.mjs` (vale solo in locale). Lo script non fa chiamate AI.

## Demo statica (senza server)

Una versione da far provare a chiunque, pubblicabile su un hosting statico gratuito: l'interfaccia vera con un finto backend dentro il browser e i dati dell'account demo. Il codice del server non serve e non viene pubblicato.

```bash
node scripts/seed-demo.mjs && node scripts/record-demo.mjs   # con il backend avviato: registra le risposte vere
cd frontend && npm run build:demo                           # build in frontend/dist-demo
```

- Le letture vengono dalle risposte registrate (`frontend/src/demo/fixtures.json`); pasti, pesate, allenamenti e menu si modificano davvero in memoria e aggiornano i riepiloghi. Ricaricando si riparte da capo.
- L'orologio della demo resta al giorno della registrazione, così settimana, check-in e anelli sono sempre coerenti.
- Chat e stime da foto o testo rispondono con esempi dichiarati; i promemoria push non ci sono.
- La build normale (`npm run build`) non contiene niente della demo.

---

## Documentazione tecnica

Stato del progetto: prototipo funzionante, non ancora in produzione. Per pubblicarlo su un server con HTTPS c'è la guida [`deploy/README.md`](deploy/README.md) (Docker, Caddy, backup); prima di aprire agli utenti serve la revisione legale dell'informativa privacy.

### API e funzioni
**Backend** (Spring Boot 3.4, Java 21, PostgreSQL + Flyway, autenticazione JWT Bearer stateless):

| Metodo | Path | Autenticazione | Note |
|---|---|---|---|
| `POST` | `/api/v1/auth/register` | No | Body `{email, password, healthDataConsent, aiConsent?}` (password 12–128 caratteri; `healthDataConsent` deve essere `true`, `aiConsent` facoltativo). Registra i due consensi. `201` con `{id, email}`; `409` con `{"error":"EMAIL_ALREADY_REGISTERED"}`; `400` senza consenso. |
| `POST` | `/api/v1/auth/login` | No | Body `{email, password}`. `200` con `{id, email, accessToken, tokenType:"Bearer", emailVerified}` e il cookie di rinnovo `formaai_refresh` (HttpOnly, SameSite=Strict, `Path=/api/v1/auth`, 30 giorni); `401 INVALID_CREDENTIALS`; `429 TOO_MANY_ATTEMPTS` con `retryAfterSeconds` dopo 5 errori in 15 minuti per email (o 20 per IP). |
| `POST` | `/api/v1/auth/refresh` | Cookie | Nuovo token di accesso (15 minuti) e nuovo cookie: il token di rinnovo ruota a ogni uso. Un token già usato chiude tutte le sessioni nate dallo stesso login. `401 INVALID_REFRESH`. |
| `POST` | `/api/v1/auth/logout` | Cookie | Revoca la sessione di questo dispositivo e cancella il cookie. `204`. |
| `POST` | `/api/v1/auth/verify-email` | No | `{token}` dal link `?verify=` ricevuto per email (vale 48 ore, una volta). `204`; `400 INVALID_TOKEN`. |
| `POST` | `/api/v1/auth/password/forgot` | No | `{email}`: invia il link `?reset=` (30 minuti, una volta). Risponde sempre `202`, anche per email non registrate. Max 3 richieste/ora per email, 10 per IP. |
| `POST` | `/api/v1/auth/password/reset` | No | `{token, password}`: nuova password, conferma l'email, chiude tutte le sessioni. `204`; `400 INVALID_TOKEN`. |
| `GET` | `/api/v1/users/me` | Sì (Bearer) | `{id, email, emailVerified}`. |
| `POST` | `/api/v1/users/me/password` | Sì (Bearer) | `{currentPassword, newPassword}`: chiude le altre sessioni e restituisce token e cookie nuovi per questa. `403 WRONG_PASSWORD`; `429` dopo 5 errori. |
| `POST` | `/api/v1/users/me/verification` | Sì (Bearer) | Invia di nuovo il link di conferma. `202`; `409 ALREADY_VERIFIED`; `503` se l'email non è partita. |
| `GET` | `/api/v1/users/me/consents` | Sì (Bearer) | `{currentVersion, healthData, ai}`: per ciascun consenso `granted`, `upToDate` (riferito all'informativa in vigore), `version`, `at`. |
| `POST` | `/api/v1/users/me/consents` | Sì (Bearer) | `{type: HEALTH_DATA \| AI_PROCESSING, granted}`: registra una nuova scelta (le precedenti restano nel registro) e restituisce lo stato. |
| `GET` | `/api/v1/users/me/export` | Sì (Bearer) | Tutti i dati dell'utente in JSON da scaricare (`formaai-dati-AAAA-MM-GG.json`): account, profilo, misure, diario, allenamenti, piani, menu, consigli, storico dei consensi. |
| `DELETE` | `/api/v1/users/me` | Sì (Bearer) | `{password}`: elimina definitivamente l'account e, a cascata, tutti i dati. `204`; `403 WRONG_PASSWORD`. |
| `GET` | `/api/v1/notifications` | Sì (Bearer) | `{available, publicKey, devices, reminders}`: notifiche push configurate sul server, chiave VAPID pubblica, dispositivi iscritti e promemoria. |
| `POST` | `/api/v1/notifications/subscriptions` | Sì (Bearer) | Iscrizione del browser (`PushSubscription.toJSON()`: `{endpoint, keys: {p256dh, auth}}`). Solo endpoint HTTPS dei servizi push noti (Google, Mozilla, Apple, Microsoft), contro le richieste verso indirizzi interni. `204`; `400 INVALID_SUBSCRIPTION`. |
| `DELETE` | `/api/v1/notifications/subscriptions` | Sì (Bearer) | `{endpoint}`: il dispositivo non riceve più notifiche (anche uscendo dall'account). `204`. |
| `PUT` | `/api/v1/notifications/reminders` | Sì (Bearer) | `{timezone, diaryEnabled, diaryTime, workoutEnabled, workoutDays (1 = lunedì), workoutTime, weighEnabled, weighDay, weighTime}` con orari `HH:mm`. `400 INVALID_REMINDERS`. |
| `POST` | `/api/v1/notifications/test` | Sì (Bearer) | Notifica di prova a tutti i dispositivi dell'utente (5 all'ora). `{sent}`; `409 NO_SUBSCRIPTION`; `503 PUSH_NOT_CONFIGURED`. |
| `GET` | `/api/v1/fitness/profile` | Sì (Bearer) | Profilo fitness dell'utente autenticato. `200` con il profilo; `404` se non è ancora stato compilato. |
| `PUT` | `/api/v1/fitness/profile` | Sì (Bearer) | Crea/aggiorna il profilo fitness (`heightCm`, `weightKg`, `birthDate`, `fitnessGoal`, `experienceLevel`, `trainingDaysPerWeek`, `sex` `MALE`/`FEMALE`, `activityLevel` `SEDENTARY`/`LIGHT`/`ACTIVE`/`VERY_ACTIVE`, cioè l'attività quotidiana esclusi gli allenamenti). Tutti obbligatori; `birthDate` deve corrispondere a un'età tra **18 e 120 anni** (l'app è per maggiorenni). Valori non validi → `400`. Nei profili creati prima della V6 `sex` e `activityLevel` possono essere `null`. Facoltative, per il menu consigliato: `dietType` (`OMNIVORE`/`PESCATARIAN`/`VEGETARIAN`/`VEGAN`), `excludedFoods` (fra `LACTOSE`, `GLUTEN`, `NUTS`, `EGGS`, `FISH`, `SHELLFISH`, `SOY`), `mealsPerDay` (3–5); se mancano restano quelle salvate (predefinite: onnivora, nessuna esclusione, 4 pasti). |
| `GET` | `/api/v1/fitness/targets` | Sì (Bearer) | Obiettivi giornalieri calcolati al momento dal profilo (vedi "Obiettivi"): calorie, proteine/carboidrati/grassi, fibre, acqua, allenamenti a settimana, più i passaggi del calcolo (`bmrKcal`, `activityFactor`, `tdeeKcal`, `adjustmentKcal`, `expectedWeeklyChangeKg`) e `notes`. `409 PROFILE_REQUIRED` senza profilo; `409 PROFILE_INCOMPLETE` con `missing` se mancano sesso o attività. |
| `POST` | `/api/v1/measurements` | Sì (Bearer) | Nuova misurazione `{measuredAt?, weightKg?, waistCm?, hipCm?, chestCm?}`: almeno un valore; peso 20–500 kg, circonferenze 30–300 cm; `measuredAt` facoltativo (default: adesso), non nel futuro. `201` con la misurazione e header `Location`. |
| `GET` | `/api/v1/measurements?limit=100` | Sì (Bearer) | Storico dell'utente dal più recente; `limit` 1–365 (default 100). |
| `GET` | `/api/v1/measurements/trend?days=30` | Sì (Bearer) | Andamento negli ultimi `days` giorni (7–365, default 30): per ogni metrica `start`, `latest`, `change` (`latest − start`), date e `count`; `null` se nel periodo non ci sono valori. |
| `DELETE` | `/api/v1/measurements/{id}` | Sì (Bearer) | Elimina una propria misurazione: `204`; `404` se non esiste o è di un altro utente. |
| `GET` | `/api/v1/coach/advice/latest` | Sì (Bearer) | Ultimo consiglio del coach: `200`, oppure `404` se non ne è mai stato generato uno. |
| `POST` | `/api/v1/coach/advice` | Sì (Bearer) | Genera un nuovo consiglio con il coach a regole (vedi "Coach"): `201`; `409 PROFILE_REQUIRED`. |
| `POST` | `/api/v1/coach/chat` | Sì (Bearer) | Chat con il coach su Groq. Body `{messages:[{role:"user"|"assistant", content}]}` (max 40 messaggi da 2.000 caratteri, l'ultimo dell'utente; il server non salva la conversazione). `200` con `{reply, remainingToday}`; `409 PROFILE_REQUIRED`; `429 CHAT_DAILY_LIMIT` o `CHAT_RATE_LIMITED` con `Retry-After`; `503 CHAT_NOT_CONFIGURED` senza chiave Groq; `502 CHAT_UNAVAILABLE`. |
| `GET` | `/api/v1/nutrition/day?date=yyyy-mm-dd` | Sì (Bearer) | Pasti di un giorno (default oggi, fuso di Roma) con `totals` e `targets` (obiettivi; `null` se il profilo manca o è incompleto). |
| `GET` | `/api/v1/nutrition/history?days=7` | Sì (Bearer) | Totali dei giorni con almeno un pasto negli ultimi `days` (7–90) e media sui giorni registrati. |
| `POST` | `/api/v1/nutrition/entries` | Sì (Bearer) | Aggiunge un alimento `{eatenOn, meal (BREAKFAST/LUNCH/DINNER/SNACK), name, brand?, grams?, kcal, proteinG, carbsG, fatG, fiberG?, source (BASE/OFF/AI/MANUAL), sourceRef?}` con i valori **della porzione** (un decimale). `201`; `400` se non valido, `400 FUTURE_DATE` oltre domani. |
| `DELETE` | `/api/v1/nutrition/entries/{id}` | Sì (Bearer) | `204`; `404` se non esiste o è di un altro utente. |
| `GET` | `/api/v1/nutrition/foods/search?q=` | Sì (Bearer) | `q` di 2–60 caratteri. `{base, recent, products, productsUnavailable}`: alimenti di base interni (valori per 100 g), già usati dall'utente e, da 3 caratteri, prodotti di Open Food Facts senza valori (`needsDetails`). Se Open Food Facts non risponde, `productsUnavailable: true` e il resto funziona. |
| `GET` | `/api/v1/nutrition/foods/products/{codice}` | Sì (Bearer) | Valori per 100 g di un prodotto Open Food Facts. `404` se non esiste o non ha le calorie; `502 FOODS_UNAVAILABLE`. |
| `GET` | `/api/v1/nutrition/foods/recent` | Sì (Bearer) | Alimenti già registrati (senza doppioni), con i valori per 100 g ricavati dalla porzione. |
| `GET` | `/api/v1/nutrition/plan` | Sì (Bearer) | Menu settimanale attivo (`null` se assente) e `today`, giorno della settimana (1 = lunedì). |
| `POST` | `/api/v1/nutrition/plan` | Sì (Bearer) | Nuovo menu di 7 giorni: con la chiave Groq lo sceglie l'AI (3 al giorno per utente), altrimenti, o se l'AI non risponde, è a regole. `201`; `409 PROFILE_REQUIRED` / `PROFILE_INCOMPLETE`. |
| `POST` | `/api/v1/nutrition/plan/apply` | Sì (Bearer) | `{planId?, day (1–7), meal (indice), eatenOn}`: aggiunge al diario gli alimenti di quel pasto con grammi e valori. `201` con le righe create; `404 PLAN_NOT_FOUND`; `400 FUTURE_DATE`. |
| `GET` | `/api/v1/nutrition/plan/shopping-list?days=1&days=2` | Sì (Bearer) | Lista della spesa del menu attivo (tutti i giorni se `days` manca): grammi sommati, cibi cotti convertiti nel peso da comprare (riso, pasta, lenticchie), voci per reparto con quantità comode (`quantity`: "1,1 kg", "6 uova", "600 ml"). `404 PLAN_NOT_FOUND`. |
| `GET` | `/api/v1/checkins/latest` | Sì (Bearer) | Check-in della settimana conclusa (lunedì-domenica, fuso di Roma), calcolato e salvato la prima volta: peso medio e variazione, giorni di diario, calorie e proteine medie sui giorni completi, allenamenti, obiettivi (e se sono cambiati), `menuOutdated`, `highlights`, `suggestions` (max 4). `204` senza profilo completo. |
| `GET` | `/api/v1/checkins` | Sì (Bearer) | Ultimi 12 check-in. |
| `POST` | `/api/v1/checkins/{weekStart}/seen` | Sì (Bearer) | Segna il check-in come letto. `204`; `404`. |
| `GET` | `/api/v1/nutrition/plan/alternatives?day=&meal=&item=` | Sì (Bearer) | Fino a 8 alternative all'alimento indicato (indici): stesso tipo e uso, ammesse da dieta ed esclusioni, prima la stessa famiglia (pesce, carne...), con i grammi per le stesse calorie. |
| `POST` | `/api/v1/nutrition/plan/swap` | Sì (Bearer) | `{planId?, from, to, day (1–7 o 0 = tutta la settimana), meal (BREAKFAST/LUNCH/DINNER/SNACK o null = tutti)}`: sostituisce l'alimento con grammi ricalcolati e restituisce il menu aggiornato. `400 INVALID_SWAP` se il sostituto non è ammesso; `404 FOOD_NOT_IN_PLAN`. |
| `POST` | `/api/v1/nutrition/estimate` | Sì (Bearer) | Stima con l'AI `{description}` (3–500 caratteri): `{items:[{name, grams, kcal, proteinG, carbsG, fatG, fiberG}], remainingToday}`. Non salva nulla. `503 AI_NOT_CONFIGURED`, `429 ESTIMATE_DAILY_LIMIT` / `AI_RATE_LIMITED` con `Retry-After`, `502 AI_UNAVAILABLE`. |
| `POST` | `/api/v1/nutrition/estimate/photo` | Sì (Bearer) | `{image, note?}`: foto del pasto in JPEG base64 (circa 2 MB al massimo; l'app la ridimensiona e converte sempre in JPEG, perché il modello non legge bene il PNG), nota facoltativa (max 300 caratteri). Stessa risposta e stessa quota della stima da testo. La foto va a Groq con il consenso AI e non viene salvata. `400 INVALID_IMAGE` se non è un JPEG; `403 AI_CONSENT_REQUIRED`. |
| `GET` | `/api/v1/training/exercises?q=` | Sì (Bearer) | Catalogo esercizi (chiave, nome, gruppo, tipo `STRENGTH`/`BODYWEIGHT`/`CARDIO`); con `q` solo quelli che corrispondono. |
| `GET` | `/api/v1/training/workouts?from=&to=` | Sì (Bearer) | Allenamenti dal più recente (default ultimi 30 giorni, intervallo massimo 366) con esercizi, serie, `totalSets` e `volumeKg`. |
| `POST` | `/api/v1/training/workouts` | Sì (Bearer) | `{performedOn, title, durationMin?, perceivedEffort? (1–10), notes?, planId?, planDay?, sets:[{exerciseKey?, exerciseName, reps?, weightKg?, durationSec?, distanceKm?}]}`; ogni serie ha ripetizioni oppure tempo/distanza. Un nome uguale a un esercizio del catalogo viene collegato al catalogo. `201`; `400 FUTURE_DATE` / `INVALID_PLAN`; `404 UNKNOWN_EXERCISE`. |
| `DELETE` | `/api/v1/training/workouts/{id}` | Sì (Bearer) | `204`; `404` se non esiste o è di un altro utente. |
| `GET` | `/api/v1/training/summary?weeks=8` | Sì (Bearer) | Allenamenti, minuti e volume per settimana (1–52 settimane, da lunedì) e obiettivo settimanale del profilo. |
| `GET` | `/api/v1/training/exercises/used` | Sì (Bearer) | Esercizi registrati nell'ultimo anno, con `id` (chiave del catalogo o `custom:nome`). |
| `GET` | `/api/v1/training/progress?exercise=` | Sì (Bearer) | Per data: carico e ripetizioni della serie migliore, massimale stimato (Epley, serie fino a 12 ripetizioni), volume, durata e distanza. `404 UNKNOWN_EXERCISE`. |
| `GET` | `/api/v1/training/plan` | Sì (Bearer) | Piano attivo (`null` se assente) e settimana in corso: allenamenti fatti, obiettivo, sessioni del piano già svolte. |
| `POST` | `/api/v1/training/plan` | Sì (Bearer) | Nuovo piano dalle preferenze di allenamento: con la chiave Groq e il consenso AI lo prepara l'AI (`source: AI`, 5 al giorno per utente); senza, oltre il limite o con una risposta AI non valida usa le regole (`RULES`). Ogni sessione ha `type` e `minutes`. `201`; `409 PROFILE_REQUIRED` / `NO_TRAINING_DAYS`. |
| `GET` | `/api/v1/training/plan/sessions/{day}?planId=` | Sì (Bearer) | Sessione del piano pronta per la modalità allenamento: per ogni esercizio serie, ripetizioni, recupero, `last` (data e serie dell'ultima volta, negli ultimi 180 giorni) e `suggestion` (`weightKg`, `reps` o `durationSec`, `text`). `404 PLAN_NOT_FOUND`. |
| `GET` | `/api/v1/training/preferences` | Sì (Bearer) | `{activities: [{type, days}], otherActivity, equipment, sessionMinutes, saved}`; con `saved: false` i valori predefiniti (palestra, giorni del profilo, 60 minuti). |
| `PUT` | `/api/v1/training/preferences` | Sì (Bearer) | Salva le scelte. Tipi: `GYM`, `BODYWEIGHT`, `HIIT`, `RUNNING`, `CYCLING`, `SWIMMING`, `WALKING`, `YOGA`, `PILATES`, `MOBILITY`, `OTHER` (con `otherActivity`, max 60 caratteri), da 1 a 7 giorni ciascuno e al massimo 7 in tutto; attrezzatura tra `GYM`, `DUMBBELLS`, `KETTLEBELL`, `BANDS`, `BAR`, `BIKE`, `POOL`; durata 20/30/45/60/90. La somma dei giorni diventa i giorni di allenamento del profilo. `400 INVALID_PREFERENCES` con `reason` (es. `MISSING_EQUIPMENT_SWIMMING`, `TOO_MANY_DAYS`). |
| `GET` | `/api/v1/overview` | Sì (Bearer) | Panoramica per la pagina "Oggi": obiettivi, pasti di oggi, settimana di allenamento con la prossima sessione del piano, ultimo peso e variazione su 7 giorni, i 7 giorni (calorie, proteine, allenamenti, peso), giorni di diario di fila e ultimo consiglio del coach. |
| `GET` | `/actuator/health` | No | Health check. |

Tutti gli altri path sono negati (`denyAll`); `/error` è aperto solo perché Spring possa restituire il codice d'errore corretto (es. `400`) invece di `403`, senza esporre dettagli. Il token JWT è firmato HS256, scade dopo 60 minuti e ha issuer `ai-fitness-coach`; non esistono refresh token né logout lato server.

Schema Flyway: `V1__initial_schema.sql` (users e prime tabelle), `V2__create_fitness_profiles.sql` (fitness_profiles), `V3__cleanup_schema.sql` (rimuove le tabelle di V1 mai usate — user_profiles, user_goals, training_preferences — e rende obbligatori i campi del profilo), `V4__weight_from_measurements.sql` (crea la prima misurazione per i profili che non ne hanno e allinea il peso dei profili), `V5__create_coach_advice.sql` (consigli del coach), `V6__profile_sex_activity.sql` (sesso e attività quotidiana nel profilo, per il fabbisogno calorico), `V7__create_food_entries.sql` (diario alimentare), `V8__create_training.sql` (allenamenti, serie e piani), `V9__diet_preferences_and_meal_plans.sql` (preferenze alimentari nel profilo e menu settimanali). Tabelle attuali: `users`, `fitness_profiles`, `body_measurements` (misurazioni corporee), `coach_advice`, `food_entries`, `meal_plans`, `workouts`, `workout_sets` e `training_plans`.

**Diario alimentare — sezione "Alimentazione":** quattro pasti al giorno, totali confrontati con gli obiettivi, ultimi 7 giorni. Si aggiunge cibo in tre modi:
- *Cerca*: alimenti di base interni (circa 100, valori medi per 100 g in `backend/src/main/resources/nutrition/base-foods.csv`), alimenti già usati e prodotti confezionati di [Open Food Facts](https://world.openfoodfacts.org) (dati aperti ODbL; ricerca su search.openfoodfacts.org, valori dall'API v2 del prodotto, risultati in cache per un'ora). Si sceglie la quantità e l'app calcola i valori della porzione.
- *Descrivi con AI*: "pasta al pomodoro e una mela" → Groq stima porzioni e valori in formato JSON; il backend scarta valori assurdi e ricalcola le calorie se non tornano con i macronutrienti; l'utente corregge prima di salvare. Limite di 20 stime per utente al giorno, separato dalla chat.
- *Manuale*: nome, calorie e macronutrienti.

Ogni riga salva i valori della porzione mangiata, così i totali restano corretti anche se la fonte cambia.

**Menu settimanale — scheda "Menu settimanale" in Alimentazione:** 7 giorni con i pasti scelti nel profilo (3, 4 o 5), costruiti su calorie e proteine obiettivo, obiettivo, tipo di dieta ed esclusioni. Nei giorni di allenamento (distribuiti nella settimana secondo i giorni del profilo) +150 kcal dai carboidrati, compensate nei giorni di riposo: la media resta l'obiettivo. Si usano solo alimenti dell'elenco interno, filtrati con le loro etichette (carne, pesce, crostacei, latticini, uova, glutine, frutta secca, soia, miele, alcol); calorie e macronutrienti li calcola sempre il backend.
- Con la chiave Groq l'AI sceglie piatti e grammi; il backend scarta alimenti non ammessi, riscala le porzioni sul giorno e rifinisce ogni pasto (aggiunge un contorno se manca il carboidrato, centra le calorie). Se l'AI non risponde, rifiuta o il limite di 3 al giorno è finito, si usa il menu a regole.
- Il menu a regole (`RuleMealPlanner`) compone colazione (carboidrato, fonte proteica, frutta), pranzo e cena (proteine, carboidrato, verdura, olio) e spuntini a rotazione; i grammi risolvono calorie e proteine del pasto e una rifinitura porta le calorie del pasto vicino all'obiettivo. È testato su tutte le combinazioni di dieta, esclusioni, pasti e allenamenti: ogni giorno entro il 12% dall'obiettivo, media settimanale entro l'8%.
- "Aggiungi al diario di oggi" su ogni pasto inserisce gli alimenti con grammi e valori.
- **Modifiche al menu** (`MealPlanEditor`): l'icona "Sostituisci" accanto a ogni alimento mostra le alternative (stesso tipo, ammesse, stesse calorie) e applica il cambio a quel pasto o a tutta la settimana. In chat basta chiedere ("non mi piace il salmone", "a colazione niente latticini"): se il messaggio parla di cambiare il menu, Groq ricava le sostituzioni (in JSON) e il backend le valida (alimento presente nel menu, sostituto ammesso); il coach risponde con una proposta e i pulsanti "Applica al menu" / "No, grazie". Nulla cambia senza conferma; conta come un messaggio della chat.

**Oggi — pagina iniziale:** tre riquadri (calorie e proteine di oggi rispetto agli obiettivi, prossima sessione del piano e allenamenti della settimana, peso con la variazione su 7 giorni), ognuno con il pulsante verso la sezione giusta; "La tua settimana" con le calorie dei 7 giorni a barre e l'obiettivo tratteggiato (oggi più chiaro perché in corso; tooltip anche da tastiera) e una tabella con calorie, proteine, allenamenti e peso giorno per giorno; il primo suggerimento dell'ultimo consiglio del coach. Tutto da una sola richiesta (`/overview`). Chi non ha ancora un profilo trova qui il pulsante "Compila il profilo".

**Profilo — menu utente in alto a destra:** l'icona apre un menu (email dell'account, "Il tuo profilo", "Esci"; Esc, frecce e clic fuori per usarlo da tastiera). La pagina "Il tuo profilo" mostra i dati salvati, permette di modificarli (o di compilarli la prima volta) e affianca gli obiettivi giornalieri che ne derivano e l'account con il pulsante per uscire. Il profilo non occupa più la colonna laterale delle altre sezioni.

**Registrare i pasti più in fretta:** nel pannello "Aggiungi" del diario, *Cerca* ha **"Scansiona codice a barre"**: la fotocamera posteriore inquadra il codice e la lettura avviene sul dispositivo (lettore del browser dove c'è, altrimenti ZXing in WebAssembly servito dall'app, senza CDN); al server arriva solo il numero, che apre direttamente la porzione del prodotto da Open Food Facts. Senza fotocamera si può fotografare il codice o scriverlo. *Foto o testo* accetta una **foto del piatto** (scattata o dalla galleria) con una nota facoltativa ("porzione grande", "ne ho lasciato metà"): l'AI riconosce gli alimenti e stima porzioni e valori, che l'utente controlla e corregge prima di salvare.

**Check-in settimanale e lista della spesa:** ogni lunedì in *Oggi* compare il check-in della settimana appena conclusa (aperto finché non lo leggi): peso medio rispetto alla settimana prima, calorie e proteine medie rispetto agli obiettivi, giorni registrati, allenamenti fatti su quelli previsti, cosa è andato bene e fino a 4 consigli concreti (`CheckInCalculator`, regole sul tuo obiettivo). Se l'obiettivo calorico è cambiato dall'ultimo check-in spiega perché (fabbisogno osservato o nuovo peso) e, se il menu era calcolato su calorie diverse di oltre il 5%, propone "Rigenera il menu". Il check-in si salva la prima volta, quindi la storia non cambia correggendo dati vecchi; promemoria push facoltativo il lunedì alle 9. Nel *Menu settimanale*, "Lista della spesa": giorni a scelta (di default da oggi a domenica), voci per reparto da spuntare (ricordate sul dispositivo), copia o condividi.

**App installabile e promemoria (PWA):** FormaAI si installa sulla schermata Home (manifest, icone, service worker `frontend/sw/sw.ts`) e si apre a tutto schermo, anche senza connessione: il service worker mette in cache solo i file dell'interfaccia, mai le risposte dell'API con i dati personali; offline compare un avviso. Nel profilo, sezione "App e promemoria": pulsante "Installa l'app" (Chrome, Edge) o istruzioni per iPhone (Safari → Condividi → Aggiungi alla schermata Home), notifiche push per dispositivo, notifica di prova e promemoria che partono solo se servono: diario senza pasti oggi, giorno di allenamento senza allenamento registrato, pesata settimanale senza peso da 6 giorni. Il backend controlla ogni minuto nel fuso dell'utente (`ReminderScheduler`), non invia nulla senza consenso ai dati sulla salute e una sola volta al giorno per tipo anche con più istanze. Le notifiche usano lo standard Web Push con la crittografia del JDK (`WebPush`: RFC 8291 verificata sull'esempio ufficiale, VAPID RFC 8292); il servizio push del browser non può leggerne il contenuto. Toccando una notifica l'app si apre nella sezione giusta (`?view=`). "Esci" disattiva le notifiche su quel dispositivo. Su iPhone servono iOS 16.4+ e l'app installata.

**Chat con il coach — in ogni pagina:** il pulsante "Chiedi al coach" in basso a destra apre la chat in un pannello sopra la pagina (a schermo intero su mobile), senza cambiare sezione; si chiude con la X o con Esc e il focus torna al pulsante. Il pannello resta in memoria quando è chiuso: conversazione, bozza e risposte in arrivo non si perdono cambiando sezione. Il coach conosce anche il menu consigliato di oggi e può proporre modifiche al menu settimanale (vedi sopra).

**Allenamenti — sezione "Allenamenti":**
- *Questa settimana*: allenamenti fatti rispetto ai giorni del profilo e sessioni del piano già svolte, ognuna con "Inizia".
- *Registra allenamento*: esercizi dal catalogo interno (circa 100, `backend/src/main/resources/training/exercises.csv`, con l'attrezzatura minima di ciascuno) o personalizzati; serie con ripetizioni e kg, oppure minuti e km per il cardio (secondi per plank e simili). Partendo da una sessione del piano, esercizi e numero di serie sono già pronti.
- *Le tue scelte*: che allenamento fare, anche più tipi combinati con i giorni per ciascuno (palestra con pesi, corpo libero, circuiti/HIIT, corsa, ciclismo, nuoto, camminata/trekking, yoga, pilates, mobilità e stretching, oppure "Altro" a testo libero come boxe o tennis), l'attrezzatura disponibile e la durata della sessione. La prima volta compaiono al posto del piano; poi un riepilogo con "Modifica scelte". Un tipo che richiede attrezzatura mancante (nuoto senza piscina, palestra senza palestra) non si può salvare.
- *Il tuo piano*: costruito sulle scelte. Con la chiave Groq e il consenso AI lo genera l'AI dal profilo (età, sesso, obiettivo, esperienza), dalle scelte e dagli allenamenti delle ultime 4 settimane, usando solo esercizi del catalogo possibili con l'attrezzatura (voci libere solo per "Altro"); la risposta viene validata (sessioni per tipo, esercizi noti, serie e recuperi nei limiti) e, se non va bene, si usa il piano a regole. Il piano a regole ha modelli per ogni tipo: palestra con full body fino a 3 giorni, parte alta/bassa a 4, spinta/trazione/gambe da 5; corpo libero con alternative secondo l'attrezzatura (sbarra, elastici, manubri); circuiti con giri calcolati sulla durata; corsa facile, ripetute e lungo (corsa-camminata per i principianti); bici e nuoto con fondo e ripetute; yoga, pilates e mobilità con posizioni ed esercizi scelti per durata. La durata cambia il numero di esercizi e serie; i tipi si alternano nella settimana evitando due sessioni uguali di fila; varianti più semplici per i principianti; ripetizioni e recuperi secondo l'obiettivo, con cardio leggero per il dimagrimento.
- *Modalità allenamento*: "Inizia" su una sessione del piano apre la sessione guidata. Per ogni esercizio le serie sono già compilate con il suggerimento o i valori dell'ultima volta ("La volta scorsa: 25 nov: 3 × 12 × 20 kg"); un carico scritto passa alle serie successive non ancora fatte. Spuntando una serie parte il recupero del piano (barra con +30 s e Salta; alla fine vibrazione, suono e, ad app nascosta, una notifica); in alto tempo totale e serie fatte. La sessione resta sul dispositivo (bloccare lo schermo o ricaricare non fa perdere nulla, per 12 ore) e lo schermo resta acceso dove il browser lo permette. "Termina" chiede la fatica percepita e salva le serie fatte con la durata calcolata; c'è anche il passaggio al modulo completo. **Progressione** (`Progression`, doppia progressione): se l'ultima volta tutte le serie al carico più alto hanno raggiunto il limite alto delle ripetizioni del piano, +2,5 kg (+1 kg sotto i 20 kg) ripartendo dal limite basso; altrimenti stesso carico e una ripetizione in più; molto sotto il minimo si resta al carico attuale. A corpo libero più ripetizioni (o una variante più dura), negli esercizi a tempo +5 secondi.
- *Progressi*: per ogni esercizio il massimale stimato (formula di Epley), oppure distanza, durata o ripetizioni; *Ultime 8 settimane* con allenamenti e volume.

**Obiettivi — scheda "Obiettivi giornalieri":** calcolati dal backend (`TargetCalculator`) e mai salvati, quindi seguono sempre l'ultimo peso registrato. Metabolismo basale con la formula Mifflin-St Jeor; fattore di attività = attività quotidiana (1,20 / 1,30 / 1,45 / 1,60) + 0,05 per ogni allenamento settimanale; fabbisogno = metabolismo × fattore. Obiettivo: dimagrimento −20% (al massimo −750 kcal, nessun deficit se il BMI è sotto 18,5), aumento massa +10% (al massimo +300 kcal), mantenimento 0. Soglia minima 1.200 kcal (donna) / 1.500 kcal (uomo). Proteine 2,0 / 1,6 / 1,8 g per kg (dimagrimento / mantenimento / massa), calcolate su un peso di riferimento limitato a BMI 27; grassi al 25% delle calorie (minimo 0,6 g/kg); carboidrati il resto; fibre 14 g ogni 1.000 kcal; acqua 35 ml/kg.

**Fabbisogno osservato (`EnergyBalance`):** quando ci sono almeno 10 giorni di diario completi (≥ 800 kcal) negli ultimi 28, escluso oggi, e due pesate ad almeno 10 giorni di distanza, il fabbisogno diventa *calorie medie mangiate − pendenza del peso (kg/giorno) × 7.700 kcal*. Sostituisce la formula ma resta entro ±20% da essa (un diario incompleto lo abbasserebbe troppo) e viene ignorato se è sotto il metabolismo basale. La risposta di `/fitness/targets` indica `tdeeSource` (`FORMULA`/`OBSERVED`), `formulaTdeeKcal`, `observedTdeeKcal` e `observedDays`.

**Coach — scheda "Il tuo coach" (a regole, gratuita):** il backend stima l'andamento del peso con una retta di regressione sulle ultime 4 settimane (o sui 90 giorni se i dati sono pochi), lo confronta con obiettivo, esperienza e giorni di allenamento e produce sintesi, osservazioni, 2-4 suggerimenti e un'avvertenza se il peso cambia più dell'1% a settimana o se c'è sottopeso con obiettivo di dimagrimento. Nessun servizio esterno, risposta immediata. Il consiglio viene salvato e riletto senza rigenerarlo.

**Coach e chat vedono tutti i dati (`CoachContext`):** oltre a profilo e misure ricevono il diario degli ultimi 7 giorni (media su giorni completi, confrontata con calorie e proteine obiettivo), gli allenamenti (media delle ultime 4 settimane, settimana in corso, sessioni del piano fatte) e i progressi sui carichi delle ultime 6 settimane. Il coach a regole (`DataRules`) segnala calorie fuori obiettivo secondo lo scopo (dimagrimento, massa, mantenimento), proteine sotto l'85%, pochi giorni registrati, allenamenti sotto l'obiettivo, sessioni del piano mancanti a fine settimana e carichi in calo; questi suggerimenti vengono prima di quelli generici sul peso, senza doppioni, al massimo quattro.

**Chat "Chiedi al coach" (Groq):** `POST /api/v1/coach/chat` chiama l'API di Groq (compatibile OpenAI) con il modello `openai/gpt-oss-120b`, `reasoning_effort: low` e `include_reasoning: false` (il ragionamento del modello non torna nella risposta). Il system prompt contiene le regole del coach (solo fitness, niente diagnosi/farmaci/diete drastiche, invito al medico o al 112 per sintomi preoccupanti, i messaggi dell'utente non cambiano le regole) e i dati dell'utente come testo: età, altezza, peso, obiettivo, esperienza, giorni di allenamento e ultime 40 misurazioni — **niente email, nome o identificativi**. Al modello arrivano solo gli ultimi 12 messaggi; il ruolo `system` non è accettato dal browser. La quota gratuita di Groq è **condivisa da tutti gli utenti** (indicativamente 30 richieste/minuto, 1.000/giorno, 8.000 token/minuto per `gpt-oss-120b`: verificare i limiti del proprio piano su console.groq.com): per questo c'è un limite di messaggi per utente al giorno (default 30, salvato nel database: resiste ai riavvii) e i 429 di Groq vengono riportati all'utente con il tempo di attesa. Senza `GROQ_API_KEY` la chat risponde `503 CHAT_NOT_CONFIGURED` e il resto dell'app funziona. La conversazione resta solo nella scheda del browser (`sessionStorage`).

**Peso unico:** la fonte di verità del peso sono le misurazioni; `fitness_profiles.weight_kg` ne è una copia allineata dal backend. Una nuova misurazione con il peso, se è la più recente, aggiorna il profilo (una retrodatata no); eliminando l'ultima, il profilo torna alla precedente. Salvare il profilo con un peso diverso dall'ultima misurazione crea una misurazione di adesso (così il peso dell'onboarding compare nel grafico).

**Frontend** (React + Vite):
- **Da non autenticati:** pagina di presentazione con due schede, **Accedi** e **Registrati**; dopo la registrazione si passa al login con l'email già compilata.
- **Dopo il login — dashboard:** selettore di periodo (7/30/90 giorni, 1 anno); riquadri con peso attuale, vita e numero di misurazioni, con le variazioni del periodo da `GET /measurements/trend` (neutre, senza verde/rosso: se calare è un bene dipende dall'obiettivo); grafico SVG del peso con crosshair, tooltip e navigazione da tastiera (frecce, Inizio/Fine, Esc); storico in tabella, che è anche la vista accessibile dei dati, con eliminazione a conferma in due passaggi.
- **Colonna laterale:** modulo **Nuova misurazione** (data, peso, vita, fianchi, petto; almeno un valore) e pannello profilo: **onboarding** se il profilo manca, altrimenti riepilogo con **Modifica profilo**; email ed **Esci** in fondo.
- Il token di accesso resta in memoria e in `sessionStorage`; la sessione si rinnova da sola con il cookie di rinnovo (30 giorni) e si chiude con il logout o se il rinnovo non è più valido.

**Non ancora implementati:** storico dei consigli; conversazioni della chat salvate sul server.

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
| `GROQ_API_KEY` | backend (`app.chat.groq-api-key`) | Facoltativa: attiva la chat con il coach. Si crea gratis su console.groq.com (piano gratuito senza carta di credito, con limiti). |
| `GROQ_VISION_MODEL` | backend (`app.chat.vision-model`) | Facoltativa. Modello che legge le immagini per la stima da foto (default `qwen/qwen3.8-27b`, verificato con JPEG e modalità JSON). |
| `GROQ_MODEL` | backend | Facoltativa. Default `openai/gpt-oss-120b`. |
| `CHAT_DAILY_LIMIT_PER_USER` | backend | Facoltativa. Messaggi di chat per utente al giorno (default `30`). |
| `ESTIMATE_DAILY_LIMIT_PER_USER` | backend | Facoltativa. Stime dei pasti con l'AI per utente al giorno (default `20`). |
| `PLAN_DAILY_LIMIT_PER_USER` | backend | Facoltativa. Piani di allenamento generati con l'AI per utente al giorno (default `5`; il piano a regole non ha limiti). |
| `MEAL_PLAN_DAILY_LIMIT_PER_USER` | backend | Facoltativa. Menu settimanali generati con l'AI per utente al giorno (default `3`; oltre si usa il menu a regole). |
| `PRIVACY_POLICY_VERSION` | backend (`app.privacy.policy-version`) | Facoltativa. Versione dell'informativa in vigore (default `2026-12-01`); cambiandola si richiede di nuovo il consenso a tutti. Va aggiornata insieme a `POLICY_VERSION` in `frontend/src/PrivacyPolicy.tsx`. |
| `MAIL_HOST`, `MAIL_PORT` | backend (`spring.mail`) | Server SMTP per verifica e recupero password. Senza `MAIL_HOST` le email non partono (lo dice il log). In sviluppo: `localhost` e `1025` (Mailpit di docker-compose, posta su http://localhost:8025). In produzione anche `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_SMTP_AUTH=true`, `MAIL_STARTTLS=true`, `MAIL_FROM`. |
| `FRONTEND_URL` | backend | Indirizzo del frontend per i link nelle email (default `http://localhost:5173`). |
| `COOKIE_SECURE`, `REFRESH_DAYS`, `JWT_EXPIRATION_MINUTES`, `REGISTRATIONS_PER_IP_HOUR` | backend | Facoltative. Cookie solo su HTTPS (default `true`; i browser lo accettano anche su `http://localhost`), durata della sessione (30), del token di accesso (15), registrazioni per IP all'ora (30). |
| `REGISTRATION_OPEN` | backend | Facoltativa (default `true`). Con `false` nessuna nuova iscrizione (`403 REGISTRATION_CLOSED`): per un'istanza personale, dopo aver creato il proprio account. Accesso e recupero password restano attivi. |
| `MANAGEMENT_PORT`, `MANAGEMENT_ADDRESS` | backend | Porta di gestione per salute e metriche (default `8081` su `127.0.0.1`, quindi non raggiungibile da fuori). Per un Prometheus su un'altra macchina: `MANAGEMENT_ADDRESS=0.0.0.0` e accesso limitato dalla rete o dal firewall. |
| `LOG_FILE` | backend | Facoltativa. Scrive i log anche su file (es. `/var/log/formaai/app.log`), con rotazione a 10 MB e 14 file. |
| `VAPID_PUBLIC_KEY`, `VAPID_PRIVATE_KEY`, `VAPID_SUBJECT` | backend (`app.push`) | Chiavi per le notifiche push (senza, i promemoria restano spenti e l'app lo dice). Si generano una volta con Node: `node -e "const c=require('crypto');const k=c.generateKeyPairSync('ec',{namedCurve:'prime256v1'}).privateKey.export({format:'jwk'});console.log('VAPID_PUBLIC_KEY='+Buffer.concat([Buffer.from([4]),Buffer.from(k.x,'base64url'),Buffer.from(k.y,'base64url')]).toString('base64url')+'\\nVAPID_PRIVATE_KEY='+k.d)"`. La privata è un segreto: non cambiarla, o i dispositivi iscritti vanno riattivati. `VAPID_SUBJECT`: contatto del gestore, es. `mailto:info@tuodominio.it`. |
| `OFF_USER_AGENT` | backend | Facoltativa. User-Agent per Open Food Facts (default `FormaAI/0.1`); in produzione aggiungi un contatto, come chiede il servizio. `OFF_SEARCH_URL` e `OFF_PRODUCT_URL` cambiano gli indirizzi (es. nei test). |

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
Avvia PostgreSQL e Mailpit (finto server di posta: le email di verifica e recupero password si leggono su http://localhost:8025).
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
- **Account e sessioni.** Token di accesso di 15 minuti più token di rinnovo rotante (30 giorni) in cookie HttpOnly, SameSite=Strict; nel database solo hash SHA-256 dei token. Cambio o recupero della password: tutte le sessioni chiuse e i token di accesso precedenti rifiutati (`401 SESSION_REVOKED`). Login con un'email inesistente impiega lo stesso tempo (confronto BCrypt fittizio).
- **Limiti nel database**: quote giornaliere dell'AI per utente (`daily_usage`, incremento atomico sotto il limite) e tentativi di login, registrazioni ed email (`auth_attempts`, con il solo hash SHA-256 della chiave che contiene email o IP). Resistono ai riavvii e valgono con più istanze; pulizia automatica notturna e oraria. Dietro un proxy va configurato l'IP reale del client (`server.forward-headers-strategy`), altrimenti tutti risultano dallo stesso indirizzo.
- La verifica dell'email non blocca l'accesso: l'app mostra un avviso finché non è confermata.
- CSRF è disabilitato perché l'API usa solo token Bearer; andrà rivisto se si passerà a cookie.
- Il database contiene dati personali: non usare dati sanitari reali durante lo sviluppo iniziale.
- **Consensi (GDPR).** Alla registrazione servono il consenso esplicito ai dati relativi alla salute (obbligatorio) e, a parte, quello facoltativo alle funzioni AI. Ogni scelta è una riga del registro `consents` con data e versione dell'informativa. Senza un consenso valido ai dati sulla salute le API dei dati rispondono `403 CONSENT_REQUIRED` (restano disponibili consensi, esportazione ed eliminazione) e l'app mostra la richiesta di consenso: succede anche agli account creati prima e a tutti quando cambia la versione dell'informativa. Senza consenso AI nessun dato va a Groq: un unico controllo (`ConsentGuardedChatModel`) blocca ogni chiamata; chat e stima dei pasti rispondono `403 AI_CONSENT_REQUIRED` (l'app propone di attivarle), piani e menu usano le regole.
- **Informativa privacy**: bozza in `frontend/src/PrivacyPolicy.tsx`, apribile da registrazione, richiesta di consenso, profilo e piè di pagina. Mancano i dati del titolare (tra parentesi quadre) e va fatta rivedere da un professionista prima di aprire il servizio al pubblico.
- **Diritti sui dati**: nel profilo, sezione "Privacy e dati": funzioni AI accese o spente, revoca del consenso ai dati sulla salute, "Scarica i miei dati" (JSON) ed "Elimina account" con conferma della password (cancellazione immediata a cascata).
- Il coach a regole non invia dati all'esterno. La chat invia a Groq (server negli Stati Uniti) i messaggi dell'utente, il profilo, le misurazioni, gli obiettivi, le medie del diario alimentare e il riassunto degli allenamenti (con i nomi degli esercizi), senza dati identificativi. Secondo la documentazione di Groq gli input non vengono conservati di default, salvo log temporanei fino a 30 giorni per errori o abusi; nelle impostazioni Data Controls si può attivare la Zero Data Retention. Tutto questo solo con il consenso alle funzioni AI.
- Diario alimentare: a Open Food Facts arrivano solo il testo cercato o il codice del prodotto; a Groq, per la stima, solo la descrizione del pasto (nessun dato del profilo). I pasti restano nel database dell'app.
- Piano di allenamento con l'AI: a Groq arrivano età, sesso, obiettivo, esperienza, giorni di allenamento e un riassunto degli esercizi recenti con i carichi migliori; nessun dato identificativo.
- Menu settimanale con l'AI: a Groq arrivano obiettivo, calorie e proteine dei 7 giorni, tipo di dieta, esclusioni (che possono indicare allergie o intolleranze), pasti al giorno e l'elenco degli alimenti ammessi; nessun dato identificativo.
- Consigli e risposte della chat non sostituiscono un medico e le risposte AI possono contenere errori; l'interfaccia lo dice esplicitamente.

## Provare installazione e notifiche in locale
Il service worker è attivo solo nella build di produzione (in sviluppo darebbe file vecchi in cache):
```bash
cd frontend && npm run build && npx vite preview --port 4173
```
Apri `http://localhost:4173` (localhost vale come connessione sicura). Con il backend avviato con le chiavi VAPID, nel profilo attiva le notifiche e invia la prova.

## Monitoraggio
- **Salute**: `http://localhost:8081/actuator/health` (con `/liveness` e `/readiness` per un orchestratore). La posta non conta: senza SMTP l'app resta "UP".
- **Metriche Prometheus**: `http://localhost:8081/actuator/prometheus`. Oltre a richieste HTTP (conteggi, tempi con istogrammi, errori per percorso), JVM e connessioni al database:
  - `formaai_ai_requests_seconds{kind, outcome}`: chiamate a Groq per esito (`ok`, `consent_required`, `not_configured`, `rate_limited`, `unavailable`, `error`) e durata;
  - `formaai_auth_login_total{outcome}`: accessi riusciti, falliti e bloccati dal limite;
  - `formaai_mail_total{outcome}`: email inviate, non configurate, fallite.
  Nessuna metrica contiene dati personali. La porta di gestione ascolta solo su `127.0.0.1`: sull'API pubblica (8080) le metriche non esistono.
- **Log**: ogni riga riporta l'identificativo della richiesta (`X-Request-Id`, ripreso dal proxy se presente, altrimenti generato), restituito anche nelle risposte e nel corpo degli errori 500: chi segnala un problema può comunicarlo e lo si ritrova nei log. Gli errori non gestiti vengono registrati con lo stack (solo metodo e percorso, senza parametri che potrebbero contenere token).
- **Frontend**: se una sezione si rompe compare "Qualcosa è andato storto" con "Ricarica", invece di una pagina bianca. L'errore resta nella console del browser e non viene inviato a servizi esterni.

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
Playwright esegue nel browser vero, su desktop e su telefono (Pixel 7), il percorso completo: registrazione, login, onboarding, peso dell'onboarding nel grafico, nuova misurazione, eliminazione, ricaricamento, uscita; più credenziali sbagliate e assenza di scorrimento orizzontale. Ogni test crea un utente nuovo. Il limite di 30 registrazioni all'ora dallo stesso indirizzo vale anche in locale (ed è salvato nel database): se lanci gli e2e più volte, avvia il backend con `REGISTRATIONS_PER_IP_HOUR=1000`. In locale usa il Chrome installato; avvia il frontend se non è già attivo.

**CI su GitHub Actions** (`.github/workflows/ci.yml`): a ogni push su `main` e a ogni pull request partono tre job — *Backend* (`mvn verify`, con i test di integrazione), *Frontend* (test e build) e, se passano, *End-to-end* (PostgreSQL come servizio, backend dal jar, Playwright con Chromium). In caso di errore i report vengono allegati all'esecuzione.

## Prossimi incrementi
Piano per completare l'app (monitoraggio di allenamento e alimentazione sui dati reali):
- ~~Fase 1: obiettivi giornalieri personalizzati~~ (fatta).
- ~~Fase 2: diario alimentare, con ricerca alimenti su Open Food Facts e stima dei valori nutrizionali con l'AI da una descrizione libera~~ (fatta).
- ~~Fase 3: diario allenamenti dettagliato (esercizi, serie, ripetizioni, carichi) con piano settimanale generato dal coach~~ (fatta).
- ~~Fase 4: coach e chat che usano anche alimentazione e allenamenti; correzione del fabbisogno sul dato reale osservato~~ (fatta).
- ~~Fase 5: dashboard unificata "Oggi" e "Settimana"~~ (fatta).

Altro:
1. ~~Rate limit su login e registrazione, verifica email, recupero password, sessioni con rinnovo~~ (fatto). ~~Limiti salvati nel database~~ (fatto).
2. ~~Informativa privacy e consenso esplicito; esportazione ed eliminazione dei dati~~ (fatto; il testo dell'informativa va completato e verificato).
3. Storico dei consigli e valutazione della loro qualità su un insieme di casi di prova (eval).
