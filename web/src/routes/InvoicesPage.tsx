import { useQuery } from '@tanstack/react-query'
import { Link, getRouteApi } from '@tanstack/react-router'
import { createColumnHelper, useTable } from '@tanstack/react-table'
import { useEffect, useMemo, useState } from 'react'

import { INVOICE_STATUSES, PAGE_SIZE, countQuery, invoicesQuery } from '../api'
import type { Invoice, InvoiceStatus } from '../api'
import { FileIcon } from '../icons'
import { DeleteInvoice, useIsAdmin } from './DeleteInvoice'
import { InvoiceTally } from './InvoiceTally'
import { UploadPanel } from './UploadPanel'
import {
  DataTable,
  Notice,
  PageHeader,
  Pager,
  STATUS_ICONS,
  STATUS_LABELS,
  Status,
  errorText,
  features,
  formatDate,
  formatMoney,
} from '../ui'

const route = getRouteApi('/app/invoices')
const helper = createColumnHelper<typeof features, Invoice>()
const noInvoices: Invoice[] = []

// The server sorts and pages, newest first.
const columns = helper.columns([
  helper.accessor((invoice) => invoice.data?.invoiceNumber, {
    id: 'number',
    header: 'Invoice no.',
    cell: ({ row, getValue }) => (
      <Link to="/invoices/$id" params={{ id: row.original.id }}>
        {getValue() ?? row.original.fileName ?? 'No number'}
      </Link>
    ),
  }),
  helper.accessor((invoice) => invoice.data?.invoiceDate ?? invoice.data?.invoiceDateText, {
    id: 'date',
    header: 'Date',
    cell: ({ row, getValue }) =>
      row.original.data?.invoiceDate ? formatDate(row.original.data.invoiceDate) : (getValue() ?? '–'),
  }),
  helper.accessor((invoice) => invoice.data?.customerName, {
    id: 'party',
    header: 'Party',
    cell: ({ getValue }) => getValue() ?? '–',
  }),
  helper.accessor((invoice) => invoice.data?.total, {
    id: 'total',
    header: 'Total',
    cell: ({ row, getValue }) => formatMoney(getValue(), row.original.data?.currency),
  }),
  helper.accessor('status', { header: 'Status', cell: ({ getValue }) => <Status value={getValue()} /> }),
  helper.accessor('uploadedBy', { header: 'Uploaded by', cell: ({ getValue }) => getValue() ?? '–' }),
  helper.accessor('createdAt', { header: 'Uploaded', cell: ({ getValue }) => formatDate(getValue()) }),
])

export function InvoicesPage() {
  const { page = 1, status } = route.useSearch()
  const navigate = route.useNavigate()
  const invoices = useQuery(invoicesQuery(page, status))
  const isAdmin = useIsAdmin()
  const [deleting, setDeleting] = useState<Invoice | null>(null)
  const [exporting, setExporting] = useState(false)
  const shownColumns = useMemo(
    () =>
      isAdmin
        ? helper.columns([
            ...columns,
            helper.display({
              id: 'actions',
              header: () => <span className="visually-hidden">Actions</span>,
              cell: ({ row }) => (
                <button type="button" className="danger" onClick={() => setDeleting(row.original)}>
                  Delete
                  <span className="visually-hidden"> {row.original.data?.invoiceNumber ?? row.original.fileName}</span>
                </button>
              ),
            }),
          ])
        : columns,
    [isAdmin],
  )
  // The page is gone when its last invoice was deleted.
  const lastPage = invoices.isPlaceholderData ? undefined : invoices.data?.page.totalPages
  useEffect(() => {
    if (lastPage !== undefined && page > Math.max(lastPage, 1)) {
      void navigate({ search: (old) => ({ ...old, page: lastPage > 1 ? lastPage : undefined }), replace: true })
    }
  }, [lastPage, page, navigate])
  const table = useTable({
    features,
    columns: shownColumns,
    data: invoices.data?.content ?? noInvoices,
    rowCount: invoices.data?.page.totalElements,
    getRowId: (invoice) => invoice.id,
    state: { pagination: { pageIndex: page - 1, pageSize: PAGE_SIZE } },
    onPaginationChange: (updater) => {
      const next = typeof updater === 'function' ? updater({ pageIndex: page - 1, pageSize: PAGE_SIZE }) : updater
      void navigate({ search: (old) => ({ ...old, page: next.pageIndex + 1 }) })
    },
    manualPagination: true,
    enableSorting: false,
  })
  return (
    <div className="content">
      <PageHeader
        eyebrow="Invoice scanning"
        title="Invoices"
        intro="Upload an invoice, then check the details that were read."
      >
        {isAdmin && (
          <button type="button" onClick={() => setExporting(true)}>
            Export to Tally
          </button>
        )}
      </PageHeader>
      <nav className="metrics" aria-label="Filter by status">
        <Count label="All invoices" />
        {INVOICE_STATUSES.map((value) => (
          <Count key={value} label={STATUS_LABELS[value]} status={value} />
        ))}
      </nav>
      <UploadPanel />
      {invoices.isError && <Notice kind="error">{errorText(invoices.error)}</Notice>}
      {invoices.isPending && <div className="panel empty">Loading invoices…</div>}
      {invoices.data && (
        <>
          <DataTable
            table={table}
            label="Uploaded invoices"
            numeric={['total', 'actions']}
            empty={status ? 'No invoices with this status.' : 'No invoices yet. Upload the first one above.'}
          />
          <Pager page={page} pages={table.getPageCount()} onPage={(next) => table.setPageIndex(next - 1)} />
        </>
      )}
      {exporting && <InvoiceTally onClose={() => setExporting(false)} />}
      {deleting && (
        <DeleteInvoice invoice={deleting} onClose={() => setDeleting(null)} onDeleted={() => setDeleting(null)} />
      )}
    </div>
  )
}

/** Shows how many invoices have a status, and filters the list by it. */
function Count({ label, status }: { label: string; status?: InvoiceStatus }) {
  const total = useQuery(countQuery(status)).data
  const Icon = status ? STATUS_ICONS[status] : FileIcon
  return (
    <Link
      to="/invoices"
      search={{ status }}
      activeOptions={{ explicitUndefined: true }}
      className={`metric ${status?.toLowerCase() ?? 'all'}`}
    >
      <span>{label}</span>
      <Icon />
      <b>{total ?? '–'}</b>
    </Link>
  )
}
