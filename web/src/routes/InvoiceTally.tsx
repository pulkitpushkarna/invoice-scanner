import { keepPreviousData, useMutation, useQuery } from '@tanstack/react-query'
import { Link } from '@tanstack/react-router'
import { useEffect, useRef, useState } from 'react'
import type { FormEvent } from 'react'

import { downloadInvoiceTally, gstinsQuery, invoiceTallyQuery, meQuery } from '../api'
import type { GstinOnInvoices, Invoice, InvoiceTallyCheck, InvoiceTallyKind, TallyFile } from '../api'
import { Notice, errorText, formatMoney } from '../ui'
import { DownloadSteps, FORMATS, FormatField } from './TallyFiles'

const LEDGERS = ['account', 'cgst', 'sgst', 'igst', 'roundOff'] as const
type Ledgers = Record<(typeof LEDGERS)[number], string>

const KINDS: Record<InvoiceTallyKind, { label: string; hint: string; noun: string; other: string; ledgers: Ledgers }> =
  {
    PURCHASES: {
      label: 'Purchases',
      hint: 'Invoices that your company received.',
      noun: 'purchase',
      other: 'sale',
      ledgers: {
        account: 'Purchase',
        cgst: 'Input CGST',
        sgst: 'Input SGST',
        igst: 'Input IGST',
        roundOff: 'Round Off',
      },
    },
    SALES: {
      label: 'Sales',
      hint: 'Invoices that your company issued.',
      noun: 'sale',
      other: 'purchase',
      ledgers: {
        account: 'Sales',
        cgst: 'Output CGST',
        sgst: 'Output SGST',
        igst: 'Output IGST',
        roundOff: 'Round Off',
      },
    },
  }

const LABELS: Ledgers = {
  account: 'Taxable amount',
  cgst: 'CGST',
  sgst: 'SGST',
  igst: 'IGST',
  roundOff: 'Round-off',
}

/** The company's own GSTIN is the one with its name, or else the one on most invoices. */
function likelyOwn(gstins: GstinOnInvoices[], companyName: string) {
  const plain = (name: string | null) => (name ?? '').replace(/[^\p{L}\p{N}]/gu, '').toLowerCase()
  const named = gstins.find(({ name }) => plain(name) !== '' && plain(name) === plain(companyName))
  if (named) return named.gstin
  return gstins[0] && gstins[0].invoices !== gstins[1]?.invoices ? gstins[0].gstin : undefined
}

interface Saved {
  gstin?: string
  ledgers?: Partial<Record<InvoiceTallyKind, Ledgers>>
}

/** Remembered in this browser, as these are the same for every export. */
function readSaved(key: string): Saved {
  try {
    return JSON.parse(localStorage.getItem(key) ?? '{}') as Saved
  } catch {
    return {}
  }
}

const count = (number: number, noun: string) => `${number} ${noun}${number === 1 ? '' : 's'}`

/** Exports one invoice, or without it the invoices of a period. */
export function InvoiceTally({ invoice, onClose }: { invoice?: Invoice; onClose: () => void }) {
  const dialog = useRef<HTMLDialogElement>(null)
  useEffect(() => dialog.current?.showModal(), [])
  const companyName = useQuery(meQuery).data?.companyName ?? ''
  const key = `tally-invoices-${companyName}`
  const [saved] = useState(() => readSaved(key))
  const gstins = useQuery(gstinsQuery)
  const [enteredGstin, setGstin] = useState<string>()
  const [chosenKind, setKind] = useState<InvoiceTallyKind>()
  const own = saved.gstin ?? likelyOwn(gstins.data ?? [], companyName)
  const { vendorGstin, customerGstin } = invoice?.data ?? {}
  const kind = chosenKind ?? (own && own === vendorGstin ? 'SALES' : 'PURCHASES')
  const printed = own === vendorGstin || own === customerGstin ? own : kind === 'SALES' ? vendorGstin : customerGstin
  const gstin = enteredGstin ?? (invoice ? printed : own) ?? ''
  const gstinName = gstins.data?.find((known) => known.gstin === gstin)?.name
  const [ledgers, setLedgers] = useState<Record<InvoiceTallyKind, Ledgers>>({
    PURCHASES: { ...KINDS.PURCHASES.ledgers, ...saved.ledgers?.PURCHASES },
    SALES: { ...KINDS.SALES.ledgers, ...saved.ledgers?.SALES },
  })
  const [from, setFrom] = useState(financialYearStart)
  const [to, setTo] = useState(() => isoDate(new Date()))
  const [includeReview, setIncludeReview] = useState(false)
  const [format, setFormat] = useState(FORMATS[0])

  const selection = invoice ? { kind, gstin, id: invoice.id } : { kind, gstin, from, to, includeReview }
  const check = useQuery({
    ...invoiceTallyQuery(selection),
    enabled: gstin.length === 15 && (invoice !== undefined || (from !== '' && to !== '')),
    placeholderData: keepPreviousData,
  })
  const save = useMutation({ mutationFn: downloadInvoiceTally })
  const submit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    const file = (event.nativeEvent as SubmitEvent).submitter?.getAttribute('value') as TallyFile
    localStorage.setItem(key, JSON.stringify({ gstin, ledgers } satisfies Saved))
    save.mutate({ selection, ledgers: ledgers[kind], file, format: format.value })
  }
  const words = KINDS[kind]
  const ready = check.isEnabled && !check.isPlaceholderData ? check.data : undefined
  const data = invoice?.data
  const booked = data
    ? {
        account: data.subtotal,
        cgst: data.cgst,
        sgst: data.sgst,
        igst: data.igst,
        roundOff: data.roundOff,
        total: data.total,
      }
    : ready?.booked
  return (
    <dialog ref={dialog} className="tally" onClose={onClose} aria-labelledby="tally-title">
      <h2 id="tally-title">{invoice ? 'Export this invoice to Tally' : 'Export invoices to Tally'}</h2>
      <p>Download both files, then import them in TallyPrime. Try it on a copy of your company first.</p>
      {invoice?.status === 'NEEDS_REVIEW' && (
        <Notice kind="review">This invoice needs review. Check it against the original before exporting.</Notice>
      )}
      <form onSubmit={submit}>
        <label className="field">
          <span>Your company’s GSTIN</span>
          <span className="control">
            <input
              value={gstin}
              onChange={(event) => setGstin(event.target.value.replace(/\s/g, '').toUpperCase())}
              pattern="[0-9A-Z]{15}"
              title="15 letters and digits"
              maxLength={15}
              list="gstins"
              autoComplete="off"
              required
            />
          </span>
          <datalist id="gstins">
            {gstins.data?.map((known) => (
              <option key={known.gstin} value={known.gstin}>
                {known.name}
              </option>
            ))}
          </datalist>
          <small>
            {gstinName ? (
              <>
                From your invoices: <strong>{gstinName}</strong>. Change it if this is not your company.
              </>
            ) : (
              'Enter it if it is blank. It tells your purchases from your sales.'
            )}
          </small>
        </label>
        <fieldset className="formats">
          <legend>What to export</legend>
          <div>
            {(Object.keys(KINDS) as InvoiceTallyKind[]).map((value) => (
              <label key={value}>
                <input type="radio" name="kind" checked={value === kind} onChange={() => setKind(value)} />
                <span>{KINDS[value].label}</span>
              </label>
            ))}
          </div>
          <small>{words.hint}</small>
        </fieldset>
        {!invoice && (
          <>
            <div className="two">
              <label className="field">
                <span>Invoice date from</span>
                <span className="control">
                  <input type="date" value={from} onChange={(event) => setFrom(event.target.value)} required />
                </span>
              </label>
              <label className="field">
                <span>To</span>
                <span className="control">
                  <input type="date" value={to} onChange={(event) => setTo(event.target.value)} required />
                </span>
              </label>
            </div>
            <fieldset>
              <label>
                <input
                  type="checkbox"
                  checked={includeReview}
                  onChange={(event) => setIncludeReview(event.target.checked)}
                />
                <span>
                  Include invoices that need review
                  <small>Only if you have checked them against the originals.</small>
                </span>
              </label>
            </fieldset>
          </>
        )}
        <FormatField value={format} onChange={setFormat} />
        <table className="booked">
          <caption>Amounts and their ledgers in Tally</caption>
          <thead>
            <tr>
              <th scope="col">{invoice ? 'On the invoice' : 'On all invoices'}</th>
              <th scope="col">Amount</th>
              <th scope="col">Ledger name in Tally</th>
            </tr>
          </thead>
          <tbody>
            {LEDGERS.map((name) => (
              <tr key={name}>
                <th scope="row">{LABELS[name]}</th>
                <td>{formatMoney(booked?.[name] || null, 'INR')}</td>
                <td>
                  <span className="control">
                    <input
                      size={1}
                      aria-label={`Ledger for ${LABELS[name]}`}
                      value={ledgers[kind][name]}
                      onChange={(event) =>
                        setLedgers({ ...ledgers, [kind]: { ...ledgers[kind], [name]: event.target.value } })
                      }
                      maxLength={200}
                      autoComplete="off"
                    />
                  </span>
                </td>
              </tr>
            ))}
            <tr>
              <th scope="row">Total</th>
              <td>{formatMoney(booked?.total || null, 'INR')}</td>
              <td>{kind === 'SALES' ? 'The customer’s ledger' : 'The seller’s ledger'}</td>
            </tr>
          </tbody>
        </table>
        <small>
          The ledger names must already exist in Tally, spelled exactly like this. Customers and sellers are added.
        </small>
        <div aria-live="polite">
          {check.isError && <Notice kind="error">{errorText(check.error)}</Notice>}
          {ready && <Ready check={ready} kind={kind} single={invoice !== undefined} />}
        </div>
        {LEDGERS.some((name) => ledgers[kind][name].trim() === '') && (
          <Notice kind="error">Enter a name for every ledger.</Notice>
        )}
        {save.isError && <Notice kind="error">{errorText(save.error)}</Notice>}
        <DownloadSteps
          format={format}
          vouchers={invoice ? 'invoice' : words.label.toLowerCase()}
          disabled={save.isPending || !ready?.ready || LEDGERS.some((name) => ledgers[kind][name].trim() === '')}
        />
        <div className="actions">
          <button type="button" onClick={() => dialog.current?.close()}>
            Close
          </button>
        </div>
      </form>
    </dialog>
  )
}

function Ready({ check, kind, single }: { check: InvoiceTallyCheck; kind: InvoiceTallyKind; single: boolean }) {
  const { noun, other } = KINDS[kind]
  if (single) {
    if (check.ready) return <Notice kind="ok">This invoice can be exported.</Notice>
    return (
      <Notice kind="review">
        {check.otherKind ? `For your company, this is a ${other}, not a ${noun}.` : check.leftOut[0]?.reason + '.'}
      </Notice>
    )
  }
  return (
    <>
      <Notice kind={check.ready ? 'ok' : 'review'}>
        {check.ready ? `${count(check.ready, noun)} will be exported.` : `There are no ${noun}s to export.`}
        {check.otherKind > 0 && ` ${count(check.otherKind, other)} in this period not included.`}
      </Notice>
      {check.leftOut.length > 0 && (
        <details>
          <summary>{count(check.leftOut.length, 'invoice')} left out</summary>
          <ul className="left-out">
            {check.leftOut.map((item) => (
              <li key={item.id}>
                <Link to="/invoices/$id" params={{ id: item.id }}>
                  {item.invoiceNumber ?? item.fileName ?? 'No number'}
                </Link>
                <small>{item.reason}</small>
              </li>
            ))}
          </ul>
        </details>
      )}
    </>
  )
}

function isoDate(date: Date) {
  const pad = (value: number) => String(value).padStart(2, '0')
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`
}

/** 1 April. */
function financialYearStart() {
  const today = new Date()
  return `${today.getMonth() >= 3 ? today.getFullYear() : today.getFullYear() - 1}-04-01`
}
