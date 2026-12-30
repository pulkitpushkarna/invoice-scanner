import type { ReactNode } from 'react'

const icon = (children: ReactNode) => () => (
  <svg
    className="icon"
    viewBox="0 0 24 24"
    fill="none"
    stroke="currentColor"
    strokeWidth="1.8"
    strokeLinecap="round"
    strokeLinejoin="round"
    aria-hidden="true"
  >
    {children}
  </svg>
)

export const LogoIcon = icon(
  <>
    <path d="M7 4h10v16l-2.5-1.6L12 20l-2.5-1.6L7 20z" />
    <path d="M10 9h4M10 13h4" />
  </>,
)
export const UploadIcon = icon(<path d="M12 16V4m0 0L8 8m4-4 4 4M5 15v5h14v-5" />)
export const FileIcon = icon(<path d="M6 2h8l4 4v16H6zM14 2v5h4M9 12h6M9 16h6" />)
export const BankIcon = icon(
  <path d="M3 9.5 12 4l9 5.5M4 9.5h16M6 9.5V17M10 9.5V17M14 9.5V17M18 9.5V17M4 17h16M3 20h18" />,
)
export const UserIcon = icon(
  <>
    <circle cx="12" cy="8" r="4" />
    <path d="M4.5 21a7.5 7.5 0 0 1 15 0" />
  </>,
)
export const UsersIcon = icon(
  <>
    <circle cx="9" cy="8" r="4" />
    <path d="M2 21a7 7 0 0 1 14 0M16 4.3a4 4 0 0 1 0 7.4M18.5 15a7 7 0 0 1 3.5 6" />
  </>,
)
export const CompanyIcon = icon(<path d="M5 21V4h9v17M14 9h5v12M3 21h18M8 8h3M8 12h3M8 16h3" />)
export const MailIcon = icon(
  <>
    <rect x="3" y="5" width="18" height="14" rx="2" />
    <path d="m3.5 7 8.5 6 8.5-6" />
  </>,
)
export const LockIcon = icon(
  <>
    <rect x="4" y="10" width="16" height="11" rx="2" />
    <path d="M8 10V7a4 4 0 0 1 8 0v3" />
  </>,
)
export const CheckIcon = icon(
  <>
    <circle cx="12" cy="12" r="9" />
    <path d="m8.5 12.3 2.4 2.4 4.6-5" />
  </>,
)
export const AlertIcon = icon(
  <>
    <circle cx="12" cy="12" r="9" />
    <path d="M12 8v5M12 16h.01" />
  </>,
)
export const FailedIcon = icon(
  <>
    <circle cx="12" cy="12" r="9" />
    <path d="m9 9 6 6M15 9l-6 6" />
  </>,
)
export const MenuIcon = icon(<path d="M4 7h16M4 12h16M4 17h16" />)
export const CloseIcon = icon(<path d="m6 6 12 12M18 6 6 18" />)
export const DownIcon = icon(<path d="m7 10 5 5 5-5" />)
export const LeftIcon = icon(<path d="m14 7-5 5 5 5" />)
export const RightIcon = icon(<path d="m10 7 5 5-5 5" />)
