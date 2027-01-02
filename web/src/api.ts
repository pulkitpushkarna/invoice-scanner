import { keepPreviousData, queryOptions } from '@tanstack/react-query'

import { accessToken, signIn } from './auth'

export type Role = 'ADMIN' | 'UPLOADER'

export interface User {
  id: string
  name: string
  email: string
  role: Role
  createdAt: string
}

export interface Me {
  user: User
  companyName: string
}

export const INVOICE_STATUSES = ['COMPLETED', 'NEEDS_REVIEW', 'FAILED'] as const
export type InvoiceStatus = (typeof INVOICE_STATUSES)[number]

export interface LineItem {
  description: string | null
  quantity: number | null
  unitPrice: number | null
  taxableAmount: number | null
}

export type EnteredField = 'vendorGstin' | 'customerGstin' | 'cgst' | 'sgst' | 'igst'

export interface Invoice {
  id: string
  fileName: string | null
  status: InvoiceStatus
  reviewReasons: string[]
  error: string | null
  createdAt: string
  uploadedBy: string | null
  /** The values in data that a person entered because the invoice did not show them. */
  enteredFields: EnteredField[]
  data: {
    vendorName: string | null
    vendorGstin: string | null
    customerName: string | null
    customerAddress: string | null
    customerGstin: string | null
    invoiceNumber: string | null
    invoiceDate: string | null
    invoiceDateText: string | null
    currency: string | null
    lineItems: LineItem[]
    subtotal: number | null
    tax: number | null
    cgst: number | null
    sgst: number | null
    igst: number | null
    roundOff: number | null
    total: number | null
  } | null
}

export interface Page<T> {
  content: T[]
  page: { size: number; number: number; totalElements: number; totalPages: number }
}

export type InvoicePage = Page<Invoice>

export class ApiError extends Error {
  constructor(
    readonly status: number,
    message: string,
    /** Set when a failed scan was stored anyway. */
    readonly invoiceId?: string,
  ) {
    super(message)
  }
}

async function send(path: string, init: RequestInit = {}, anonymous = false): Promise<Response> {
  const headers = new Headers(init.headers)
  if (!anonymous) {
    headers.set(
      'Authorization',
      `Bearer ${accessToken() ?? (await signIn(window.location.pathname + window.location.search))}`,
    )
  }
  const response = await fetch(path, { ...init, headers, credentials: 'omit' })
  if (response.status === 401 && !anonymous) {
    return signIn(window.location.pathname + window.location.search)
  }
  if (!response.ok) {
    const problem = await response.json().catch(() => null)
    throw new ApiError(
      response.status,
      problem?.detail ?? `The server answered with error ${response.status}.`,
      problem?.invoiceId,
    )
  }
  return response
}

async function request<T>(path: string, init: RequestInit = {}, anonymous = false): Promise<T> {
  const response = await send(path, init, anonymous)
  return response.status === 204 ? (undefined as T) : response.json()
}

const json = (body: unknown): RequestInit => ({
  method: 'POST',
  headers: { 'Content-Type': 'application/json' },
  body: JSON.stringify(body),
})

export interface Registration {
  companyName: string
  name: string
  email: string
  password: string
}

export const registerCompany = (body: Registration) => request<User>('/api/registrations', json(body), true)

export const addUser = (body: Omit<Registration, 'companyName'>) => request<User>('/api/users', json(body))

export const deleteUser = (id: string) => request<void>(`/api/users/${encodeURIComponent(id)}`, { method: 'DELETE' })

export const deleteInvoice = (id: string) =>
  request<void>(`/api/invoices/${encodeURIComponent(id)}`, { method: 'DELETE' })

export interface Upload {
  file: File
  /** Chosen here, so that the upload can be followed before it is answered. */
  id: string
}

export function uploadInvoice({ file, id }: Upload) {
  const body = new FormData()
  body.append('file', file)
  body.append('uploadId', id)
  return request<Invoice>('/api/invoices', { method: 'POST', body })
}

export interface BankStatement {
  id: string
  fileName: string | null
  bank: string
  accountHolder: string | null
  /** The last digits of the account number; the rest is not stored. */
  accountEnding: string
  currency: string | null
  from: string
  to: string
  openingBalance: number | null
  closingBalance: number | null
  totalDebit: number | null
  totalCredit: number | null
  transactions: number
  /** The others were already stored with an earlier statement. */
  newTransactions: number
  reviewReasons: string[]
  createdAt: string
  uploadedBy: string | null
}

export interface BankTransaction {
  id: string
  date: string
  chequeNumber: string | null
  description: string
  type: string
  reference: string | null
  /** As printed by the bank. */
  party: string | null
  /** Entered by an admin, only where the bank printed no name. */
  enteredParty: string | null
  debit: number | null
  credit: number | null
  balance: number | null
}

export function uploadStatement(file: File) {
  const body = new FormData()
  body.append('file', file)
  return request<BankStatement>('/api/statements', { method: 'POST', body })
}

export const deleteStatement = (id: string) =>
  request<void>(`/api/statements/${encodeURIComponent(id)}`, { method: 'DELETE' })

export interface PartyEntry {
  statementId: string
  transactionId: string
  /** Empty to remove the name. */
  name: string
}

export const enterParty = ({ statementId, transactionId, name }: PartyEntry) =>
  request<BankTransaction>(
    `/api/statements/${encodeURIComponent(statementId)}/transactions/${encodeURIComponent(transactionId)}/party`,
    { ...json({ name }), method: 'PUT' },
  )

export interface InvoiceDetails {
  vendorGstin: string | null
  customerGstin: string | null
  cgst: number | null
  sgst: number | null
  igst: number | null
}

/** Null leaves a value blank. Values that were read from the invoice stay as they are. */
export const enterDetails = ({ id, details }: { id: string; details: InvoiceDetails }) =>
  request<Invoice>(`/api/invoices/${encodeURIComponent(id)}/details`, { ...json(details), method: 'PUT' })

export type TallyFormat = 'XLSX' | 'XML' | 'JSON'

export interface TallyOptions {
  format: TallyFormat
  bankLedger: string
  suspenseLedger: string
  /** False to put everything in the suspense ledger. */
  byName: boolean
  from: string
  to: string
}

export type TallyFile = 'LEDGERS' | 'VOUCHERS'

/** Saves a file to import into TallyPrime. */
export async function downloadTally({ id, file, options }: { id: string; file: TallyFile; options: TallyOptions }) {
  const query = new URLSearchParams({ ...options, byName: String(options.byName), file })
  const fallback = `tally-${file.toLowerCase()}.${options.format.toLowerCase()}`
  await download(`/api/statements/${encodeURIComponent(id)}/tally?${query}`, fallback)
}

async function download(path: string, fallbackName: string) {
  const response = await send(path)
  const name = /filename="([^"]+)"/.exec(response.headers.get('Content-Disposition') ?? '')?.[1]
  const url = URL.createObjectURL(await response.blob())
  const link = document.createElement('a')
  link.href = url
  link.download = name ?? fallbackName
  link.click()
  // The browser may still be reading it.
  setTimeout(() => URL.revokeObjectURL(url), 60_000)
}

export type InvoiceTallyKind = 'PURCHASES' | 'SALES'

export interface InvoiceTallySelection {
  kind: InvoiceTallyKind
  /** The company's own. */
  gstin: string
  /** For one invoice; the other fields are for several. */
  id?: string
  from?: string
  to?: string
  includeReview?: boolean
}

export interface InvoiceTallyCheck {
  ready: number
  /** How many are sales when purchases were asked for, or the reverse. */
  otherKind: number
  /** What goes to each ledger, all invoices together. */
  booked: Record<'account' | 'cgst' | 'sgst' | 'igst' | 'roundOff' | 'total', number>
  leftOut: { id: string; invoiceNumber: string | null; fileName: string | null; reason: string }[]
}

const selectionParams = (selection: InvoiceTallySelection) =>
  Object.fromEntries(Object.entries(selection).map(([name, value]) => [name, String(value)]))

export interface GstinOnInvoices {
  gstin: string
  name: string | null
  invoices: number
}

/** The most frequent first. */
export const gstinsQuery = queryOptions({
  queryKey: ['invoices', 'gstins'],
  queryFn: () => request<GstinOnInvoices[]>('/api/invoices/tally/gstins'),
})

export const invoiceTallyQuery = (selection: InvoiceTallySelection) =>
  queryOptions({
    queryKey: ['invoices', 'tally', selection],
    queryFn: () =>
      request<InvoiceTallyCheck>(`/api/invoices/tally/check?${new URLSearchParams(selectionParams(selection))}`),
    retry: false,
  })

/** Saves a file to import into TallyPrime. */
export async function downloadInvoiceTally({
  selection,
  ledgers,
  file,
  format,
}: {
  selection: InvoiceTallySelection
  ledgers: Record<string, string>
  file: TallyFile
  format: TallyFormat
}) {
  const query = new URLSearchParams({ ...selectionParams(selection), ...ledgers, file, format })
  await download(`/api/invoices/tally?${query}`, `tally-${file.toLowerCase()}.${format.toLowerCase()}`)
}

export type ScanStage = 'PREPARING' | 'READING' | 'CHECKING'

/** Null until the server has received the file. */
export const progressQuery = (uploadId: string) =>
  queryOptions({
    queryKey: ['progress', uploadId],
    queryFn: async ({ client, queryKey }) => {
      const known = client.getQueryData<ScanStage | null>(queryKey) ?? null
      // Asking for a new token would leave the page and break off the upload.
      if (!accessToken()) return known
      const { stage } = await request<{ stage: ScanStage | null }>(`/api/invoices/progress/${uploadId}`)
      return stage ?? known
    },
    retry: false,
  })

export const meQuery = queryOptions({
  queryKey: ['me'],
  queryFn: () => request<Me>('/api/me'),
  staleTime: Infinity,
})

export const usersQuery = queryOptions({ queryKey: ['users'], queryFn: () => request<User[]>('/api/users') })

export const PAGE_SIZE = 20

export const invoicesQuery = (page: number, status?: InvoiceStatus) =>
  queryOptions({
    queryKey: ['invoices', 'list', { page, status }],
    queryFn: () => {
      const query = new URLSearchParams({ page: String(page - 1), size: String(PAGE_SIZE) })
      if (status) query.set('status', status)
      return request<InvoicePage>(`/api/invoices?${query}`)
    },
    placeholderData: keepPreviousData,
  })

export const countQuery = (status?: InvoiceStatus) =>
  queryOptions({
    queryKey: ['invoices', 'count', status ?? 'ALL'],
    queryFn: async () => {
      const query = new URLSearchParams({ size: '1' })
      if (status) query.set('status', status)
      return (await request<InvoicePage>(`/api/invoices?${query}`)).page.totalElements
    },
  })

export const statementsQuery = (page: number) =>
  queryOptions({
    queryKey: ['statements', 'list', page],
    queryFn: () => request<Page<BankStatement>>(`/api/statements?page=${page - 1}&size=${PAGE_SIZE}`),
    placeholderData: keepPreviousData,
  })

export const statementQuery = (id: string) =>
  queryOptions({
    queryKey: ['statements', 'one', id],
    queryFn: () => request<BankStatement>(`/api/statements/${encodeURIComponent(id)}`),
  })

export const TRANSACTIONS_PAGE_SIZE = 50

export const transactionsQuery = (id: string, page: number) =>
  queryOptions({
    queryKey: ['statements', 'transactions', id, page],
    queryFn: () =>
      request<Page<BankTransaction>>(
        `/api/statements/${encodeURIComponent(id)}/transactions?page=${page - 1}&size=${TRANSACTIONS_PAGE_SIZE}`,
      ),
    placeholderData: keepPreviousData,
  })

export const invoiceQuery = (id: string) =>
  queryOptions({
    queryKey: ['invoices', 'one', id],
    queryFn: () => request<Invoice>(`/api/invoices/${encodeURIComponent(id)}`),
  })
