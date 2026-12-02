/**
 * Orologio della demo: parte dal pomeriggio del giorno in cui i dati sono stati registrati e scorre normalmente.
 * Così anelli, settimana, check-in e "oggi" restano coerenti anche aprendo la demo mesi dopo.
 */
export function freezeClock(today: string) {
  const RealDate = Date;
  // 14:30 a Roma (dicembre: UTC+1). Il diario di "oggi" ha colazione, spuntino e pranzo.
  const start = RealDate.parse(`${today}T13:30:00Z`);
  const realStart = RealDate.now();
  const now = () => start + (RealDate.now() - realStart);

  class DemoDate extends RealDate {
    constructor(...args: unknown[]) {
      if (args.length === 0) super(now());
      else super(...(args as [string | number | Date]));
    }

    static now() {
      return now();
    }
  }
  globalThis.Date = DemoDate as DateConstructor;
}
