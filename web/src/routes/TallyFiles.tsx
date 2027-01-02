import type { TallyFormat } from '../api'

interface Format {
  value: TallyFormat
  label: string
  hint: string
  steps: string
}

export const FORMATS: Format[] = [
  {
    value: 'XML',
    label: 'XML',
    hint: 'Works with every TallyPrime release.',
    steps: 'file format XML',
  },
  {
    value: 'XLSX',
    label: 'Excel',
    hint: 'For releases after 3.0.1. You can correct names and ledgers in Excel first. If you rename a ledger, do it in both files.',
    steps: 'file format Excel (Spreadsheet), mapping template Default Template',
  },
  {
    value: 'JSON',
    label: 'JSON',
    hint: 'For TallyPrime 7.0 and later.',
    steps: 'file format JSON',
  },
]

export function FormatField({ value, onChange }: { value: Format; onChange: (format: Format) => void }) {
  return (
    <fieldset className="formats" aria-describedby="format-hint">
      <legend>File format</legend>
      <div>
        {FORMATS.map((option) => (
          <label key={option.value}>
            <input type="radio" name="format" checked={option === value} onChange={() => onChange(option)} />
            <span>{option.label}</span>
          </label>
        ))}
      </div>
      <small id="format-hint">{value.hint}</small>
    </fieldset>
  )
}

interface StepsProps {
  format: Format
  /** What the vouchers are called on the page. */
  vouchers: string
  disabled: boolean
}

/** The buttons submit the form with the wanted file as their value. */
export function DownloadSteps({ format, vouchers, disabled }: StepsProps) {
  return (
    <ol className="steps-list">
      <li>
        <button type="submit" value="LEDGERS" disabled={disabled}>
          Download ledgers
        </button>
        <small>
          In Tally: Alt+O, Masters, {format.steps}. If asked about existing masters, choose{' '}
          <strong>Ignore duplicates</strong>.
        </small>
      </li>
      <li>
        <button type="submit" value="VOUCHERS" disabled={disabled}>
          Download {vouchers}
        </button>
        <small>
          In Tally: Alt+O, Transactions, {format.steps}. Import this only <strong>once</strong>, or every entry is added
          again.
        </small>
      </li>
    </ol>
  )
}
