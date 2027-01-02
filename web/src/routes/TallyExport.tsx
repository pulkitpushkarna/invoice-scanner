import { useMutation } from '@tanstack/react-query'
import { useEffect, useRef, useState } from 'react'
import type { FormEvent } from 'react'

import { downloadTally } from '../api'
import type { BankStatement, TallyFile } from '../api'
import { Notice, errorText } from '../ui'
import { DownloadSteps, FORMATS, FormatField } from './TallyFiles'

/** Remembered in this browser, as the names are the same for every statement of the account. */
const remembered = (accountEnding: string) => `tally-bank-ledger-${accountEnding}`

export function TallyExport({ statement, onClose }: { statement: BankStatement; onClose: () => void }) {
  const dialog = useRef<HTMLDialogElement>(null)
  useEffect(() => dialog.current?.showModal(), [])
  const [byName, setByName] = useState(true)
  const [format, setFormat] = useState(FORMATS[0])
  const save = useMutation({ mutationFn: downloadTally })
  const submit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    const data = new FormData(event.currentTarget)
    const text = (name: string) => String(data.get(name)).trim()
    const file = (event.nativeEvent as SubmitEvent).submitter?.getAttribute('value') as TallyFile
    localStorage.setItem(remembered(statement.accountEnding), text('bankLedger'))
    save.mutate({
      id: statement.id,
      file,
      options: {
        format: format.value,
        bankLedger: text('bankLedger'),
        suspenseLedger: text('suspenseLedger'),
        byName,
        from: text('from'),
        to: text('to'),
      },
    })
  }
  return (
    <dialog ref={dialog} className="tally" onClose={onClose} aria-labelledby="tally-title">
      <h2 id="tally-title">Export to Tally</h2>
      <p>Download both files, then import them in TallyPrime. Try it on a copy of your company first.</p>
      {statement.reviewReasons.length > 0 && (
        <Notice kind="review">This statement needs review. Check it against the original before exporting.</Notice>
      )}
      <form onSubmit={submit}>
        <FormatField value={format} onChange={setFormat} />
        <label className="field">
          <span>Bank ledger in Tally</span>
          <span className="control">
            <input
              name="bankLedger"
              defaultValue={localStorage.getItem(remembered(statement.accountEnding)) ?? ''}
              placeholder="For example: Axis Bank CA"
              pattern=".*\S.*"
              maxLength={200}
              autoComplete="off"
              required
            />
          </span>
          <small>Must already exist in Tally, spelled exactly like this.</small>
        </label>
        <div className="two">
          <label className="field">
            <span>From</span>
            <span className="control">
              <input type="date" name="from" defaultValue={statement.from} required />
            </span>
          </label>
          <label className="field">
            <span>To</span>
            <span className="control">
              <input type="date" name="to" defaultValue={statement.to} required />
            </span>
          </label>
        </div>
        <fieldset>
          <legend>Other side of each entry</legend>
          <label>
            <input type="radio" name="mode" checked={byName} onChange={() => setByName(true)} />
            <span>
              A ledger for each name
              <small>Uses the names in the statement. New ones are created under Suspense A/c.</small>
            </span>
          </label>
          <label>
            <input type="radio" name="mode" checked={!byName} onChange={() => setByName(false)} />
            <span>
              One ledger for everything
              <small>You choose the right ledger for each entry in Tally.</small>
            </span>
          </label>
        </fieldset>
        <label className="field">
          <span>{byName ? 'Ledger for entries without a name' : 'Ledger for everything'}</span>
          <span className="control">
            <input name="suspenseLedger" defaultValue="Bank Suspense" pattern=".*\S.*" maxLength={200} required />
          </span>
        </label>
        {save.isError && <Notice kind="error">{errorText(save.error)}</Notice>}
        <DownloadSteps format={format} vouchers="transactions" disabled={save.isPending} />
        <div className="actions">
          <button type="button" onClick={() => dialog.current?.close()}>
            Close
          </button>
        </div>
      </form>
    </dialog>
  )
}
