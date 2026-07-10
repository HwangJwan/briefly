import { useEffect, useRef, useState, type DragEvent } from "react";
import { invite, logout, type Me } from "./api/auth";
import { listDocuments, uploadDocument, type Document } from "./api/documents";
import { Logo, LogoMark } from "./components/Logo";
import { formatDate, formatSize, INVITABLE_ROLES, ROLE_LABEL, STATUS_LABEL } from "./format";

const canUpload = (role: Me["role"]) => role !== "GUEST";
const canInvite = (role: Me["role"]) => role === "OWNER" || role === "ADMIN";

export default function Workspace({ me, onLoggedOut }: { me: Me; onLoggedOut: () => void }) {
  const [documents, setDocuments] = useState<Document[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [uploading, setUploading] = useState(false);
  const [dragging, setDragging] = useState(false);
  const [invitePanelOpen, setInvitePanelOpen] = useState(false);

  useEffect(() => {
    listDocuments()
      .then(setDocuments)
      .catch((e: Error) => setError(e.message));
  }, []);

  async function upload(file: File | undefined) {
    if (!file || uploading) return;
    setError(null);
    setUploading(true);
    try {
      const uploaded = await uploadDocument(file);
      setDocuments((current) => [uploaded, ...current]);
    } catch (e) {
      setError(e instanceof Error ? e.message : "업로드에 실패했습니다.");
    } finally {
      setUploading(false);
    }
  }

  function onDrop(event: DragEvent<HTMLLabelElement>) {
    event.preventDefault();
    setDragging(false);
    void upload(event.dataTransfer.files[0]);
  }

  return (
    <>
      <header className="topbar">
        <div className="topbar-inner">
          <Logo size={26} />
          <div className="actions">
            <span className="identity">
              {me.email}
              <span className="badge">{ROLE_LABEL[me.role]}</span>
            </span>
            {canInvite(me.role) && (
              <button className="btn ghost" onClick={() => setInvitePanelOpen((open) => !open)}>
                팀원 초대
              </button>
            )}
            <button className="btn ghost" onClick={() => void logout().then(onLoggedOut)}>
              로그아웃
            </button>
          </div>
        </div>
      </header>

      <section className="hero">
        <div className="hero-inner">
          <h1>
            문서 <span className="count">{documents.length}건</span>
          </h1>
          <p>팀이 올린 문서를 한곳에서 봅니다.</p>
        </div>
      </section>

      <main className="page">
        {invitePanelOpen && <InvitePanel onError={setError} />}

        {canUpload(me.role) && (
          <label
            className={`dropzone${dragging ? " over" : ""}${uploading ? " busy" : ""}`}
            onDragOver={(e) => {
              e.preventDefault();
              setDragging(true);
            }}
            onDragLeave={() => setDragging(false)}
            onDrop={onDrop}
          >
            <input type="file" disabled={uploading} onChange={(e) => void upload(e.target.files?.[0])} />
            <span className="mark">
              <LogoMark size={28} />
            </span>
            <strong>{uploading ? "업로드 중…" : "문서를 끌어다 놓거나 클릭해 선택하세요"}</strong>
            <span>PDF · DOCX · TXT · 최대 20MB</span>
          </label>
        )}

        {error && <p className="alert">{error}</p>}

        {documents.length === 0 ? (
          <div className="empty">
            <span className="mark">
              <LogoMark size={40} />
            </span>
            <p>아직 업로드한 문서가 없습니다.</p>
          </div>
        ) : (
          <ul className="documents">
            {documents.map((document) => (
              <li key={document.id}>
                <span className="file-icon">
                  <LogoMark size={18} />
                </span>
                <span className="file-main">
                  <span className="filename">{document.filename}</span>
                  <span className="file-meta">
                    {formatSize(document.sizeBytes)} · {formatDate(document.createdAt)}
                  </span>
                </span>
                <span className={`status ${document.status.toLowerCase()}`}>
                  {STATUS_LABEL[document.status]}
                </span>
              </li>
            ))}
          </ul>
        )}
      </main>
    </>
  );
}

function InvitePanel({ onError }: { onError: (message: string | null) => void }) {
  const [email, setEmail] = useState("");
  const [role, setRole] = useState<Me["role"]>("MEMBER");
  const [token, setToken] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const emailInput = useRef<HTMLInputElement>(null);

  async function send() {
    if (!emailInput.current?.reportValidity()) return;
    onError(null);
    setBusy(true);
    try {
      setToken(await invite(email, role));
      setEmail("");
    } catch (e) {
      onError(e instanceof Error ? e.message : "초대에 실패했습니다.");
    } finally {
      setBusy(false);
    }
  }

  return (
    <>
      <div className="invite">
        <label className="field">
          <span>초대할 이메일</span>
          <input
            ref={emailInput}
            type="email"
            required
            value={email}
            placeholder="teammate@company.com"
            onChange={(e) => setEmail(e.target.value)}
          />
        </label>
        <label className="field">
          <span>역할</span>
          <select value={role} onChange={(e) => setRole(e.target.value as Me["role"])}>
            {INVITABLE_ROLES.map((option) => (
              <option key={option.value} value={option.value}>
                {option.label}
              </option>
            ))}
          </select>
        </label>
        <button className="btn" disabled={busy} onClick={() => void send()}>
          {busy ? "발급 중…" : "초대 토큰 발급"}
        </button>
      </div>

      {token && (
        <div className="token">
          <div className="token-body">
            <span className="token-hint">메일 발송이 없습니다. 아래 토큰을 직접 전달하세요.</span>
            <code>{token}</code>
          </div>
          <button className="btn ghost" onClick={() => void navigator.clipboard.writeText(token)}>
            복사
          </button>
        </div>
      )}
    </>
  );
}
