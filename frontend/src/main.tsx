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
import { clearSession, loadSession, saveSession, type Session } from './auth';
import './style.css';

const VIEW_KEY = 'formaai.view';
const VIEWS: { value: View; label: string; icon: React.ReactNode }[] = [
  { value: 'home', label: 'Oggi', icon: <House size={17} aria-hidden="true" /> },
  { value: 'progress', label: 'Progressi', icon: <ChartNoAxesCombined size={17} aria-hidden="true" /> },
  { value: 'nutrition', label: 'Alimentazione', icon: <Utensils size={17} aria-hidden="true" /> },
  { value: 'training', label: 'Allenamenti', icon: <Dumbbell size={17} aria-hidden="true" /> },
];

function App() {
  const [session, setSession] = useState<Session | null>(() => loadSession());
  const [notice, setNotice] = useState<string>();
  // Incrementato a ogni modifica di profilo o misurazioni: dashboard e profilo si ricaricano a vicenda.
  const [dataVersion, setDataVersion] = useState(0);
  const handleDataChange = useCallback(() => setDataVersion(v => v + 1), []);

  const logout = useCallback((reason?: string) => {
    clearSession();
    setSession(null);
    setNotice(reason);
  }, []);

  const handleUnauthorized = useCallback(
    () => logout('La sessione non è più valida. Accedi di nuovo.'),
    [logout],
  );

  function handleLogin(next: Session) {
    saveSession(next);
    setNotice(undefined);
    setSession(next);
  }

  const [view, setView] = useState<View>(() => {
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

  // Chiude la sessione allo scadere del token.
  useEffect(() => {
    if (!session) return;
    const timer = setTimeout(
      () => logout('La sessione è scaduta. Accedi di nuovo.'),
      Math.max(0, session.expiresAt - Date.now()),
    );
    return () => clearTimeout(timer);
  }, [session, logout]);

  return (
    <div className="shell">
      <header>
        <div className="brand">
          <Activity size={25} /> <span>FORMA<span className="accent">AI</span></span>
        </div>
        {session ? (
          <UserMenu
            email={session.email}
            active={view === 'profile'}
            onProfile={() => changeView('profile')}
            onLogout={() => logout()}
          />
        ) : (
          <span className="tag">EARLY ACCESS · v0.1</span>
        )}
      </header>
      {session ? (
        <>
          <nav className="app-nav" aria-label="Sezioni">
            {VIEWS.map(v => (
              <button
                key={v.value}
                type="button"
                aria-current={view === v.value ? 'page' : undefined}
                onClick={() => changeView(v.value)}
              >
                {v.icon} {v.label}
              </button>
            ))}
          </nav>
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
              onLogout={() => logout()}
              dataVersion={dataVersion}
              onDataChange={handleDataChange}
            />
          )}
          {/* Chat con il coach a comparsa, disponibile in ogni sezione. La chiave la azzera cambiando utente. */}
          <ChatLauncher key={session.id} session={session} onUnauthorized={handleUnauthorized} />
        </>
      ) : (
      <main>
        <section className="intro">
          <div className="eyebrow">IL TUO PERCORSO, GUIDATO DAI DATI</div>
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
      <footer>© FORMAAI · Prototipo tecnico — non è un servizio sanitario.</footer>
    </div>
  );
}

createRoot(document.getElementById('root')!).render(
  <React.StrictMode>
    <App />
  </React.StrictMode>,
);
