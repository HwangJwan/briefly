import { useEffect, useState } from "react";
import AuthPage from "./AuthPage";
import Workspace from "./Workspace";
import { restoreSession, type Me } from "./api/auth";
import "./App.css";

export default function App() {
  const [me, setMe] = useState<Me | null>(null);
  const [restoring, setRestoring] = useState(true);

  // 새로고침하면 AT(메모리)는 사라진다. httpOnly RT 쿠키로 세션을 되살린다.
  useEffect(() => {
    restoreSession()
      .then(setMe)
      .catch(() => setMe(null))
      .finally(() => setRestoring(false));
  }, []);

  if (restoring) return <main className="loading">불러오는 중…</main>;
  return me ? <Workspace me={me} onLoggedOut={() => setMe(null)} /> : <AuthPage onAuthenticated={setMe} />;
}
