import { useMutation, useQueryClient } from '@tanstack/react-query'

import { deleteStatement, statementQuery } from '../api'
import type { BankStatement } from '../api'
import { ConfirmDelete } from '../ui'

interface Props {
  statement: BankStatement
  onClose: () => void
  /** Leaves the page of the statement, before the statement is forgotten. */
  onDeleted: () => unknown
}

export function DeleteStatement({ statement, onClose, onDeleted }: Props) {
  const client = useQueryClient()
  const remove = useMutation({
    mutationFn: deleteStatement,
    onSuccess: async () => {
      await onDeleted()
      client.removeQueries({ queryKey: statementQuery(statement.id).queryKey })
      void client.invalidateQueries({ queryKey: ['statements'] })
    },
  })
  return (
    <ConfirmDelete
      title={`Delete ${statement.fileName ?? 'this statement'}?`}
      action="Delete statement"
      pending={remove.isPending}
      error={remove.error}
      onConfirm={() => remove.mutate(statement.id)}
      onClose={onClose}
    >
      The statement and its transactions, with the names you added, are deleted, except transactions that another
      uploaded statement also contains. This cannot be undone.
    </ConfirmDelete>
  )
}
