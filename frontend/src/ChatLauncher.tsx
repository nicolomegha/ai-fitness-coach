import { useEffect, useRef, useState } from 'react';
import { MessageCircle, X } from 'lucide-react';
import type { Session } from './auth';
import { CoachChat } from './CoachChat';

type Props = {
  session: Session;
  onUnauthorized: () => void;
};

/**
 * Chat con il coach disponibile in ogni pagina: un pulsante fisso in basso a destra apre un pannello
 * sopra la pagina, senza cambiare sezione. Il pannello resta montato quando è chiuso, così una risposta
 * in arrivo non si perde; Esc lo chiude e il focus torna al pulsante.
 */
export function ChatLauncher({ session, onUnauthorized }: Props) {
  const [open, setOpen] = useState(false);
  const buttonRef = useRef<HTMLButtonElement>(null);

  useEffect(() => {
    if (!open) return;
    function onKey(e: KeyboardEvent) {
      if (e.key === 'Escape') close();
    }
    document.addEventListener('keydown', onKey);
    return () => document.removeEventListener('keydown', onKey);
  }, [open]);

  // Sul telefono la chat occupa lo schermo: la pagina sotto non scorre e il pannello segue
  // l'area visibile reale, così la tastiera dell'iPhone non copre il campo di testo.
  useEffect(() => {
    if (!open) return;
    const root = document.documentElement;
    root.classList.add('chat-open');
    const vv = window.visualViewport;
    const fit = () => {
      if (!vv) return;
      root.style.setProperty('--vv-h', `${vv.height}px`);
      root.style.setProperty('--vv-top', `${vv.offsetTop}px`);
    };
    fit();
    vv?.addEventListener('resize', fit);
    vv?.addEventListener('scroll', fit);
    return () => {
      root.classList.remove('chat-open');
      root.style.removeProperty('--vv-h');
      root.style.removeProperty('--vv-top');
      vv?.removeEventListener('resize', fit);
      vv?.removeEventListener('scroll', fit);
    };
  }, [open]);

  function close() {
    setOpen(false);
    buttonRef.current?.focus();
  }

  return (
    <>
      <div className="chat-panel" role="dialog" aria-label="Chat con il coach" hidden={!open}>
        <CoachChat session={session} onUnauthorized={onUnauthorized} onClose={close} open={open} />
      </div>
      <button
        ref={buttonRef}
        type="button"
        className={`chat-launcher${open ? ' open' : ''}`}
        aria-expanded={open}
        aria-label={open ? 'Chiudi la chat con il coach' : 'Chiedi al coach'}
        onClick={() => (open ? close() : setOpen(true))}
      >
        {open ? <X size={22} aria-hidden="true" /> : <MessageCircle size={22} aria-hidden="true" />}
        <span className="chat-launcher-label">{open ? 'Chiudi' : 'Chiedi al coach'}</span>
      </button>
    </>
  );
}
