import React, { useCallback, useEffect, useState } from 'react';
import { createRoot } from 'react-dom/client';
import { Activity, ShieldCheck, Dumbbell, ChartNoAxesCombined, House, Utensils } from 'lucide-react';
import { AuthPanel } from './AuthPanel';
import { ProfilePage } from './ProfilePage';
import { UserMenu } from './UserMenu';
import { ChatLauncher } from './ChatLauncher';
import { Dashboard } from './Dashboard';
import { HomePage, type View } from './HomePage';
import { NutritionPage } from './NutritionPage';
import { TrainingPage } from './TrainingPage';
import {
  CONSENT_REQUIRED,
  SESSION_REFRESHED,
  clearSession,
  fetchMe,
  loadSession,
  logoutRemote,
  refreshSession,
  saveSession,
  statusOf,
  verifyEmail,
  type Session,
} from './auth';
import { ResetPasswordPanel, VerifyEmailBanner } from './AccountSecurity';
import { ConsentGate } from './ConsentGate';
import { ErrorBoundary } from './ErrorBoundary';
import { UPDATE_READY, disablePush, registerServiceWorker } from './pwa';
import { PrivacyLink } from './PrivacyPolicy';
import { fetchConsents, isValid, type ConsentStatus } from './privacy';
import './style.css';
import './theme.css';

const VIEW_KEY = 'formaai.view';
const VIEWS: { value: View; label: string; icon: React.ReactNode }[] = [
  { value: 'home', label: 'Oggi', icon: <House size={17} aria-hidden="true" /> },
  { value: 'progress', label: 'Progressi', icon: <ChartNoAxesCombined size={17} aria-hidden="true" /> },
  { value: 'nutrition', label: 'Alimentazione', icon: <Utensils size={17} aria-hidden="true" /> },
  { value: 'training', label: 'Allenamenti', icon: <Dumbbell size={17} aria-hidden="true" /> },
];

/** Avviso della build demo: dati di esempio, modifiche solo in questa pagina. */
function DemoBanner({ signedIn }: { signedIn: boolean }) {
  return (
    <div role="note" className="demo-banner">
      <strong>Demo</strong>
      <span>
        {signedIn
          ? 'Dati di esempio di Marco: prova pure tutto, ricaricando la pagina si riparte da capo.'
          : 'Sei uscito dalla demo.'}
      </span>
      {!signedIn && (
        <button type="button" className="link-button inline" onClick={() => window.location.reload()}>
          Rientra nella demo
        </button>
      )}
    </div>
  );
}

function App() {
  const [session, setSession] = useState<Session | null>(() => loadSession());
  // Senza token nella scheda si prova a riprendere la sessione dal cookie di rinnovo (resta per 30 giorni).
  const [restoring, setRestoring] = useState(() => session === null);
  const [notice, setNotice] = useState<string>();
  // Link ricevuti per email: ?reset=... (nuova password) e ?verify=... (conferma dell'indirizzo).
  const [resetToken, setResetToken] = useState<string | null>(() => linkParam('reset'));
  // Incrementato a ogni modifica di profilo o misurazioni: dashboard e profilo si ricaricano a vicenda.
  const [dataVersion, setDataVersion] = useState(0);
  const handleDataChange = useCallback(() => setDataVersion(v => v + 1), []);

  const logout = useCallback((reason?: string) => {
    void logoutRemote();
    clearSession();
    setSession(null);
    setNotice(reason);
  }, []);

  useEffect(() => {
    if (!restoring) return;
    let cancelled = false;
    refreshSession()
      .then(s => !cancelled && setSession(s))
      .catch(() => {
        // Nessuna sessione da riprendere: si mostra l'accesso.
      })
      .finally(() => !cancelled && setRestoring(false));
    return () => {
      cancelled = true;
    };
  }, [restoring]);

  // Rinnovi fatti altrove (es. dopo un 401 durante una richiesta): il nuovo token arriva a tutta l'app.
  useEffect(() => {
    const onRefresh = (e: Event) => setSession((e as CustomEvent<Session>).detail);
    window.addEventListener(SESSION_REFRESHED, onRefresh);
    return () => window.removeEventListener(SESSION_REFRESHED, onRefresh);
  }, []);

  // Stato di verifica dell'email (per l'avviso); si aggiorna anche aprendo il link di conferma.
  const [emailVerified, setEmailVerified] = useState<boolean | null>(null);
  const [verifyNotice, setVerifyNotice] = useState<{ kind: 'info' | 'error'; text: string } | null>(null);
  useEffect(() => {
    const token = linkParam('verify');
    if (!token) return;
    clearLinkParams();
    verifyEmail(token)
      .then(() => {
        setEmailVerified(true);
        setVerifyNotice({ kind: 'info', text: 'Email confermata. Grazie!' });
      })
      .catch(() => setVerifyNotice({ kind: 'error', text: 'Il link di conferma non è valido o è scaduto. Puoi chiederne uno nuovo dall\'avviso in alto dopo l\'accesso.' }));
  }, []);
  const sessionToken = session?.token;
  const sessionUser = session?.id;
  useEffect(() => {
    if (!sessionToken) {
      setEmailVerified(null);
      return;
    }
    let cancelled = false;
    fetchMe(sessionToken)
      .then(me => !cancelled && setEmailVerified(v => v === true || me.emailVerified))
      .catch(() => {
        // L'avviso è secondario: in caso di errore non si mostra.
      });
    return () => {
      cancelled = true;
    };
    // Solo al cambio di utente, non a ogni rinnovo del token.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [sessionUser]);

  const handleUnauthorized = useCallback(
    () => logout('La sessione non è più valida. Accedi di nuovo.'),
    [logout],
  );

  function handleLogin(next: Session) {
    saveSession(next);
    setNotice(undefined);
    setSession(next);
  }

  /** "Esci" scelto dall'utente: su questo dispositivo smettono anche le notifiche (potrebbe usarlo un'altra persona). */
  const manualLogout = useCallback(async () => {
    if (session) {
      await Promise.race([disablePush(session.token), new Promise(resolve => setTimeout(resolve, 2000))]).catch(() => undefined);
    }
    logout();
  }, [session, logout]);

  const [updateReady, setUpdateReady] = useState(false);
  useEffect(() => {
    const ready = () => setUpdateReady(true);
    window.addEventListener(UPDATE_READY, ready);
    return () => window.removeEventListener(UPDATE_READY, ready);
  }, []);

  // Senza connessione l'interfaccia resta usabile; i dati si aggiornano al ritorno della rete.
  const [offline, setOffline] = useState(() => typeof navigator !== 'undefined' && navigator.onLine === false);
  useEffect(() => {
    const on = () => setOffline(false);
    const off = () => setOffline(true);
    window.addEventListener('online', on);
    window.addEventListener('offline', off);
    return () => {
      window.removeEventListener('online', on);
      window.removeEventListener('offline', off);
    };
  }, []);

  /** Nuova sessione dopo il cambio password (le altre sono state chiuse). */
  const handleSessionChange = useCallback((next: Session) => {
    saveSession(next);
    setSession(next);
  }, []);

  const [view, setView] = useState<View>(() => {
    // Aperta da una notifica (?view=nutrition...): si va direttamente alla sezione.
    const linked = linkParam('view');
    if (linked && (VIEWS.some(v => v.value === linked) || linked === 'profile')) {
      clearLinkParams();
      return linked as View;
    }
    try {
      const saved = sessionStorage.getItem(VIEW_KEY);
      return VIEWS.some(v => v.value === saved) || saved === 'profile' ? (saved as View) : 'home';
    } catch {
      return 'home';
    }
  });

  function changeView(next: View) {
    setView(next);
    window.scrollTo?.({ top: 0 });
    try {
      sessionStorage.setItem(VIEW_KEY, next);
    } catch {
      // Storage non disponibile: la sezione scelta vale solo fino al ricaricamento.
    }
  }

  // Consenso ai dati sulla salute: senza (o con un'informativa cambiata) si mostra la richiesta al posto dell'app.
  const [consents, setConsents] = useState<ConsentStatus | null>(null);
  const [consentCheck, setConsentCheck] = useState(0);
  const recheckConsents = useCallback(() => setConsentCheck(n => n + 1), []);
  useEffect(() => {
    if (!session) {
      setConsents(null);
      return;
    }
    let cancelled = false;
    fetchConsents(session.token)
      .then(s => !cancelled && setConsents(s))
      .catch(err => {
        if (cancelled) return;
        if (statusOf(err) === 401) handleUnauthorized();
        // Altri errori: l'app resta usabile; se manca il consenso il backend risponde CONSENT_REQUIRED e si ricontrolla.
      });
    return () => {
      cancelled = true;
    };
  }, [session, consentCheck, handleUnauthorized]);
  useEffect(() => {
    window.addEventListener(CONSENT_REQUIRED, recheckConsents);
    return () => window.removeEventListener(CONSENT_REQUIRED, recheckConsents);
  }, [recheckConsents]);
  const needsConsent = consents !== null && !isValid(consents.healthData);

  // Rinnova il token di accesso un minuto prima della scadenza; se non si può, la sessione è finita.
  useEffect(() => {
    if (!session) return;
    const timer = setTimeout(
      () => {
        refreshSession().catch(() => logout('La sessione è scaduta. Accedi di nuovo.'));
      },
      Math.max(0, session.expiresAt - Date.now() - 60_000),
    );
    return () => clearTimeout(timer);
  }, [session, logout]);

  return (
    <div className="shell" data-view={session ? view : 'auth'}>
      <header>
        <div className="brand">
          <Activity size={25} /> <span>FORMA<span className="accent">AI</span></span>
        </div>
        {session ? (
          <UserMenu
            email={session.email}
            active={view === 'profile'}
            onProfile={() => changeView('profile')}
            onLogout={() => void manualLogout()}
          />
        ) : (
          <span className="tag">EARLY ACCESS · v0.1</span>
        )}
      </header>
      {import.meta.env.MODE === 'demo' && <DemoBanner signedIn={session !== null} />}
      {updateReady && (
        <div role="status" className="status update-banner">
          È disponibile una nuova versione di FormaAI.{' '}
          <button type="button" className="link-button inline" onClick={() => window.location.reload()}>
            Aggiorna
          </button>
        </div>
      )}
      {offline && (
        <div role="status" className="status offline-banner">
          Sei offline: puoi consultare l'app, le modifiche e i dati nuovi arriveranno quando torni online.
        </div>
      )}
      {verifyNotice && (
        <div role={verifyNotice.kind === 'error' ? 'alert' : 'status'} className={`status ${verifyNotice.kind} app-notice`}>
          {verifyNotice.text}
        </div>
      )}
      {resetToken ? (
        <main className="consent-gate">
          <ResetPasswordPanel
            token={resetToken}
            onDone={() => {
              clearLinkParams();
              setResetToken(null);
              clearSession();
              setSession(null);
              setNotice('Password aggiornata. Accedi con la nuova password.');
            }}
            onCancel={() => {
              clearLinkParams();
              setResetToken(null);
            }}
          />
        </main>
      ) : restoring ? (
        <main className="consent-gate" aria-busy="true">
          <p className="muted">Caricamento…</p>
        </main>
      ) : session && needsConsent ? (
        <ConsentGate
          session={session}
          status={consents!}
          onAccepted={recheckConsents}
          onLogout={logout}
          onUnauthorized={handleUnauthorized}
        />
      ) : session ? (
        <>
          {emailVerified === false && <VerifyEmailBanner session={session} onUnauthorized={handleUnauthorized} />}
          <nav className="app-nav" aria-label="Sezioni">
            {VIEWS.map(v => (
              <button
                key={v.value}
                type="button"
                data-view={v.value}
                aria-current={view === v.value ? 'page' : undefined}
                onClick={() => changeView(v.value)}
              >
                {v.icon} {v.label}
              </button>
            ))}
          </nav>
          <div key={view} className="view-enter">
          {view === 'home' ? (
            <HomePage session={session} onUnauthorized={handleUnauthorized} onNavigate={changeView} dataVersion={dataVersion} />
          ) : view === 'progress' ? (
            <Dashboard
              session={session}
              onUnauthorized={handleUnauthorized}
              dataVersion={dataVersion}
              onDataChange={handleDataChange}
            />
          ) : view === 'nutrition' ? (
            <NutritionPage session={session} onUnauthorized={handleUnauthorized} dataVersion={dataVersion} />
          ) : view === 'training' ? (
            <TrainingPage session={session} onUnauthorized={handleUnauthorized} dataVersion={dataVersion} />
          ) : (
            <ProfilePage
              session={session}
              onUnauthorized={handleUnauthorized}
              onLogout={() => void manualLogout()}
              onHealthConsentRevoked={recheckConsents}
              onDeleted={() => logout('Account e dati eliminati.')}
              onSessionChange={handleSessionChange}
              dataVersion={dataVersion}
              onDataChange={handleDataChange}
            />
          )}
          </div>
          {/* Chat con il coach a comparsa, disponibile in ogni sezione. La chiave la azzera cambiando utente. */}
          <ChatLauncher key={session.id} session={session} onUnauthorized={handleUnauthorized} />
        </>
      ) : (
      <main>
        <section className="intro">
          <div className="eyebrow">Il tuo percorso, guidato dai dati</div>
          <h1>Un coach che evolve <em>insieme a te.</em></h1>
          <p>
            Monitora i tuoi progressi, costruisci abitudini sostenibili e preparati a un'esperienza di coaching
            intelligente.
          </p>
          <div className="features">
            <div><ChartNoAxesCombined size={20} /> Progressi</div>
            <div><Dumbbell size={20} /> Allenamento</div>
            <div><ShieldCheck size={20} /> Privacy</div>
          </div>
          <div className="preview">
            <div className="preview-top">
              <span>LA TUA DASHBOARD</span>
              <span>DOPO L'ACCESSO</span>
            </div>
            <div className="placeholder">
              <Activity size={34} />
              <p>Il tuo percorso inizierà qui</p>
              <small>Peso, misure e andamento in un colpo d'occhio</small>
            </div>
          </div>
        </section>
        <AuthPanel key={notice ?? 'auth'} onLogin={handleLogin} notice={notice} />
      </main>
      )}
      <footer>
        © FORMAAI · Prototipo tecnico — non è un servizio sanitario. · <PrivacyLink>Informativa privacy</PrivacyLink>
      </footer>
    </div>
  );
}

function linkParam(name: string): string | null {
  try {
    return new URLSearchParams(window.location.search).get(name);
  } catch {
    return null;
  }
}

/** Toglie i token dall'indirizzo, così non restano nella cronologia né in un eventuale link condiviso. */
function clearLinkParams() {
  try {
    window.history.replaceState(null, '', window.location.pathname);
  } catch {
    // Ignora.
  }
}

registerServiceWorker();

async function start() {
  // Build demo: finto backend nel browser e orologio fermo al giorno dei dati di esempio.
  if (import.meta.env.MODE === 'demo') await import('./demo/setup');
  createRoot(document.getElementById('root')!).render(
    <React.StrictMode>
      <ErrorBoundary>
        <App />
      </ErrorBoundary>
    </React.StrictMode>,
  );
}
void start();
