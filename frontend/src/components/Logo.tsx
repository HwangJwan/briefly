/** 줄어드는 선 — 긴 문서가 짧은 핵심으로 압축된다. */
export function LogoMark({ size = 24 }: { size?: number }) {
  return (
    <svg width={size} height={size} viewBox="0 0 24 24" aria-hidden="true" focusable="false">
      <rect x="2" y="4" width="20" height="2.8" rx="1.4" fill="currentColor" />
      <rect x="2" y="10.6" width="13" height="2.8" rx="1.4" fill="currentColor" opacity="0.7" />
      <rect x="2" y="17.2" width="7" height="2.8" rx="1.4" fill="currentColor" opacity="0.45" />
    </svg>
  );
}

export function Logo({ size = 20 }: { size?: number }) {
  return (
    <span className="logo">
      <LogoMark size={size} />
      <span className="logo-word">Briefly</span>
    </span>
  );
}
