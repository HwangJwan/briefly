import { apiFetch, apiJson, jsonBody, toError } from "./client";

export type Document = {
  id: number;
  filename: string;
  contentType: string;
  sizeBytes: number;
  status: "PENDING" | "UPLOADED" | "FAILED";
  createdAt: string;
};

export function listDocuments(): Promise<Document[]> {
  return apiJson<Document[]>("/api/documents");
}

/**
 * 3단계: presigned URL 발급 → 브라우저가 MinIO/S3에 직접 PUT → 서버가 확정.
 * PUT은 우리 서버를 거치지 않으므로 `apiFetch`가 아니라 생 `fetch`를 쓴다
 * (Authorization 헤더를 붙이면 서명이 깨진다).
 */
export async function uploadDocument(file: File): Promise<Document> {
  const { documentId, uploadUrl } = await apiJson<{ documentId: number; uploadUrl: string }>(
    "/api/documents",
    jsonBody({
      filename: file.name,
      contentType: file.type || "application/octet-stream",
      sizeBytes: file.size,
    }),
  );

  const stored = await fetch(uploadUrl, {
    method: "PUT",
    body: file,
    headers: { "Content-Type": file.type || "application/octet-stream" },
  });
  if (!stored.ok) throw new Error(`스토리지 업로드 실패 (${stored.status})`);

  const confirmed = await apiFetch(`/api/documents/${documentId}/complete`, { method: "POST" });
  if (!confirmed.ok) throw await toError(confirmed);
  return confirmed.json();
}
