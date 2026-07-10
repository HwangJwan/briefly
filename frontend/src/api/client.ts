const API_URL = "http://localhost:8080";

/**
 * Access Token은 **메모리에만** 둔다. localStorage에 두면 XSS가 그대로 훔쳐간다.
 * 새로고침하면 사라지고, httpOnly 쿠키로 오는 Refresh Token으로 복구한다.
 */
let accessToken: string | null = null;

export function setAccessToken(token: string | null) {
  accessToken = token;
}

/**
 * refresh·logout 은 쿠키 인증이라 CSRF 토큰이 필요하다.
 * XSRF-TOKEN 쿠키는 세션 쿠키라 브라우저를 새로 열면 없으므로 여기서 시드한다.
 *
 * 서버가 돌려주는 token은 XOR 마스킹된 값이고, 쿠키에는 원본이 들어간다.
 * 우리는 응답의 값을 헤더에 그대로 실으면 된다 — 쿠키를 읽을 필요가 없다.
 */
let csrf: { headerName: string; token: string } | null = null;

async function getCsrf() {
  if (!csrf) {
    const response = await fetch(`${API_URL}/api/auth/csrf`, { credentials: "include" });
    if (!response.ok) throw new Error("Failed to obtain CSRF token");
    csrf = await response.json();
  }
  return csrf!;
}

/** 동시에 401이 여러 개 떠도 재발급은 한 번만 나간다. */
let inFlightRefresh: Promise<boolean> | null = null;

export function refresh(): Promise<boolean> {
  inFlightRefresh ??= rotateRefreshToken().finally(() => {
    inFlightRefresh = null;
  });
  return inFlightRefresh;
}

async function rotateRefreshToken(): Promise<boolean> {
  const { headerName, token } = await getCsrf();
  const response = await fetch(`${API_URL}/api/auth/refresh`, {
    method: "POST",
    credentials: "include",
    headers: { [headerName]: token },
  });

  if (!response.ok) {
    setAccessToken(null);
    return false;
  }
  const body = await response.json();
  setAccessToken(body.accessToken);
  return true;
}

export async function apiFetch(path: string, init: RequestInit = {}, retryOn401 = true): Promise<Response> {
  const headers = new Headers(init.headers);
  if (accessToken) headers.set("Authorization", `Bearer ${accessToken}`);

  const response = await fetch(`${API_URL}${path}`, { ...init, headers, credentials: "include" });

  // 로그인 실패도 401이다. 인증 엔드포인트에서 재발급을 시도하면 RT만 쓸데없이 회전한다.
  const isAuthEndpoint = path.startsWith("/api/auth/");
  if (response.status === 401 && retryOn401 && !isAuthEndpoint && (await refresh())) {
    return apiFetch(path, init, false);
  }
  return response;
}

export async function apiJson<T>(path: string, init: RequestInit = {}): Promise<T> {
  const response = await apiFetch(path, init);
  if (!response.ok) throw await toError(response);
  return response.json();
}

export function jsonBody(body: unknown): RequestInit {
  return {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(body),
  };
}

export async function csrfHeaders(): Promise<Record<string, string>> {
  const { headerName, token } = await getCsrf();
  return { [headerName]: token };
}

export async function toError(response: Response): Promise<Error> {
  const detail = await response.json().catch(() => null);
  return new Error(detail?.detail ?? detail?.message ?? `요청 실패 (${response.status})`);
}
