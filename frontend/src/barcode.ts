/** Formati dei codici a barre sugli alimenti confezionati. */
const FORMATS = ['ean_13', 'ean_8', 'upc_a', 'upc_e'] as const;

type Source = HTMLVideoElement | ImageBitmap | HTMLCanvasElement;
export type Detector = { detect: (source: Source) => Promise<string[]> };

type NativeDetector = { detect: (s: Source) => Promise<{ rawValue: string }[]> };
type NativeDetectorClass = {
  new (options: { formats: readonly string[] }): NativeDetector;
  getSupportedFormats?: () => Promise<string[]>;
};

let cached: Promise<Detector> | null = null;

/**
 * Lettore di codici a barre: quello del browser se c'è (Chrome su Android, Edge), altrimenti ZXing in WebAssembly
 * (Safari, Firefox). Il file .wasm è servito dall'app stessa, senza CDN esterni.
 */
export function createDetector(): Promise<Detector> {
  if (!cached) cached = build();
  return cached;
}

async function build(): Promise<Detector> {
  const native = (globalThis as { BarcodeDetector?: NativeDetectorClass }).BarcodeDetector;
  if (native) {
    const supported = (await native.getSupportedFormats?.().catch(() => [])) ?? [];
    if (FORMATS.some(f => supported.includes(f))) return wrap(new native({ formats: FORMATS.filter(f => supported.includes(f)) }));
  }
  const [{ BarcodeDetector, setZXingModuleOverrides }, { default: wasmUrl }] = await Promise.all([
    import('barcode-detector/ponyfill'),
    import('zxing-wasm/reader/zxing_reader.wasm?url'),
  ]);
  setZXingModuleOverrides({ locateFile: (path: string, prefix: string) => (path.endsWith('.wasm') ? wasmUrl : prefix + path) });
  return wrap(new BarcodeDetector({ formats: [...FORMATS] }) as unknown as NativeDetector);
}

function wrap(detector: NativeDetector): Detector {
  return { detect: async source => (await detector.detect(source)).map(r => r.rawValue).filter(isFoodBarcode) };
}

/** 8, 12 o 13 cifre: EAN-8, UPC-A, EAN-13 (come accetta il backend). */
export function isFoodBarcode(code: string): boolean {
  return /^\d{8}$|^\d{12,13}$/.test(code);
}
