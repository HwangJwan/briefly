import { useEffect, useState, type ChangeEvent } from "react";
import { invite, logout, type Me } from "./api/auth";
import { listDocuments, uploadDocument, type Document } from "./api/documents";

const canUpload = (role: Me["role"]) => role !== "GUEST";
const canInvite = (role: Me["role"]) => role === "OWNER" || role === "ADMIN";

export default function Workspace({ me, onLoggedOut }: { me: Me; onLoggedOut: () => void }) {
  const [documents, setDocuments] = useState<Document[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [uploading, setUploading] = useState(false);
  const [inviteToken, setInviteToken] = useState<string | null>(null);

  useEffect(() => {
    listDocuments().then(setDocuments).catch((e) => setError(e.message));
  }, []);

  async function onFileChosen(event: ChangeEvent<HTMLInputElement>) {
    const file = event.target.files?.[0];
    if (!file) return;
    event.target.value = "";

    setError(null);
    setUploading(true);
    try {
      const uploaded = await uploadDocument(file);
      setDocuments((current) => [uploaded, ...current]);
    } catch (e) {
      setError(e instanceof Error ? e.message : "업로드 실패");
    } finally {
      setUploading(false);
    }
  }

  async function onInvite() {
    setError(null);
    const email = prompt("초대할 이메일");
    if (!email) return;
    try {
      setInviteToken(await invite(email, "MEMBER"));
    } catch (e) {
      setError(e instanceof Error ? e.message : "초대 실패");
    }
  }

  return (
    <main className="workspace">
      <header>
        <div>
          <span className="brand">Briefly</span>
          <span className="who">{me.email} · {me.role}</span>
        </div>
        <div className="actions">
          {canInvite(me.role) && <button onClick={onInvite}>팀원 초대</button>}
          <button onClick={() => logout().then(onLoggedOut)}>로그아웃</button>
        </div>
      </header>

      {inviteToken && (
        <p className="notice">
          초대 토큰 (메일 발송이 없으니 직접 전달하세요): <code>{inviteToken}</code>
        </p>
      )}

      {canUpload(me.role) && (
        <label className="upload">
          <input type="file" onChange={onFileChosen} disabled={uploading} />
          {uploading ? "업로드 중…" : "문서 업로드 (최대 20MB)"}
        </label>
      )}

      {error && <p className="error">{error}</p>}

      {documents.length === 0 ? (
        <p className="empty">아직 업로드한 문서가 없습니다.</p>
      ) : (
        <ul className="documents">
          {documents.map((document) => (
            <li key={document.id}>
              <span className="filename">{document.filename}</span>
              <span className="meta">
                {(document.sizeBytes / 1024).toFixed(1)} KB
                <span className={`status ${document.status.toLowerCase()}`}>{document.status}</span>
              </span>
            </li>
          ))}
        </ul>
      )}
    </main>
  );
}
