import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useNavigate } from '@tanstack/react-router'
import { useEffect, useRef, useState } from 'react'
import type { ReactNode } from 'react'

import { ApiError, uploadInvoice, uploadStatement } from '../api'
import { BankIcon, FileIcon } from '../icons'
import { Notice, errorText } from '../ui'
import { useIsAdmin } from './DeleteInvoice'
import { UploadProgress } from './UploadProgress'

/** Takes an invoice or, from an admin, a bank statement, and opens it once it has been read. */
export function UploadPanel() {
  const isAdmin = useIsAdmin()
  const client = useQueryClient()
  const navigate = useNavigate()
  const invoice = useMutation({
    mutationFn: uploadInvoice,
    // A failed scan is stored as well, so the list changes either way.
    onSettled: () => void client.invalidateQueries({ queryKey: ['invoices'] }),
  })
  const statement = useMutation({
    mutationFn: uploadStatement,
    onSuccess: ({ id }) => {
      void client.invalidateQueries({ queryKey: ['statements'] })
      void navigate({ to: '/statements/$id', params: { id } })
    },
  })
  const savedId = invoice.data?.id
  useEffect(() => {
    if (!savedId) return
    // Long enough to see that the last step is done.
    const timer = setTimeout(() => void navigate({ to: '/invoices/$id', params: { id: savedId } }), 900)
    return () => clearTimeout(timer)
  }, [savedId, navigate])
  // A file dropped beside the drop area would otherwise replace the app with that file.
  useEffect(() => {
    const ignore = (event: DragEvent) => event.preventDefault()
    window.addEventListener('dragover', ignore)
    window.addEventListener('drop', ignore)
    return () => {
      window.removeEventListener('dragover', ignore)
      window.removeEventListener('drop', ignore)
    }
  }, [])
  const busy = invoice.isPending || invoice.isSuccess || statement.isPending || statement.isSuccess
  const fileName = invoice.variables?.file.name ?? statement.variables?.name
  return (
    <section className="panel upload" aria-label="Upload">
      <h2>{fileName ?? (isAdmin ? 'What do you want to upload?' : 'Upload an invoice')}</h2>
      {invoice.variables && (
        <UploadProgress
          key={invoice.variables.id}
          id={invoice.variables.id}
          status={invoice.status}
          error={invoice.error}
        />
      )}
      {invoice.isError && (
        <Notice kind="error">
          {errorText(invoice.error)}
          {invoice.error instanceof ApiError && invoice.error.invoiceId && (
            <p>It is listed as failed under Invoices. You can upload it again.</p>
          )}
        </Notice>
      )}
      {statement.isError && <Notice kind="error">{errorText(statement.error)}</Notice>}
      {(statement.isPending || statement.isSuccess) && <p role="status">Reading the bank statement…</p>}
      {!busy && (
        <div className="upload-options">
          <Dropzone
            title="Upload invoice"
            icon={<FileIcon />}
            accept=".pdf,.png,.jpg,.jpeg"
            hint="PDF, PNG or JPEG, up to 20 MB"
            onFile={(file) => {
              statement.reset()
              invoice.mutate({ file, id: crypto.randomUUID() })
            }}
          />
          {isAdmin && (
            <Dropzone
              title="Upload bank statement"
              icon={<BankIcon />}
              accept=".pdf"
              hint="Axis Bank PDF, up to 20 MB"
              onFile={(file) => {
                invoice.reset()
                statement.mutate(file)
              }}
            />
          )}
        </div>
      )}
    </section>
  )
}

interface DropzoneProps {
  title: string
  icon: ReactNode
  accept: string
  hint: string
  onFile: (file: File) => void
}

function Dropzone({ title, icon, accept, hint, onFile }: DropzoneProps) {
  const input = useRef<HTMLInputElement>(null)
  const [dragging, setDragging] = useState(false)
  return (
    <>
      <input
        ref={input}
        type="file"
        accept={accept}
        aria-label={title}
        hidden
        onChange={(event) => {
          const file = event.target.files?.[0]
          // Lets the same file be chosen again after an error.
          event.target.value = ''
          if (file) onFile(file)
        }}
      />
      <button
        type="button"
        className={`dropzone${dragging ? ' dragging' : ''}`}
        onClick={() => input.current?.click()}
        onDragEnter={() => setDragging(true)}
        onDragLeave={() => setDragging(false)}
        onDrop={(event) => {
          setDragging(false)
          const file = event.dataTransfer.files[0]
          if (file) onFile(file)
        }}
      >
        {icon}
        <strong>{title}</strong>
        <span>
          Drop a file here or <b>choose a file</b>
        </span>
        <small>{hint}</small>
      </button>
    </>
  )
}
