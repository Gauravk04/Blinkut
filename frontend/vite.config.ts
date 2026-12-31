import react from '@vitejs/plugin-react';
import { defineConfig, loadEnv } from 'vite';

export default defineConfig(({ mode }) => {
  // With VITE_API_BASE_URL=/api/v1 the site and the API share an address, so the session cookie works.
  const target = loadEnv(mode, process.cwd(), '').API_PROXY_TARGET || 'http://localhost:8080';
  const proxy = { '/api': { target } };
  return { plugins: [react()], server: { proxy }, preview: { proxy } };
});
