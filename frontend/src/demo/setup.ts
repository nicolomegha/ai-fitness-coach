/** Avvio della build demo (`npm run build:demo`): orologio fermo al giorno dei dati e finto backend nel browser. */
import { api } from '../auth';
import { freezeClock } from './clock';
import { demoAdapter, demoToday } from './fakeApi';

freezeClock(demoToday);
api.defaults.adapter = demoAdapter;
// Vista di partenza: sempre "Oggi", anche dopo una visita precedente.
try {
  if (!sessionStorage.getItem('formaai.demo.started')) {
    localStorage.removeItem('formaai.view');
    sessionStorage.setItem('formaai.demo.started', '1');
  }
} catch {
  // storage non disponibile: nessun problema
}
