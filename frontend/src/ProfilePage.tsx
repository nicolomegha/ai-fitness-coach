import { LogOut, UserRound } from 'lucide-react';
import type { Session } from './auth';
import { PrivacySection } from './PrivacySection';
import { ChangePasswordForm } from './AccountSecurity';
import { AppSection } from './AppSection';
import { ProfilePanel } from './ProfilePanel';
import { TargetsCard } from './TargetsCard';

type Props = {
  session: Session;
  onUnauthorized: () => void;
  onLogout: () => void;
  onHealthConsentRevoked?: () => void;
  onDeleted?: () => void;
  onSessionChange?: (next: Session) => void;
  dataVersion?: number;
  onDataChange?: () => void;
};

/** Pagina dell'utente autenticato: dati del profilo (lettura e modifica), obiettivi che ne derivano e account. */
export function ProfilePage({
  session,
  onUnauthorized,
  onLogout,
  onHealthConsentRevoked = () => {},
  onDeleted = onLogout,
  onSessionChange = () => {},
  dataVersion = 0,
  onDataChange,
}: Props) {
  return (
    <main className="app">
      <div className="dash">
        <div className="dash-head">
          <div>
            <span className="eyebrow">ACCOUNT</span>
            <h2>Il tuo profilo</h2>
          </div>
        </div>
        <ProfilePanel
          session={session}
          onUnauthorized={onUnauthorized}
          dataVersion={dataVersion}
          onDataChange={onDataChange}
        />
      </div>

      <aside className="side">
        <TargetsCard session={session} onUnauthorized={onUnauthorized} dataVersion={dataVersion} />
        <section className="card account" aria-labelledby="account-title">
          <div className="card-head">
            <h3 id="account-title">Account</h3>
          </div>
          <p className="account-email" title={session.email}>
            <UserRound size={16} aria-hidden="true" /> <span>{session.email}</span>
          </p>
          <p className="muted">Resti connesso su questo dispositivo fino a 30 giorni. "Esci" chiude la sessione.</p>
          <ChangePasswordForm session={session} onChanged={onSessionChange} onUnauthorized={onUnauthorized} />
          <button type="button" className="secondary compact" onClick={onLogout}>
            <LogOut size={16} /> Esci
          </button>
        </section>
        <AppSection session={session} onUnauthorized={onUnauthorized} />
        <PrivacySection
          session={session}
          onUnauthorized={onUnauthorized}
          onHealthConsentRevoked={onHealthConsentRevoked}
          onDeleted={onDeleted}
        />
      </aside>
    </main>
  );
}
