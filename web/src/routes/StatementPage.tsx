import { useQuery, useSuspenseQuery } from '@tanstack/react-query'
import { Link, getRouteApi } from '@tanstack/react-router'
import { createColumnHelper, useTable } from '@tanstack/react-table'
import { useState } from 'react'

import { statementQuery, transactionsQuery } from '../api'
import type { BankTransaction } from '../api'
import { DataTable, Fact, Notice, PageHeader, Pager, Status, errorText, features, formatDate, formatMoney } from '../ui'
import { DeleteStatement } from './DeleteStatement'
import { EnteredParty } from './EnteredParty'
import { TallyExport } from './TallyExport'

const route = getRouteApi('/app/admin/statements/$id')
const helper = createColumnHelper<typeof features, BankTransaction>()
const noTransactions: BankTransaction[] = []

const TYPE_LABELS: Record<string, string> = {
  CHEQUE: 'Cheque',
  CHEQUE_RETURN: 'Returned cheque',
  TRANSFER: 'Transfer',
  AUTO_DEBIT: 'Auto debit',
  CARD_PAYMENT: 'Card payment',
  CHARGE: 'Bank charge',
  OTHER: 'Other',
}

const columns = helper.columns([
  helper.accessor('date', { header: 'Date', cell: ({ getValue }) => formatDate(getValue()) }),
  helper.accessor('description', {
    header: 'Details',
    cell: ({ row, getValue }) => {
      const { party, type, chequeNumber } = row.original
      return (
        <>
          {party ? <strong>{party}</strong> : <EnteredParty transaction={row.original} />}
          <span className="tag">{TYPE_LABELS[type] ?? type}</span>
          <small className="particulars">
            {getValue()}
            {chequeNumber && ` (cheque no. ${chequeNumber})`}
          </small>
        </>
      )
    },
  }),
  helper.accessor('debit', { header: 'Debit', cell: ({ getValue }) => formatMoney(getValue()) }),
  helper.accessor('credit', { header: 'Credit', cell: ({ getValue }) => formatMoney(getValue()) }),
  helper.accessor('balance', { header: 'Balance', cell: ({ getValue }) => formatMoney(getValue()) }),
])

export function StatementPage() {
  const { id } = route.useParams()
  const { page = 1 } = route.useSearch()
  const navigate = route.useNavigate()
  const statement = useSuspenseQuery(statementQuery(id)).data
  const transactions = useQuery(transactionsQuery(id, page))
  const [deleting, setDeleting] = useState(false)
  const [exporting, setExporting] = useState(false)
  const table = useTable({
    features,
    columns,
    data: transactions.data?.content ?? noTransactions,
    getRowId: (transaction) => transaction.id,
    enableSorting: false,
    manualPagination: true,
  })
  const known = statement.transactions - statement.newTransactions
  const money = (value: number | null) => (value == null ? null : formatMoney(value, statement.currency))
  return (
    <div className="content">
      <PageHeader
        eyebrow="Bank statement"
        title={`${formatDate(statement.from)} – ${formatDate(statement.to)}`}
        intro={`${statement.fileName ?? 'File'}, uploaded ${statement.uploadedBy ? `by ${statement.uploadedBy} ` : ''}on ${formatDate(statement.createdAt)}`}
      >
        <Status value={statement.reviewReasons.length ? 'NEEDS_REVIEW' : 'COMPLETED'} />
        <Link to="/statements" className="button">
          All statements
        </Link>
        <button type="button" className="primary" onClick={() => setExporting(true)}>
          Export to Tally
        </button>
        <button type="button" className="danger" onClick={() => setDeleting(true)}>
          Delete
        </button>
      </PageHeader>
      {statement.reviewReasons.length > 0 ? (
        <Notice kind="review">
          Check these against the original:
          <ul>
            {statement.reviewReasons.map((reason) => (
              <li key={reason}>{reason}</li>
            ))}
          </ul>
        </Notice>
      ) : (
        <Notice kind="ok">Every transaction agrees with the running balance and the totals printed by the bank.</Notice>
      )}
      {known > 0 && (
        <Notice kind="ok">
          {known} of the {statement.transactions} transactions were already stored from another statement, so they were
          not added twice.
        </Notice>
      )}
      <div className="detail">
        <section className="panel">
          <h2>Account</h2>
          <dl className="facts">
            <Fact label="Account holder" value={statement.accountHolder} />
            <Fact label="Bank" value={statement.bank} />
            <Fact label="Account number" value={`Ends in ${statement.accountEnding}`} />
            <Fact label="Transactions" value={String(statement.transactions)} />
          </dl>
        </section>
        <section className="panel">
          <h2>Totals</h2>
          <dl className="totals">
            <Fact label="Opening balance" value={money(statement.openingBalance)} />
            <Fact label="Debits" value={money(statement.totalDebit)} />
            <Fact label="Credits" value={money(statement.totalCredit)} />
            <Fact label="Closing balance" value={money(statement.closingBalance)} />
          </dl>
        </section>
        {transactions.isError && <Notice kind="error">{errorText(transactions.error)}</Notice>}
        {transactions.data && (
          <DataTable
            table={table}
            label="Transactions"
            numeric={['debit', 'credit', 'balance']}
            empty="This statement has no transactions."
          />
        )}
      </div>
      <Pager
        page={page}
        pages={transactions.data?.page.totalPages ?? 1}
        onPage={(next) => void navigate({ search: { page: next } })}
      />
      {exporting && <TallyExport statement={statement} onClose={() => setExporting(false)} />}
      {deleting && (
        <DeleteStatement
          statement={statement}
          onClose={() => setDeleting(false)}
          onDeleted={() => navigate({ to: '/statements' })}
        />
      )}
    </div>
  )
}
