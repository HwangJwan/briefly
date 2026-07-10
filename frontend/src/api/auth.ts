import { apiFetch, apiJson, csrfHeaders, jsonBody, refresh, setAccessToken, toError } from "./client";

export type Me = {
  userId: number;
  email: string;
  teamId: number;
  role: "OWNER" | "ADMIN" | "MEMBER" | "GUEST";
};

export async function signup(email: string, password: string, teamName: string) {
  const response = await apiFetch("/api/auth/signup", jsonBody({ email, password, teamName }));
  if (!response.ok) throw await toError(response);
}

export async function signupByInvite(token: string, password: string) {
  const response = await apiFetch("/api/auth/signup/invite", jsonBody({ token, password }));
  if (!response.ok) throw await toError(response);
}

export async function login(email: string, password: string): Promise<Me> {
  const response = await apiFetch("/api/auth/login", jsonBody({ email, password }));
  if (!response.ok) throw await toError(response);

  const body = await response.json();
  setAccessToken(body.accessToken);
  return me();
}

export async function logout() {
  await apiFetch("/api/auth/logout", { method: "POST", headers: await csrfHeaders() });
  setAccessToken(null);
}

export function me(): Promise<Me> {
  return apiJson<Me>("/api/me");
}

/** 새로고침 복구: AT는 메모리에 없지만 RT 쿠키는 살아 있을 수 있다. */
export async function restoreSession(): Promise<Me | null> {
  return (await refresh()) ? me() : null;
}

export async function invite(email: string, role: Me["role"]): Promise<string> {
  const body = await apiJson<{ token: string }>("/api/teams/invitations", jsonBody({ email, role }));
  return body.token;
}
