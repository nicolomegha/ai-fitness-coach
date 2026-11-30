import '@testing-library/jest-dom/vitest';
import { AxiosError, AxiosHeaders } from 'axios';

// jsdom non implementa ResizeObserver (usato dal grafico): versione minima che riporta una larghezza fissa.
class ResizeObserverStub {
  constructor(private readonly callback: ResizeObserverCallback) {}
  observe(target: Element) {
    this.callback([{ target, contentRect: { width: 600 } } as unknown as ResizeObserverEntry], this as unknown as ResizeObserver);
  }
  unobserve() {}
  disconnect() {}
}
globalThis.ResizeObserver ??= ResizeObserverStub as unknown as typeof ResizeObserver;

/** Errore HTTP come lo produrrebbe axios, per simulare le risposte del backend. */
export function httpError(status: number, data: object = {}): AxiosError {
  return new AxiosError(`HTTP ${status}`, String(status), undefined, undefined, {
    status,
    statusText: '',
    headers: {},
    config: { headers: new AxiosHeaders() },
    data,
  });
}
