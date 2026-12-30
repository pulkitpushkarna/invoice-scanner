import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'

import { deleteInvoice, invoiceQuery, meQuery } from '../api'
import type { Invoice } from '../api'
import { ConfirmDelete } from '../ui'

/** Only decides what is shown; the server decides who may delete. */
export const useIsAdmin = () => useQuery(meQuery).data?.user.role === 'ADMIN'

interface Props {
  invoice: Invoice
  onClose: () => void
  /** Leaves the page of the invoice, before the invoice is forgotten. */
  onDeleted: () => unknown
}

export function DeleteInvoice({ invoice, onClose, onDeleted }: Props) {
  const client = useQueryClient()
  const remove = useMutation({
    mutationFn: deleteInvoice,
    onSuccess: async () => {
      await onDeleted()
      client.removeQueries({ queryKey: invoiceQuery(invoice.id).queryKey })
      void client.invalidateQueries({ queryKey: ['invoices'] })
    },
  })
  const number = invoice.data?.invoiceNumber
  return (
    <ConfirmDelete
      title={`Delete ${number ? `invoice ${number}` : (invoice.fileName ?? 'this invoice')}?`}
      action="Delete invoice"
      pending={remove.isPending}
      error={remove.error}
      onConfirm={() => remove.mutate(invoice.id)}
      onClose={onClose}
    >
      It is deleted for everyone in your company. This cannot be undone.
    </ConfirmDelete>
  )
}
