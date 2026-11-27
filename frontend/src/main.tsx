import React, { useCallback, useEffect, useState } from 'react';
import { createRoot } from 'react-dom/client';
import { Activity, ShieldCheck, Dumbbell, ChartNoAxesCombined } from 'lucide-react';
import { AuthPanel } from './AuthPanel';
import { AccountPanel } from './AccountPanel';
import { clearSession, fetchCurrentUser, loadSession, saveSession, statusOf, type Session } from './auth';
import './style.css';

function App() {
  const [session, setSession] = useState<Session | null>(() => loadSession());
  const [notice, setNotice] = useState<string>();

  const logout = useCallback((reason?: string) => {
    clearSession();
    setSession(null);
    setNotice(reason);
  }, []);

  function handleLogin(next: Session) {
    saveSession(next);
    setNotice(undefined);
    setSession(next);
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

  // Verifica col backend che il token salvato sia ancora valido.
  const token = session?.token;
  useEffect(() => {
    if (!token) return;
    let cancelled = false;
    fetchCurrentUser(token).catch(err => {
      if (!cancelled && statusOf(err) === 401) logout('La sessione non è più valida. Accedi di nuovo.');
    });
    return () => {
      cancelled = true;
    };
  }, [token, logout]);

  return (
    <div className="shell">
      <header>
        <div className="brand">
          <Activity size={25} /> <span>FORMA<span className="accent">AI</span></span>
        </div>
        <span className="tag">EARLY ACCESS · v0.1</span>
      </header>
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
              <span>IN ARRIVO</span>
            </div>
            <div className="placeholder">
              <Activity size={34} />
              <p>Il tuo percorso inizierà qui</p>
              <small>Misurazioni, obiettivi e coaching AI</small>
            </div>
          </div>
        </section>
        {session ? (
          <AccountPanel session={session} onLogout={() => logout()} />
        ) : (
          <AuthPanel key={notice ?? 'auth'} onLogin={handleLogin} notice={notice} />
        )}
      </main>
      <footer>© FORMAAI · Prototipo tecnico — non è un servizio sanitario.</footer>
    </div>
  );
}

createRoot(document.getElementById('root')!).render(
  <React.StrictMode>
    <App />
  </React.StrictMode>,
);
