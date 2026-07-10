import type { Me } from "./api/auth";

export function formatSize(bytes: number): string {
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(0)} KB`;
  return `${(bytes / 1024 / 1024).toFixed(1)} MB`;
}

export function formatDate(iso: string): string {
  return new Date(iso).toLocaleDateString("ko-KR", { month: "long", day: "numeric" });
}

export const STATUS_LABEL = {
  PENDING: "업로드 중",
  UPLOADED: "완료",
  FAILED: "실패",
} as const;

/** 화면에는 한글 라벨을 쓴다. API가 주고받는 값은 그대로 enum 이다. */
export const ROLE_LABEL: Record<Me["role"], string> = {
  OWNER: "소유자",
  ADMIN: "관리자",
  MEMBER: "멤버",
  GUEST: "게스트",
};

/** 초대 가능한 역할. 소유자는 팀 생성자뿐이라 초대할 수 없다. */
export const INVITABLE_ROLES: { value: Exclude<Me["role"], "OWNER">; label: string }[] = [
  { value: "MEMBER", label: "멤버 · 문서를 올리고 볼 수 있어요" },
  { value: "ADMIN", label: "관리자 · 팀원을 초대할 수 있어요" },
  { value: "GUEST", label: "게스트 · 문서를 보기만 할 수 있어요" },
];
