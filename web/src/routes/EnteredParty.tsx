import { useMutation, useQueryClient } from '@tanstack/react-query'
import { getRouteApi } from '@tanstack/react-router'
import { useState } from 'react'
import type { FormEvent } from 'react'

import { enterParty } from '../api'
import type { BankTransaction } from '../api'
import { errorText } from '../ui'

const route = getRouteApi('/app/admin/statements/$id')

/** The name of a transaction for which the bank printed none, with a way to enter it. */
export function EnteredParty({ transaction }: { transaction: BankTransaction }) {
  const { id: statementId } = route.useParams()
  const { id: transactionId, enteredParty } = transaction
  const client = useQueryClient()
  const [editing, setEditing] = useState(false)
  const save = useMutation({
    mutationFn: enterParty,
    onSuccess: async () => {
      // Another statement can contain the same transaction.
      await client.invalidateQueries({ queryKey: ['statements', 'transactions'] })
      setEditing(false)
    },
  })
  const close = () => {
    save.reset()
    setEditing(false)
  }
  const submit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    const name = String(new FormData(event.currentTarget).get('name')).trim()
    if (name === (enteredParty ?? '')) close()
    else save.mutate({ statementId, transactionId, name })
  }
  if (!editing) {
    return (
      <>
        {enteredParty ? <strong>{enteredParty}</strong> : <span className="unnamed">No name printed</span>}
        <button
          type="button"
          className="name-button"
          aria-label={enteredParty ? `Edit name ${enteredParty}` : `Add name to ${transaction.description}`}
          onClick={() => setEditing(true)}
        >
          {enteredParty ? 'Edit' : 'Add name'}
        </button>
      </>
    )
  }
  return (
    <form
      className="name-form"
      onSubmit={submit}
      onKeyDown={(event) => {
        if (event.key === 'Escape' && !save.isPending) close()
      }}
    >
      <input
        name="name"
        aria-label="Name"
        placeholder={enteredParty ? 'Leave empty to remove the name' : 'Name of the person or company'}
        defaultValue={enteredParty ?? ''}
        maxLength={200}
        autoComplete="off"
        autoFocus
        disabled={save.isPending}
      />
      <button type="submit" className="primary" disabled={save.isPending}>
        Save
      </button>
      <button type="button" onClick={close} disabled={save.isPending}>
        Cancel
      </button>
      {save.isError && (
        <small className="name-error" role="alert">
          {errorText(save.error)}
        </small>
      )}
    </form>
  )
}
