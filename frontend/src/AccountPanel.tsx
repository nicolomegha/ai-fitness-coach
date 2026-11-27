import { Clock, LogOut, UserRound } from 'lucide-react';
import type { Session } from './auth';

type Props = {
  session: Session;
  onLogout: () => void;
};

export function AccountPanel({ session, onLogout }: Props) {
  const expires = new Date(session.expiresAt).toLocaleTimeString('it-IT', {
    hour: '2-digit',
    minute: '2-digit',
  });

  return (
    <section className="form-panel">
      <span className="eyebrow">SEI DENTRO</span>
      <h2>Ciao, benvenuto.</h2>
      <p>Hai effettuato l'accesso. Il profilo fitness e la dashboard arriveranno nei prossimi incrementi.</p>

      <dl className="account">
        <div>
          <dt><UserRound size={16} /> Account</dt>
          <dd>{session.email}</dd>
        </div>
        <div>
          <dt><Clock size={16} /> Sessione valida fino alle</dt>
          <dd>{expires}</dd>
        </div>
      </dl>

      <button type="button" className="secondary" onClick={onLogout}>
        <LogOut size={18} /> Esci
      </button>

      <div className="disclaimer">
        Per sicurezza la sessione dura 60 minuti e termina quando chiudi la scheda.
      </div>
    </section>
  );
}
