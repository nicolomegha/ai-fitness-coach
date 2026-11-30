import { useEffect, useId, useRef, useState, type KeyboardEvent } from 'react';
import { ChevronDown, LogOut, UserRound } from 'lucide-react';

type Props = {
  email: string;
  /** La pagina del profilo è aperta: l'icona resta evidenziata. */
  active?: boolean;
  onProfile: () => void;
  onLogout: () => void;
};

/**
 * Icona utente in alto a destra: apre un piccolo menu con l'account, il profilo e l'uscita.
 * Si chiude con Esc, con un clic fuori o scegliendo una voce; da tastiera le frecce scorrono le voci.
 */
export function UserMenu({ email, active = false, onProfile, onLogout }: Props) {
  const [open, setOpen] = useState(false);
  const wrapRef = useRef<HTMLDivElement>(null);
  const buttonRef = useRef<HTMLButtonElement>(null);
  const menuId = useId();

  useEffect(() => {
    if (!open) return;
    const first = wrapRef.current?.querySelector<HTMLElement>('[role="menuitem"]');
    first?.focus();
    function onPointer(e: PointerEvent) {
      if (!wrapRef.current?.contains(e.target as Node)) setOpen(false);
    }
    document.addEventListener('pointerdown', onPointer);
    return () => document.removeEventListener('pointerdown', onPointer);
  }, [open]);

  function close(focusButton = true) {
    setOpen(false);
    if (focusButton) buttonRef.current?.focus();
  }

  function onMenuKey(e: KeyboardEvent) {
    const items = [...(wrapRef.current?.querySelectorAll<HTMLElement>('[role="menuitem"]') ?? [])];
    const i = items.indexOf(document.activeElement as HTMLElement);
    if (e.key === 'Escape') {
      e.preventDefault();
      close();
    } else if (e.key === 'ArrowDown' || e.key === 'ArrowUp') {
      e.preventDefault();
      const next = (i + (e.key === 'ArrowDown' ? 1 : -1) + items.length) % items.length;
      items[next]?.focus();
    } else if (e.key === 'Tab') {
      setOpen(false);
    }
  }

  return (
    <div className="user-menu" ref={wrapRef}>
      <button
        ref={buttonRef}
        type="button"
        className={`user-button${active ? ' active' : ''}`}
        aria-haspopup="menu"
        aria-expanded={open}
        aria-controls={open ? menuId : undefined}
        aria-label="Account"
        onClick={() => setOpen(o => !o)}
      >
        <span className="avatar" aria-hidden="true">
          <UserRound size={18} />
        </span>
        <ChevronDown size={15} aria-hidden="true" />
      </button>
      {open && (
        <div className="user-dropdown" id={menuId} role="menu" aria-label="Account" onKeyDown={onMenuKey}>
          <div className="user-dropdown-email" title={email}>
            <span>Accesso come</span>
            <strong>{email}</strong>
          </div>
          <button
            type="button"
            role="menuitem"
            onClick={() => {
              close(false);
              onProfile();
            }}
          >
            <UserRound size={16} aria-hidden="true" /> Il tuo profilo
          </button>
          <button
            type="button"
            role="menuitem"
            onClick={() => {
              close(false);
              onLogout();
            }}
          >
            <LogOut size={16} aria-hidden="true" /> Esci
          </button>
        </div>
      )}
    </div>
  );
}
