import React, { useEffect, useId, useRef, useState } from 'react';
import { Camera, X } from 'lucide-react';
import { createDetector, isFoodBarcode } from './barcode';

type Props = {
  onDetected: (code: string) => void;
  onClose: () => void;
};

/**
 * Inquadra il codice a barre con la fotocamera posteriore. Se la fotocamera non è disponibile (permesso negato,
 * computer senza webcam) si può fotografare il codice o scriverlo a mano. Nessuna immagine lascia il dispositivo:
 * la lettura avviene nel browser e al server arriva solo il numero del codice.
 */
export function BarcodeScanner({ onDetected, onClose }: Props) {
  const id = useId();
  const videoRef = useRef<HTMLVideoElement>(null);
  const [state, setState] = useState<'starting' | 'scanning' | 'nocamera' | 'reading'>('starting');
  const [manual, setManual] = useState('');
  const [error, setError] = useState('');
  const done = useRef(false);

  useEffect(() => {
    let stream: MediaStream | null = null;
    let timer: ReturnType<typeof setTimeout> | undefined;
    let cancelled = false;

    function found(code: string) {
      if (done.current) return;
      done.current = true;
      navigator.vibrate?.(60);
      onDetected(code);
    }

    (async () => {
      if (!navigator.mediaDevices?.getUserMedia) {
        setState('nocamera');
        return;
      }
      try {
        stream = await navigator.mediaDevices.getUserMedia({ video: { facingMode: { ideal: 'environment' } }, audio: false });
        if (cancelled) return;
        const video = videoRef.current!;
        video.srcObject = stream;
        await video.play();
        const detector = await createDetector();
        setState('scanning');
        const loop = async () => {
          if (cancelled || done.current) return;
          try {
            if (video.readyState >= 2) {
              const codes = await detector.detect(video);
              if (codes.length > 0) return found(codes[0]);
            }
          } catch {
            // Fotogramma non leggibile: si riprova.
          }
          timer = setTimeout(() => void loop(), 250);
        };
        void loop();
      } catch {
        if (!cancelled) setState('nocamera');
      }
    })();

    return () => {
      cancelled = true;
      if (timer) clearTimeout(timer);
      stream?.getTracks().forEach(t => t.stop());
    };
  }, [onDetected]);

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => e.key === 'Escape' && onClose();
    document.addEventListener('keydown', onKey);
    return () => document.removeEventListener('keydown', onKey);
  }, [onClose]);

  async function fromPhoto(e: React.ChangeEvent<HTMLInputElement>) {
    const file = e.target.files?.[0];
    e.target.value = '';
    if (!file) return;
    setError('');
    setState('reading');
    try {
      const [detector, bitmap] = await Promise.all([createDetector(), createImageBitmap(file)]);
      const codes = await detector.detect(bitmap);
      bitmap.close();
      if (codes.length > 0) onDetected(codes[0]);
      else setError('Non trovo un codice a barre nella foto: avvicinati e inquadralo dritto, con buona luce.');
    } catch {
      setError('Non sono riuscito a leggere la foto. Prova a scrivere il codice.');
    } finally {
      setState('nocamera');
    }
  }

  function submitManual(e: React.FormEvent) {
    e.preventDefault();
    const code = manual.replace(/\s/g, '');
    if (isFoodBarcode(code)) onDetected(code);
    else setError('Il codice ha 8, 12 o 13 cifre (sotto le barre).');
  }

  return (
    <div className="scanner" role="dialog" aria-modal="true" aria-labelledby={`${id}-title`}>
      <div className="scanner-head">
        <h4 id={`${id}-title`}>Scansiona il codice a barre</h4>
        <button type="button" className="icon-button" onClick={onClose} aria-label="Chiudi lo scanner">
          <X size={18} />
        </button>
      </div>

      {state !== 'nocamera' && state !== 'reading' && (
        <div className="scanner-view">
          <video ref={videoRef} muted playsInline aria-label="Anteprima della fotocamera" />
          <span className="scanner-frame" aria-hidden="true" />
          <p className="scanner-hint" role="status">
            {state === 'starting' ? 'Avvio la fotocamera…' : 'Inquadra le barre nel riquadro: la lettura è automatica.'}
          </p>
        </div>
      )}

      {(state === 'nocamera' || state === 'reading') && (
        <div className="scanner-fallback">
          <p className="muted">
            {state === 'reading' ? 'Leggo il codice…' : 'Fotocamera non disponibile: fotografa il codice oppure scrivilo.'}
          </p>
          <label className="secondary compact file-button">
            <Camera size={16} /> Fotografa il codice
            <input type="file" accept="image/*" capture="environment" onChange={e => void fromPhoto(e)} className="sr-only" />
          </label>
        </div>
      )}

      <form className="scanner-manual" onSubmit={submitManual}>
        <label htmlFor={`${id}-code`}>Oppure scrivi il codice</label>
        <div className="row-actions">
          <input id={`${id}-code`} inputMode="numeric" autoComplete="off" value={manual} maxLength={16}
            onChange={e => setManual(e.target.value)} placeholder="8001234567890" />
          <button type="submit" className="secondary compact">Cerca</button>
        </div>
      </form>
      {error && <div role="alert" className="status error">{error}</div>}
      <p className="coach-disclaimer">La lettura avviene sul dispositivo: al server arriva solo il numero del codice.</p>
    </div>
  );
}
