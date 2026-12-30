import { useQuery } from '@tanstack/react-query'
import { useEffect, useState } from 'react'

import { ApiError, progressQuery } from '../api'
import type { ScanStage } from '../api'

const STEPS = ['Upload', 'Prepare pages', 'Read details', 'Check', 'Saved']

const STEP_OF_STAGE: Record<ScanStage, number> = { PREPARING: 1, READING: 2, CHECKING: 3 }

const DETAILS = [
  'Sending the file.',
  'Opening the file and preparing its pages.',
  'Reading the invoice. This is the longest step, usually 10 to 35 seconds.',
  'Something needs a second look, so the photo is being read again more closely.',
  'Done. Opening the invoice.',
]

interface Props {
  id: string
  status: 'idle' | 'pending' | 'success' | 'error'
  error: Error | null
}

/** Shows the stages that the server reports, not an estimate. */
export function UploadProgress({ id, status, error }: Props) {
  const pending = status === 'pending'
  const stage = useQuery({ ...progressQuery(id), enabled: pending, refetchInterval: 400 }).data
  const seconds = useSeconds(pending)
  const reported = stage ? STEP_OF_STAGE[stage] : 0
  const step = status === 'success' ? STEPS.length : Math.max(reported, status === 'error' ? failedStep(error) : 0)
  return (
    <div className="progress">
      <ol aria-label="Progress">
        {STEPS.map((label, index) => {
          const state = index < step ? 'done' : index > step ? 'waiting' : status === 'error' ? 'failed' : 'active'
          return (
            <li key={label} className={state} aria-current={state === 'active' ? 'step' : undefined}>
              <span className="dot" aria-hidden="true">
                {state === 'done' ? '✓' : state === 'failed' ? '✕' : index + 1}
              </span>
              <span>
                {label}
                {state === 'done' && <span className="visually-hidden"> (done)</span>}
                {state === 'failed' && <span className="visually-hidden"> (failed)</span>}
              </span>
            </li>
          )
        })}
      </ol>
      {status !== 'error' && (
        <p>
          <span role="status">{DETAILS[Math.min(step, DETAILS.length - 1)]}</span>
          {pending && ` ${seconds} s so far. Keep this page open.`}
        </p>
      )}
    </div>
  )
}

/** A quick failure can come before its stage was seen, but the answer tells how far the file got. */
function failedStep(error: Error | null) {
  if (!(error instanceof ApiError)) return 0
  return error.invoiceId ? 2 : error.status === 413 ? 0 : 1
}

function useSeconds(running: boolean) {
  const [seconds, setSeconds] = useState(0)
  useEffect(() => {
    if (!running) return
    const start = Date.now()
    const timer = setInterval(() => setSeconds(Math.floor((Date.now() - start) / 1000)), 1000)
    return () => clearInterval(timer)
  }, [running])
  return seconds
}
