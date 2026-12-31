import { defineConfig } from 'vite';
import { svelte } from '@sveltejs/vite-plugin-svelte';
import { queryConfig } from './config/advanced.mjs';

export default defineConfig({
  plugins: [svelte(), {
    name: 'habits-build-config',
    enforce: 'pre',
    resolveId(id) { if (id === '#habits-query-config') return '\0habits-query-config'; },
    load(id) { if (id === '\0habits-query-config') return `export const queryConfig = Object.freeze(${JSON.stringify(queryConfig)});`; },
  }],
  server: { host: '127.0.0.1', port: 5173, strictPort: true },
  clearScreen: false,
});
