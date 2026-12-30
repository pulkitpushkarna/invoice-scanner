import { useEffect, useRef } from 'react'
import {
  rowPaginationFeature,
  rowSortingFeature,
  createSortedRowModel,
  sortFn_text,
  tableFeatures,
} from '@tanstack/react-table'
import type { ReactTable, RowData } from '@tanstack/react-table'
import type { InputHTMLAttributes, ReactNode } from 'react'

import type { InvoiceStatus } from './api'
import { AlertIcon, CheckIcon, FailedIcon, LogoIcon } from './icons'

export const features = tableFeatures({
  rowPaginationFeature,
  rowSortingFeature,
  sortedRowModel: createSortedRowModel(),
  sortFns: { text: sortFn_text },
})

/** Columns with long text; the others stay on one line. */
const WRAPPED = ['party', 'description', 'period']

/** Columns whose id is listed in `numeric` are right-aligned. */
export function DataTable<T extends RowData>({
  table,
  label,
  empty,
  numeric = [],
}: {
  table: ReactTable<typeof features, T>
  label: string
  empty: ReactNode
  numeric?: string[]
}) {
  const rows = table.getRowModel().rows
  return (
    <section className="panel table-panel">
      <h2>{label}</h2>
      {rows.length === 0 ? (
        <div className="empty">{empty}</div>
      ) : (
        <div className="table-scroll">
          <table aria-label={label}>
            <thead>
              {table.getHeaderGroups().map((group) => (
                <tr key={group.id}>
                  {group.headers.map((header) => {
                    const sorted = header.column.getIsSorted()
                    return (
                      <th
                        key={header.id}
                        scope="col"
                        className={numeric.includes(header.column.id) ? 'num' : undefined}
                        aria-sort={sorted ? (sorted === 'asc' ? 'ascending' : 'descending') : undefined}
                      >
                        {header.column.getCanSort() ? (
                          <button type="button" className="sort" onClick={header.column.getToggleSortingHandler()}>
                            <table.FlexRender header={header} />
                            <span aria-hidden="true">{sorted === 'asc' ? '↑' : sorted === 'desc' ? '↓' : ''}</span>
                          </button>
                        ) : (
                          <table.FlexRender header={header} />
                        )}
                      </th>
                    )
                  })}
                </tr>
              ))}
            </thead>
            <tbody>
              {rows.map((row) => (
                <tr key={row.id}>
                  {row.getAllCells().map((cell) => (
                    <td
                      key={cell.id}
                      className={
                        numeric.includes(cell.column.id) ? 'num' : WRAPPED.includes(cell.column.id) ? 'wrap' : undefined
                      }
                    >
                      <table.FlexRender cell={cell} />
                    </td>
                  ))}
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </section>
  )
}

export function Pager({ page, pages, onPage }: { page: number; pages: number; onPage: (page: number) => void }) {
  if (pages <= 1) return null
  return (
    <div className="pager">
      <button type="button" onClick={() => onPage(page - 1)} disabled={page <= 1}>
        Previous
      </button>
      <span>
        Page {page} of {pages}
      </span>
      <button type="button" onClick={() => onPage(page + 1)} disabled={page >= pages}>
        Next
      </button>
    </div>
  )
}

export function Fact({ label, value }: { label: string; value: string | null }) {
  return (
    <div>
      <dt>{label}</dt>
      <dd>{value ?? 'Not found'}</dd>
    </div>
  )
}

export function Brand() {
  return (
    <div className="brand">
      <span className="logo">
        <LogoIcon />
      </span>
      <div>
        <strong>Invoice Scanner</strong>
        <small>Read and checked</small>
      </div>
    </div>
  )
}

interface PageHeaderProps {
  eyebrow: string
  title: string
  intro: string
  /** Shown on the right. */
  children?: ReactNode
}

export function PageHeader({ eyebrow, title, intro, children }: PageHeaderProps) {
  return (
    <header className="page-header">
      <div>
        <span className="eyebrow">{eyebrow}</span>
        <h1>{title}</h1>
        <p>{intro}</p>
      </div>
      {children && <div className="page-actions">{children}</div>}
    </header>
  )
}

interface ConfirmDeleteProps {
  title: string
  children: ReactNode
  action: string
  pending: boolean
  error: Error | null
  onConfirm: () => void
  onClose: () => void
}

export function ConfirmDelete({ title, children, action, pending, error, onConfirm, onClose }: ConfirmDeleteProps) {
  const dialog = useRef<HTMLDialogElement>(null)
  useEffect(() => dialog.current?.showModal(), [])
  return (
    <dialog ref={dialog} onClose={onClose} aria-labelledby="delete-title">
      <h2 id="delete-title">{title}</h2>
      <p>{children}</p>
      {error && <Notice kind="error">{errorText(error)}</Notice>}
      <div className="actions">
        <button type="button" onClick={() => dialog.current?.close()}>
          Cancel
        </button>
        <button type="button" className="danger solid" onClick={onConfirm} disabled={pending}>
          {action}
        </button>
      </div>
    </dialog>
  )
}

export function Field({
  label,
  icon,
  hint,
  ...input
}: { label: string; icon: ReactNode; hint?: string } & InputHTMLAttributes<HTMLInputElement>) {
  return (
    <label className="field">
      <span>{label}</span>
      <span className="control">
        {icon}
        <input required {...input} />
      </span>
      {hint && <small>{hint}</small>}
    </label>
  )
}

export function Notice({ kind, children }: { kind: 'error' | 'ok' | 'review'; children: ReactNode }) {
  return (
    <div className={`notice ${kind}`} role={kind === 'error' ? 'alert' : 'status'}>
      {kind === 'ok' ? <CheckIcon /> : <AlertIcon />}
      <div>{children}</div>
    </div>
  )
}

export const STATUS_LABELS: Record<InvoiceStatus, string> = {
  COMPLETED: 'Completed',
  NEEDS_REVIEW: 'Needs review',
  FAILED: 'Failed',
}

/** Also used by the counts above the list. */
export const STATUS_ICONS = { COMPLETED: CheckIcon, NEEDS_REVIEW: AlertIcon, FAILED: FailedIcon }

export function Status({ value }: { value: InvoiceStatus }) {
  const Icon = STATUS_ICONS[value]
  return (
    <span className={`status ${value.toLowerCase()}`}>
      <Icon />
      {STATUS_LABELS[value]}
    </span>
  )
}

export const errorText = (error: unknown) => (error instanceof Error ? error.message : 'Something went wrong.')

export const formatDate = (value: string) => new Date(value).toLocaleDateString('en-IN', { dateStyle: 'medium' })

export function formatMoney(value: number | null | undefined, currency?: string | null) {
  if (value == null) return '–'
  try {
    return value.toLocaleString('en-IN', currency ? { style: 'currency', currency } : { minimumFractionDigits: 2 })
  } catch {
    // The model may read a currency that is not an ISO code.
    return `${value.toLocaleString('en-IN', { minimumFractionDigits: 2 })} ${currency}`
  }
}
