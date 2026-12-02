/// <reference types="vitest/config" />
import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';
import { VitePWA } from 'vite-plugin-pwa';

const api = { '/api': 'http://localhost:8080' };

// Build demo (npm run build:demo): sito statico in una sottocartella, es. GitHub Pages /formaai-demo/.
export default defineConfig(({ mode }) => {
  const demo = mode === 'demo';
  const base = demo ? '/formaai-demo/' : '/';
  return {
  base,
  plugins: [
    react(),
    // App installabile (PWA): manifest, icone e service worker (sw/sw.ts) per uso offline e notifiche push.
    VitePWA({
      strategies: 'injectManifest',
      srcDir: 'sw',
      filename: 'sw.ts',
      injectRegister: null, // registrazione in src/pwa.ts, solo nella build di produzione
      manifest: {
        name: demo ? 'FormaAI – Demo' : 'FormaAI – Coach fitness',
        short_name: 'FormaAI',
        description: 'Allenamento, alimentazione e progressi, con un coach che conosce i tuoi dati.',
        lang: 'it',
        start_url: base,
        scope: base,
        display: 'standalone',
        orientation: 'portrait',
        background_color: '#0d1322',
        theme_color: '#0d1322',
        icons: [
          { src: 'pwa-64x64.png', sizes: '64x64', type: 'image/png' },
          { src: 'pwa-192x192.png', sizes: '192x192', type: 'image/png' },
          { src: 'pwa-512x512.png', sizes: '512x512', type: 'image/png' },
          { src: 'maskable-icon-512x512.png', sizes: '512x512', type: 'image/png', purpose: 'maskable' },
        ],
      },
      injectManifest: { globPatterns: ['**/*.{js,css,html,svg,png,ico}'] },
      devOptions: { enabled: false },
    }),
  ],
  server: { proxy: api },
  // "npm run preview" serve la build con il service worker: utile per provare installazione e notifiche.
  // Per provarla sul telefono anche fuori casa con un tunnel HTTPS (localhost.run / Cloudflare quick tunnel).
  preview: { proxy: api, allowedHosts: ['.lhr.life', '.localhost.run', '.trycloudflare.com'] },
  test: {
    environment: 'jsdom',
    globals: true,
    setupFiles: ['./src/test/setup.ts'],
    // I test in e2e/ sono di Playwright (npm run test:e2e).
    include: ['src/**/*.test.{ts,tsx}'],
  },
};
});
