const API_BASE_URL = (import.meta.env.VITE_API_BASE_URL || 'http://localhost:8080').replace(/\/$/, '');
const TOKEN_KEY = 'securescan_token';
export const authStore = {
  getToken: () => localStorage.getItem(TOKEN_KEY),
  setToken: token => localStorage.setItem(TOKEN_KEY, token),
  clear: () => localStorage.removeItem(TOKEN_KEY)
};
async function request(path, options = {}) {
  const headers = { ...(options.body ? { 'Content-Type': 'application/json' } : {}), ...(options.headers || {}) };
  const token = authStore.getToken();
  if (token) headers.Authorization = `Bearer ${token}`;
  let response;
  try { response = await fetch(`${API_BASE_URL}${path}`, { ...options, headers }); }
  catch { throw new Error(`Cannot reach backend at ${API_BASE_URL}. Start Spring Boot and check VITE_API_BASE_URL.`); }
  const raw = await response.text();
  let data = raw;
  try { data = raw ? JSON.parse(raw) : null; } catch { /* raw text response, including JWT */ }
  if (!response.ok) {
    const message = typeof data === 'string' ? data : data?.message || data?.error || `Request failed (${response.status})`;
    throw new Error(message);
  }
  return data;
}
const json = (method, value) => ({ method, body: JSON.stringify(value) });
export const api = {
  login: async ({ email, password }) => {
    const token = await request('/api/v1/auth/login', json('POST', { email, password }));
    if (typeof token !== 'string' || !token.trim()) throw new Error('Login API did not return a JWT token.');
    authStore.setToken(token.trim().replace(/^"|"$/g, ''));
    return token;
  },
  signup: details => request('/api/v1/users', json('POST', details)),
  getRepositories: () => request('/api/v1/repositories'),
  addRepository: ({ url }) => request('/api/v1/repositories', json('POST', { url })),
  startScan: ({ repositoryId }) => request('/api/v1/scans', json('POST', { repositoryId: Number(repositoryId) })),
  getScan: scanId => request(`/api/v1/scans/${scanId}`),
  getScanHistory: repositoryId => request(`/api/v1/scans/history/${repositoryId}`),
  getFindings: scanId => request(`/api/v1/scans/${scanId}/findings`),
  processScan: scanId => request(`/api/v1/scans/${scanId}/process`),
  getProfile: () => request('/api/v1/users/me'),
  updateProfile: details => request('/api/v1/users/me', json('PUT', details)),
  changePassword: details => request('/api/v1/users/me/password', json('PUT', details)),
  get baseUrl() { return API_BASE_URL; }
};
export function normalizeStatus(value) {
  const s = String(value || '').toUpperCase();
  if (['COMPLETED', 'SUCCESS'].includes(s)) return 'Completed';
  if (['RUNNING', 'IN_PROGRESS'].includes(s)) return 'Running';
  if (['FAILED', 'ERROR'].includes(s)) return 'Failed';
  return 'Pending';
}
