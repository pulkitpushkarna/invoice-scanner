import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useEffect, useRef } from 'react'
import type { FormEvent } from 'react'

import { enterDetails, invoiceQuery } from '../api'
import type { EnteredField, Invoice } from '../api'
import { Notice, errorText } from '../ui'

const GSTINS = [
  { name: 'vendorGstin', label: 'Seller GSTIN' },
  { name: 'customerGstin', label: 'Party GSTIN' },
] as const

const AMOUNTS = [
  { name: 'cgst', label: 'CGST amount' },
  { name: 'sgst', label: 'SGST amount' },
  { name: 'igst', label: 'IGST amount' },
] as const

/** True if the scan left something blank that a person can enter, or has entered. */
export function canEnterDetails({ data, enteredFields }: Invoice) {
  if (!data) return false
  const noGst = data.cgst === null && data.sgst === null && data.igst === null
  return (
    enteredFields.length > 0 ||
    data.vendorGstin === null ||
    data.customerGstin === null ||
    (data.currency === 'INR' && noGst && data.tax !== 0 && data.subtotal !== data.total)
  )
}

/** Values that were read from the invoice are shown, but only the blank ones can be filled in. */
export function EnterDetails({ invoice, onClose }: { invoice: Invoice; onClose: () => void }) {
  const dialog = useRef<HTMLDialogElement>(null)
  useEffect(() => dialog.current?.showModal(), [])
  const client = useQueryClient()
  const save = useMutation({
    mutationFn: enterDetails,
    onSuccess: async (changed) => {
      client.setQueryData(invoiceQuery(invoice.id).queryKey, changed)
      await client.invalidateQueries({ queryKey: ['invoices'] })
      dialog.current?.close()
    },
  })
  const read = (name: EnteredField) => invoice.data?.[name] != null && !invoice.enteredFields.includes(name)
  const submit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    const form = new FormData(event.currentTarget)
    const value = (name: EnteredField) => String(form.get(name) ?? '').trim() || null
    const amount = (name: EnteredField) => (value(name) === null ? null : Number(value(name)))
    save.mutate({
      id: invoice.id,
      details: {
        vendorGstin: value('vendorGstin'),
        customerGstin: value('customerGstin'),
        cgst: amount('cgst'),
        sgst: amount('sgst'),
        igst: amount('igst'),
      },
    })
  }
  const hint = (name: EnteredField) => read(name) && <small>Read from the invoice.</small>
  return (
    <dialog ref={dialog} className="tally" onClose={onClose} aria-labelledby="details-title">
      <h2 id="details-title">Enter missing details</h2>
      <p>Fill in what the scan left blank. Leave a field empty if it does not apply.</p>
      <form onSubmit={submit}>
        {GSTINS.map(({ name, label }) => (
          <label className="field" key={name}>
            <span>{label}</span>
            <span className="control">
              <input
                name={name}
                defaultValue={invoice.data?.[name] ?? ''}
                pattern="\s*[0-9A-Za-z]{15}\s*"
                title="15 letters and digits"
                autoComplete="off"
                disabled={read(name)}
              />
            </span>
            {hint(name)}
          </label>
        ))}
        <div className="three">
          {AMOUNTS.map(({ name, label }) => (
            <label className="field" key={name}>
              <span>{label}</span>
              <span className="control">
                <input
                  name={name}
                  type="number"
                  min="0"
                  step="0.01"
                  inputMode="decimal"
                  defaultValue={invoice.data?.[name] ?? ''}
                  disabled={read(name)}
                />
              </span>
              {hint(name)}
            </label>
          ))}
        </div>
        <p>Within one state an invoice has CGST and SGST. Between states it has only IGST.</p>
        {save.isError && <Notice kind="error">{errorText(save.error)}</Notice>}
        <div className="actions">
          <button type="button" onClick={() => dialog.current?.close()}>
            Cancel
          </button>
          <button type="submit" className="primary" disabled={save.isPending}>
            Save
          </button>
        </div>
      </form>
    </dialog>
  )
}
