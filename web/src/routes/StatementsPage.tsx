import { useQuery } from '@tanstack/react-query'
import { Link, getRouteApi } from '@tanstack/react-router'
import { createColumnHelper, useTable } from '@tanstack/react-table'
import { useEffect, useMemo, useState } from 'react'

import { statementsQuery } from '../api'
import type { BankStatement } from '../api'
import { DataTable, Notice, PageHeader, Pager, Status, errorText, features, formatDate, formatMoney } from '../ui'
import { DeleteStatement } from './DeleteStatement'
import { UploadPanel } from './UploadPanel'

const route = getRouteApi('/app/admin/statements')
const helper = createColumnHelper<typeof features, BankStatement>()
const noStatements: BankStatement[] = []

const columns = helper.columns([
  helper.accessor((statement) => `${formatDate(statement.from)} – ${formatDate(statement.to)}`, {
    id: 'period',
    header: 'Period',
    cell: ({ row, getValue }) => (
      <Link to="/statements/$id" params={{ id: row.original.id }}>
        {getValue()}
      </Link>
    ),
  }),
  helper.accessor('accountHolder', {
    id: 'party',
    header: 'Account',
    cell: ({ row, getValue }) => (
      <>
        {getValue() ?? 'No name found'}
        <small className="particulars">
          {row.original.bank}, ends in {row.original.accountEnding}
        </small>
      </>
    ),
  }),
  helper.accessor('closingBalance', {
    header: 'Closing balance',
    cell: ({ row, getValue }) => formatMoney(getValue(), row.original.currency),
  }),
  helper.accessor((statement) => (statement.reviewReasons.length ? 'NEEDS_REVIEW' : 'COMPLETED'), {
    id: 'status',
    header: 'Status',
    cell: ({ getValue }) => <Status value={getValue()} />,
  }),
])

export function StatementsPage() {
  const { page = 1 } = route.useSearch()
  const navigate = route.useNavigate()
  const statements = useQuery(statementsQuery(page))
  const [deleting, setDeleting] = useState<BankStatement | null>(null)
  const shownColumns = useMemo(
    () =>
      helper.columns([
        ...columns,
        helper.display({
          id: 'actions',
          header: () => <span className="visually-hidden">Actions</span>,
          cell: ({ row }) => (
            <button type="button" className="danger" onClick={() => setDeleting(row.original)}>
              Delete<span className="visually-hidden"> {row.original.fileName}</span>
            </button>
          ),
        }),
      ]),
    [],
  )
  // The page is gone when its last statement was deleted.
  const lastPage = statements.isPlaceholderData ? undefined : statements.data?.page.totalPages
  useEffect(() => {
    if (lastPage !== undefined && page > Math.max(lastPage, 1)) {
      void navigate({ search: { page: lastPage > 1 ? lastPage : undefined }, replace: true })
    }
  }, [lastPage, page, navigate])
  const table = useTable({
    features,
    columns: shownColumns,
    data: statements.data?.content ?? noStatements,
    getRowId: (statement) => statement.id,
    enableSorting: false,
    manualPagination: true,
  })
  return (
    <div className="content">
      <PageHeader
        eyebrow="Bank"
        title="Bank statements"
        intro="Upload a statement to see its transactions, checked against the bank's own balances."
      />
      <UploadPanel />
      {statements.isError && <Notice kind="error">{errorText(statements.error)}</Notice>}
      {statements.isPending && <div className="panel empty">Loading bank statements…</div>}
      {statements.data && (
        <>
          <DataTable
            table={table}
            label="Uploaded bank statements"
            numeric={['closingBalance', 'actions']}
            empty="No bank statements yet. Upload the first one above."
          />
          <Pager
            page={page}
            pages={statements.data.page.totalPages}
            onPage={(next) => void navigate({ search: { page: next } })}
          />
        </>
      )}
      {deleting && (
        <DeleteStatement statement={deleting} onClose={() => setDeleting(null)} onDeleted={() => setDeleting(null)} />
      )}
    </div>
  )
}
