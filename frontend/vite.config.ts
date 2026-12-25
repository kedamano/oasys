import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

export default defineConfig({
  plugins: [react()],
  base: '/app/',
  build: {
    outDir: '../src/main/resources/static/app',
    emptyOutDir: true,
    sourcemap: false,
  },
  server: {
    port: 5173,
    proxy: {
      '/api': 'http://127.0.0.1:8088',
      '/ai': 'http://127.0.0.1:8088',
      '/logins': 'http://127.0.0.1:8088',
      '/captcha': 'http://127.0.0.1:8088',
      '/css': 'http://127.0.0.1:8088',
      '/js': 'http://127.0.0.1:8088',
      '/images': 'http://127.0.0.1:8088',
    },
  },
});
