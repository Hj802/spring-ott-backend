import http from 'k6/http';

export const BASE = __ENV.BASE || 'http://127.0.0.1:8081';
// Test-only password of the seeded load accounts (loadtest/seed/generate_catalog.py).
const PASSWORD = __ENV.LOAD_PASSWORD || 'loadtest-password-2026';

function sessionCookie(res) {
  const cookie = res.cookies.session_id && res.cookies.session_id[0];
  return cookie ? cookie.value : null;
}

/**
 * Logs in through the public contract: CSRF token on an anonymous session, then JSON login with
 * that token. Returns the post-login session ID, which callers send explicitly per request so
 * every virtual user can pick any of the logged-in sessions, as in the C scripts.
 */
export function login(username) {
  // A fresh jar per login: otherwise the previous account's session is sent automatically, the
  // server reuses it and no new anonymous session cookie is issued.
  const jar = new http.CookieJar();
  const csrf = http.get(`${BASE}/api/auth/csrf`, { jar });
  const anonymous = sessionCookie(csrf);
  if (csrf.status !== 200 || !anonymous) throw new Error(`csrf failed: ${csrf.status}`);
  const res = http.post(
    `${BASE}/api/auth/login`,
    JSON.stringify({ username, password: PASSWORD }),
    {
      headers: {
        'Content-Type': 'application/json',
        'X-CSRF-TOKEN': csrf.json('token'),
        Cookie: `session_id=${anonymous}`,
      },
      jar,
    },
  );
  const sid = sessionCookie(res);
  if (res.status !== 200 || !sid) throw new Error(`login failed for ${username}: ${res.status}`);
  return sid;
}

export function loginUsers(n) {
  const sessions = [];
  for (let i = 0; i < n; i++) {
    sessions.push(login(`load_user_${String(i).padStart(3, '0')}`));
  }
  return sessions;
}

export function withSession(sid) {
  return { headers: { Cookie: `session_id=${sid}` } };
}
