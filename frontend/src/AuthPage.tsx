import { useState, type FormEvent } from "react";
import { login, signup, type Me } from "./api/auth";
import { LogoMark } from "./components/Logo";

type Mode = "login" | "signup";

export default function AuthPage({ onAuthenticated }: { onAuthenticated: (me: Me) => void }) {
  const [mode, setMode] = useState<Mode>("login");
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [teamName, setTeamName] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const signingUp = mode === "signup";

  async function submit(event: FormEvent) {
    event.preventDefault();
    setError(null);
    setBusy(true);
    try {
      if (signingUp) await signup(email, password, teamName);
      onAuthenticated(await login(email, password));
    } catch (e) {
      setError(e instanceof Error ? e.message : "알 수 없는 오류가 발생했습니다.");
    } finally {
      setBusy(false);
    }
  }

  function toggleMode() {
    setMode(signingUp ? "login" : "signup");
    setError(null);
  }

  return (
    <main className="auth">
      <div className="auth-card">
        <span className="auth-mark">
          <LogoMark size={32} />
        </span>
        <h1>{signingUp ? "팀 워크스페이스 만들기" : "Briefly에 로그인"}</h1>
        <p className="tagline">Work smarter, not longer.</p>

        <form onSubmit={submit}>
          {signingUp && (
            <label className="field">
              <span>팀 이름</span>
              <input
                value={teamName}
                required
                maxLength={100}
                placeholder="Acme"
                onChange={(e) => setTeamName(e.target.value)}
              />
            </label>
          )}

          <label className="field">
            <span>이메일</span>
            <input
              type="email"
              value={email}
              required
              autoComplete="email"
              placeholder="you@company.com"
              onChange={(e) => setEmail(e.target.value)}
            />
          </label>

          <label className="field">
            <span>비밀번호</span>
            <input
              type="password"
              value={password}
              required
              minLength={8}
              autoComplete={signingUp ? "new-password" : "current-password"}
              placeholder="8자 이상"
              onChange={(e) => setPassword(e.target.value)}
            />
          </label>

          {error && <p className="alert">{error}</p>}

          <button type="submit" className="btn block" disabled={busy}>
            {busy ? "처리 중…" : signingUp ? "워크스페이스 만들기" : "로그인"}
          </button>
        </form>

        <footer>
          {signingUp ? "이미 계정이 있으신가요? " : "팀이 없으신가요? "}
          <button type="button" className="btn link" onClick={toggleMode}>
            {signingUp ? "로그인" : "회원가입"}
          </button>
        </footer>
      </div>
    </main>
  );
}
