import { useEffect, useRef, useState, type ReactNode } from 'react';
import { X } from 'lucide-react';

/** Versione dell'informativa: deve coincidere con app.privacy.policy-version del backend. */
export const POLICY_VERSION = '2026-12-01';

/**
 * Bozza di informativa privacy (GDPR, artt. 13 e 9). I dati tra [parentesi quadre] vanno completati dal titolare,
 * e il testo va fatto rivedere da un professionista prima di aprire il servizio al pubblico.
 */
export function PrivacyPolicyText() {
  return (
    <div className="policy">
      <p className="muted-note">Versione {POLICY_VERSION}. Bozza da completare e far verificare prima della pubblicazione.</p>

      <h4>1. Titolare del trattamento</h4>
      <p>
        [Nome e cognome o ragione sociale], [indirizzo], email [contatto privacy]. Per qualsiasi richiesta sui tuoi dati
        puoi scrivere a questo indirizzo.
      </p>

      <h4>2. Quali dati trattiamo</h4>
      <ul>
        <li><strong>Account</strong>: email e password (conservata solo in forma cifrata, non leggibile).</li>
        <li>
          <strong>Dati relativi alla salute</strong>: altezza, peso, misure corporee, data di nascita, sesso, livello di
          attività, obiettivo, preferenze alimentari, allergie e intolleranze, diario alimentare, allenamenti.
        </li>
        <li><strong>Contenuti generati</strong>: piani di allenamento, menu settimanali e consigli del coach.</li>
        <li>
          <strong>Chat con il coach</strong>: i messaggi non sono salvati sul server; restano nel browser fino alla chiusura
          della scheda.
        </li>
      </ul>

      <h4>3. Perché e su quale base</h4>
      <ul>
        <li>
          Fornirti il servizio (obiettivi, monitoraggio, piani): i dati sulla salute sono una categoria particolare e li
          trattiamo solo con il tuo <strong>consenso esplicito</strong> (art. 9.2.a GDPR), obbligatorio per usare l'app.
        </li>
        <li>
          <strong>Funzioni AI</strong> (chat, stima dei pasti da descrizione o da foto, piani e menu generati, modifiche al
          menu chieste in chat): solo con un <strong>consenso separato e facoltativo</strong>. Senza, l'app funziona con piani e
          menu calcolati da regole e la chat resta spenta.
        </li>
        <li>Sicurezza del servizio (prevenzione di abusi): legittimo interesse.</li>
      </ul>

      <h4>4. Funzioni AI e trasferimento fuori dall'UE</h4>
      <p>
        Le funzioni AI usano Groq, Inc. (Stati Uniti) come fornitore. Quando le usi inviamo a Groq solo quanto serve alla
        singola richiesta: il tuo messaggio, la descrizione o la foto del pasto (che non viene salvata da FormaAI), un riepilogo dei dati del profilo e degli ultimi
        giorni, il menu del giorno. Non inviamo email né password. Il trasferimento avviene sulla base delle garanzie
        previste dal GDPR (artt. 44 e seguenti) [da verificare: Data Privacy Framework o clausole contrattuali tipo].
        Puoi revocare il consenso in ogni momento dal tuo profilo.
      </p>

      <h4>5. Ricerca dei prodotti confezionati</h4>
      <p>
        La ricerca per nome o codice a barre interroga Open Food Facts: inviamo solo il testo cercato o il codice, mai dati
        personali. Il codice a barre viene letto sul tuo dispositivo: le immagini della fotocamera non lasciano il telefono.
      </p>

      <h4>6. Per quanto tempo</h4>
      <p>
        Finché mantieni l'account. Se lo elimini, cancelliamo subito tutti i dati collegati. [Da definire: eventuali copie
        di backup e relativi tempi di cancellazione.]
      </p>

      <h4>7. I tuoi diritti</h4>
      <p>
        Puoi accedere ai tuoi dati, correggerli, scaricarli in un file (portabilità), revocare i consensi, chiedere la
        limitazione o opporti al trattamento ed eliminare l'account. Scarica ed elimina sono disponibili direttamente nel
        profilo, sezione "Privacy e dati". La revoca non rende illecito il trattamento fatto prima. Puoi anche proporre
        reclamo al Garante per la protezione dei dati personali (garanteprivacy.it).
      </p>

      <h4>8. Avvertenza</h4>
      <p>
        FormaAI non è un dispositivo medico e non sostituisce il parere di un medico o di un nutrizionista. Le risposte
        generate dall'AI possono contenere errori.
      </p>
    </div>
  );
}

/** Link che apre l'informativa in una finestra sopra la pagina. */
export function PrivacyLink({ children = 'informativa privacy' }: { children?: ReactNode }) {
  const [open, setOpen] = useState(false);
  return (
    <>
      <button type="button" className="link-button inline" onClick={() => setOpen(true)}>
        {children}
      </button>
      {open && <PrivacyDialog onClose={() => setOpen(false)} />}
    </>
  );
}

function PrivacyDialog({ onClose }: { onClose: () => void }) {
  const closeRef = useRef<HTMLButtonElement>(null);
  useEffect(() => {
    const opener = document.activeElement as HTMLElement | null;
    closeRef.current?.focus();
    function onKey(e: KeyboardEvent) {
      if (e.key === 'Escape') onClose();
    }
    document.addEventListener('keydown', onKey);
    return () => {
      document.removeEventListener('keydown', onKey);
      opener?.focus?.();
    };
  }, [onClose]);

  return (
    <div className="modal-backdrop" onClick={e => e.target === e.currentTarget && onClose()}>
      <div className="modal" role="dialog" aria-modal="true" aria-labelledby="policy-title">
        <div className="modal-head">
          <h3 id="policy-title">Informativa privacy</h3>
          <button ref={closeRef} type="button" className="icon-button" onClick={onClose} aria-label="Chiudi l'informativa">
            <X size={18} />
          </button>
        </div>
        <PrivacyPolicyText />
      </div>
    </div>
  );
}
