import { useState, type FormEvent } from "react";
import { login, signup, type Me } from "./api/auth";

type Mode = "login" | "signup";

export default function AuthPage({ onAuthenticated }: { onAuthenticated: (me: Me) => void }) {
  const [mode, setMode] = useState<Mode>("login");
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [teamName, setTeamName] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function submit(event: FormEvent) {
    event.preventDefault();
    setError(null);
    setBusy(true);
    try {
      if (mode === "signup") await signup(email, password, teamName);
      onAuthenticated(await login(email, password));
    } catch (e) {
      setError(e instanceof Error ? e.message : "알 수 없는 오류");
    } finally {
      setBusy(false);
    }
  }

  return (
    <main className="auth">
      <h1 className="brand">Briefly</h1>
      <p className="tagline">Work smarter, not longer.</p>

      <form onSubmit={submit}>
        <label>
          이메일
          <input type="email" value={email} required onChange={(e) => setEmail(e.target.value)} />
        </label>

        <label>
          비밀번호
          <input
            type="password"
            value={password}
            required
            minLength={8}
            onChange={(e) => setPassword(e.target.value)}
          />
        </label>

        {mode === "signup" && (
          <label>
            팀 이름
            <input value={teamName} required onChange={(e) => setTeamName(e.target.value)} />
          </label>
        )}

        {error && <p className="error">{error}</p>}

        <button type="submit" disabled={busy}>
          {busy ? "처리 중…" : mode === "login" ? "로그인" : "팀 만들고 시작하기"}
        </button>
      </form>

      <button className="link" onClick={() => { setMode(mode === "login" ? "signup" : "login"); setError(null); }}>
        {mode === "login" ? "팀이 없으신가요? 회원가입" : "이미 계정이 있으신가요? 로그인"}
      </button>
    </main>
  );
}
