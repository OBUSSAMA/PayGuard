// PayGuard brand mark: a shield with a padlock (payments + protection).
export function LogoMark({ size = 32 }) {
  return (
    <svg width={size} height={size} viewBox="0 0 64 64" aria-hidden="true">
      <defs>
        <linearGradient id="pgLogo" x1="0" y1="0" x2="1" y2="1">
          <stop offset="0" stopColor="#6366f1" />
          <stop offset="1" stopColor="#14b8a6" />
        </linearGradient>
      </defs>
      <path d="M32 4 56 13v18c0 15-10 26-24 30C18 57 8 46 8 31V13z" fill="url(#pgLogo)" />
      <rect x="22" y="29" width="20" height="14" rx="3" fill="#fff" />
      <path d="M26 29v-4a6 6 0 0 1 12 0v4" fill="none" stroke="#fff" strokeWidth="3.5" strokeLinecap="round" />
      <circle cx="32" cy="36" r="2.4" fill="#4f46e5" />
    </svg>
  );
}

export function Wordmark({ size = 22, light = false }) {
  return (
    <span className="wordmark" style={{ fontSize: size, color: light ? "#fff" : undefined }}>
      <LogoMark size={size + 8} />
      <span>Pay<b>Guard</b></span>
    </span>
  );
}
