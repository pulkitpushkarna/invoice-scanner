import type { ReactNode } from 'react'

import { CheckIcon, UploadIcon, UsersIcon } from '../icons'
import { Brand } from '../ui'

const HIGHLIGHTS = [
  { Icon: UploadIcon, title: 'Photos, scans and PDFs', text: 'Upload what you have, handwritten invoices included.' },
  {
    Icon: CheckIcon,
    title: 'Checked for you',
    text: 'Missing details, totals that don’t add up and possible duplicates are flagged.',
  },
  { Icon: UsersIcon, title: 'Shared with your team', text: 'Everyone you add sees all of the company’s invoices.' },
]

interface Props {
  title: string
  eyebrow?: string
  intro?: string
  footer?: ReactNode
  children: ReactNode
}

/** The frame around sign-in, registration and their errors. */
export function EntryLayout({ title, eyebrow, intro, footer, children }: Props) {
  return (
    <div className="entry">
      <aside className="entry-aside">
        <Brand />
        <div>
          <span className="eyebrow">Invoices without the typing</span>
          <h2>Every invoice, read and checked.</h2>
          <p>Upload an invoice and Invoice Scanner does the first pass. You review the exceptions.</p>
          <ul>
            {HIGHLIGHTS.map(({ Icon, title, text }) => (
              <li key={title}>
                <span className="highlight-icon">
                  <Icon />
                </span>
                <div>
                  <strong>{title}</strong>
                  <p>{text}</p>
                </div>
              </li>
            ))}
          </ul>
        </div>
      </aside>
      <main>
        <Brand />
        <section className="entry-card">
          <header>
            {eyebrow && <span className="eyebrow">{eyebrow}</span>}
            <h1>{title}</h1>
            {intro && <p>{intro}</p>}
          </header>
          {children}
          {footer && <footer>{footer}</footer>}
        </section>
      </main>
    </div>
  )
}
