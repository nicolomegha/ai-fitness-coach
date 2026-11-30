import { Component, type ErrorInfo, type ReactNode } from 'react';
import { RefreshCw, TriangleAlert } from 'lucide-react';

type Props = { children: ReactNode };
type State = { failed: boolean };

/**
 * Se un componente si rompe durante il rendering, mostra un messaggio con "Ricarica" invece di una pagina bianca.
 * L'errore resta nella console del browser; non viene inviato a servizi esterni.
 */
export class ErrorBoundary extends Component<Props, State> {
  state: State = { failed: false };

  static getDerivedStateFromError(): State {
    return { failed: true };
  }

  componentDidCatch(error: Error, info: ErrorInfo) {
    console.error('Errore nell\'interfaccia', error, info.componentStack);
  }

  render() {
    if (!this.state.failed) return this.props.children;
    return (
      <main className="consent-gate">
        <section className="card consent-card" role="alert">
          <TriangleAlert size={22} aria-hidden="true" className="error-icon" />
          <h2>Qualcosa è andato storto</h2>
          <p>
            Si è verificato un errore imprevisto nella pagina. I tuoi dati sono al sicuro sul server: ricarica per
            riprendere da dove eri.
          </p>
          <button type="button" className="primary" onClick={() => window.location.reload()}>
            <RefreshCw size={16} /> Ricarica la pagina
          </button>
        </section>
      </main>
    );
  }
}
