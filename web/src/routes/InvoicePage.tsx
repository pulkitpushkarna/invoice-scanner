import { useSuspenseQuery } from '@tanstack/react-query'
import { Link, getRouteApi } from '@tanstack/react-router'
import { createColumnHelper, useTable } from '@tanstack/react-table'

import { useState } from 'react'

import { invoiceQuery } from '../api'
import type { LineItem } from '../api'
import { DeleteInvoice, useIsAdmin } from './DeleteInvoice'
import { DataTable, Fact, Notice, PageHeader, Status, features, formatDate, formatMoney } from '../ui'

const route = getRouteApi('/app/invoices/$id')
const helper = createColumnHelper<typeof features, LineItem>()
const noItems: LineItem[] = []

const columns = helper.columns([
  helper.accessor('description', { header: 'Item', cell: ({ getValue }) => getValue() ?? '–' }),
  helper.accessor('quantity', {
    header: 'Quantity',
    cell: ({ getValue }) => getValue()?.toLocaleString('en-IN') ?? '–',
  }),
  helper.accessor('unitPrice', { header: 'Rate', cell: ({ getValue }) => formatMoney(getValue()) }),
  helper.accessor('taxableAmount', { header: 'Taxable amount', cell: ({ getValue }) => formatMoney(getValue()) }),
])

export function InvoicePage() {
  const invoice = useSuspenseQuery(invoiceQuery(route.useParams().id)).data
  const data = invoice.data
  const navigate = route.useNavigate()
  const isAdmin = useIsAdmin()
  const [deleting, setDeleting] = useState(false)
  const table = useTable({
    features,
    columns,
    data: data?.lineItems ?? noItems,
    enableSorting: false,
    manualPagination: true,
  })
  return (
    <div className="content">
      <PageHeader
        eyebrow="Invoice details"
        title={data?.invoiceNumber ? `Invoice ${data.invoiceNumber}` : (invoice.fileName ?? 'Invoice')}
        intro={`${invoice.fileName ?? 'File'}, uploaded ${invoice.uploadedBy ? `by ${invoice.uploadedBy} ` : ''}on ${formatDate(invoice.createdAt)}`}
      >
        <Status value={invoice.status} />
        <Link to="/invoices" className="button">
          All invoices
        </Link>
        {isAdmin && (
          <button type="button" className="danger" onClick={() => setDeleting(true)}>
            Delete
          </button>
        )}
      </PageHeader>
      {invoice.error && <Notice kind="error">{invoice.error}</Notice>}
      {invoice.reviewReasons.length > 0 && (
        <Notice kind="review">
          Check these against the original:
          <ul>
            {invoice.reviewReasons.map((reason) => (
              <li key={reason}>{plainWords(reason)}</li>
            ))}
          </ul>
        </Notice>
      )}
      {data && (
        <div className="detail">
          <section className="panel">
            <h2>What was read</h2>
            <dl className="facts">
              <Fact label="Date" value={data.invoiceDate ? formatDate(data.invoiceDate) : data.invoiceDateText} />
              <Fact label="Party" value={data.customerName} />
              <Fact label="Party GSTIN" value={data.customerGstin} />
              <Fact label="Party address" value={data.customerAddress} />
              <Fact label="Seller" value={data.vendorName} />
              <Fact label="Seller GSTIN" value={data.vendorGstin} />
            </dl>
          </section>
          <section className="panel">
            <h2>Totals</h2>
            <dl className="totals">
              <Fact label="Taxable amount" value={formatMoney(data.subtotal, data.currency)} />
              <Fact label="Tax" value={formatMoney(data.tax, data.currency)} />
              {data.roundOff != null && <Fact label="Round-off" value={formatMoney(data.roundOff, data.currency)} />}
              <Fact label="Total" value={formatMoney(data.total, data.currency)} />
            </dl>
          </section>
          <DataTable
            table={table}
            label="Items"
            numeric={['quantity', 'unitPrice', 'taxableAmount']}
            empty="No items were read."
          />
        </div>
      )}
      {deleting && (
        <DeleteInvoice
          invoice={invoice}
          onClose={() => setDeleting(false)}
          onDeleted={() => navigate({ to: '/invoices' })}
        />
      )}
    </div>
  )
}

/** The server names fields as in its JSON, for example "customerGstin is missing". */
function plainWords(reason: string) {
  // Quoted text, such as a file name, stays as it is.
  const text = reason.replace(/"[^"]*"|[^"]+/g, (part) =>
    part.startsWith('"')
      ? part
      : part
          .replaceAll('customer', 'party')
          .replaceAll('vendor', 'seller')
          .replace(/([a-z])([A-Z])/g, (_, end: string, start: string) => `${end} ${start.toLowerCase()}`)
          .replaceAll(' gstin', ' GSTIN'),
  )
  return text.charAt(0).toUpperCase() + text.slice(1)
}
