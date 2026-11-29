import type { SVGProps } from 'react'

const glyphs = {
  search: <><circle cx="11" cy="11" r="7" /><path d="m20 20-3.5-3.5" /></>,
  plus: <path d="M12 5v14M5 12h14" />,
  pencil: <><path d="M11 4H4v16h16v-7" /><path d="m18.5 2.5 3 3L12 15l-4 1 1-4 9.5-9.5Z" /></>,
  trash: <path d="M4 7h16l-2 12H6L4 7ZM9 7V4h6v3" />,
  chev: <polyline points="9 6 15 12 9 18" />,
  chevL: <polyline points="15 6 9 12 15 18" />,
  filter: <path d="M3 5h18l-7 9v5l-4-2v-3L3 5Z" />,
  download: <path d="M12 4v12m0 0 4-4m-4 4-4-4M4 20h16" />,
  upload: <path d="M12 20V8m0 0 4 4m-4-4-4 4M4 4h16" />,
  map: <><path d="M9 4 3 6v14l6-2 6-2 6-2V4l-6 2-6-2Z" /><path d="M9 4v14M15 6v14" /></>,
  list: <path d="M3 6h18M3 12h18M3 18h18" />,
  pin: <path d="M12 2a8 8 0 0 0-8 8c0 5.4 7.05 11.4 7.35 11.65a1 1 0 0 0 1.3 0C12.95 21.4 20 15.4 20 10a8 8 0 0 0-8-8Zm0 11a3 3 0 1 1 0-6 3 3 0 0 1 0 6Z" />,
  history: <><path d="M3 12a9 9 0 1 0 3-6.7" /><path d="M3 4v5h5" /><path d="M12 7v5l3 2" /></>,
  more: <><circle cx="5" cy="12" r="1.6" /><circle cx="12" cy="12" r="1.6" /><circle cx="19" cy="12" r="1.6" /></>,
  link: <><path d="M10 14a5 5 0 0 1 0-7l3-3a5 5 0 0 1 7 7l-1.5 1.5" /><path d="M14 10a5 5 0 0 1 0 7l-3 3a5 5 0 0 1-7-7l1.5-1.5" /></>,
  warn: <><circle cx="12" cy="12" r="9" /><path d="M12 8v4M12 16h.01" /></>,
  info: <><circle cx="12" cy="12" r="9" /><path d="M12 16v-5M12 8h.01" /></>,
  check: <path d="M20 6 9 17l-5-5" />,
  x: <path d="M6 6l12 12M18 6 6 18" />,
  station: <><path d="M4 3h16v14H4z" /><path d="M4 11h16M9 17v3M15 17v3" /></>,
  road: <path d="M6 3v18M18 3v18M12 4v3M12 11v3M12 18v3" />,
  airport: <><path d="M2 12 22 5l-3 8 3 8L2 12Z" /><path d="M5 12h17" /></>,
  mall: <><path d="M3 9h18l-1 12H4L3 9Z" /><path d="M8 9V5a4 4 0 0 1 8 0v4" /></>,
  bus: <><rect x="4" y="4" width="16" height="14" rx="2" /><path d="M4 11h16M7 21v-3M17 21v-3" /><circle cx="8" cy="15" r="1" /><circle cx="16" cy="15" r="1" /></>,
  frame: <><rect x="3" y="5" width="18" height="14" rx="1" /><path d="M3 9h18" /></>,
  dash: <><rect x="3" y="3" width="8" height="8" rx="1" /><rect x="13" y="3" width="8" height="8" rx="1" /><rect x="3" y="13" width="8" height="8" rx="1" /><rect x="13" y="13" width="8" height="8" rx="1" /></>,
  cog: <><circle cx="12" cy="12" r="3" /><path d="M19 12a7 7 0 0 0-.1-1.2l2.1-1.6-2-3.4-2.4 1a7 7 0 0 0-2-1.2L14 3h-4l-.6 2.6c-.7.3-1.4.7-2 1.2l-2.4-1-2 3.4 2.4 1.6A7 7 0 0 0 5 12c0 .4 0 .8.1 1.2l-2.1 1.6 2 3.4 2.4-1c.6.5 1.3.9 2 1.2l.6 2.6h4l.6-2.6c.7-.3 1.4-.7 2-1.2l2.4 1 2-3.4-2.4-1.6c.1-.4.1-.8.1-1.2Z" /></>,
  report: <><path d="M4 4h16v16H4z" /><path d="M8 16v-4M12 16V8M16 16v-6" /></>,
  school: <><path d="M3 10 12 5l9 5-9 5-9-5Z" /><path d="M7 12v5c0 1.5 2.2 3 5 3s5-1.5 5-3v-5" /><path d="M21 10v6" /></>,
  globe: <><circle cx="12" cy="12" r="9" /><path d="M3 12h18M12 3a14 14 0 0 1 0 18 14 14 0 0 1 0-18Z" /></>,
}

type IconName = keyof typeof glyphs
type IconProps = SVGProps<SVGSVGElement> & { name: IconName }

const heavierStrokes: readonly IconName[] = ['plus', 'chev', 'chevL', 'check', 'x']

export function Icon({ name, ...props }: IconProps) {
  const filled = name === 'pin' || name === 'more'
  return (
    <svg
      viewBox="0 0 24 24"
      fill={filled ? 'currentColor' : 'none'}
      stroke={filled ? undefined : 'currentColor'}
      strokeWidth={heavierStrokes.includes(name) ? 2 : 1.8}
      strokeLinecap="round"
      strokeLinejoin="round"
      aria-hidden="true"
      focusable="false"
      {...props}
    >
      {glyphs[name]}
    </svg>
  )
}
