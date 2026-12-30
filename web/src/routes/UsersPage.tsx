import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { createColumnHelper, useTable } from '@tanstack/react-table'
import { useMemo, useRef, useState } from 'react'

import { addUser, deleteUser, usersQuery } from '../api'
import type { Registration, User } from '../api'
import { LockIcon, MailIcon, UserIcon } from '../icons'
import { ConfirmDelete, DataTable, Field, Notice, PageHeader, errorText, features, formatDate } from '../ui'

const helper = createColumnHelper<typeof features, User>()
const noUsers: User[] = []

export function UsersPage() {
  const users = useQuery(usersQuery)
  const [deleting, setDeleting] = useState<User | null>(null)
  const columns = useMemo(
    () =>
      helper.columns([
        helper.accessor('name', { header: 'Name', sortFn: 'text' }),
        helper.accessor('email', { header: 'Email', sortFn: 'text' }),
        helper.accessor((user) => (user.role === 'ADMIN' ? 'Admin' : 'Uploader'), {
          id: 'role',
          header: 'Role',
          sortFn: 'text',
        }),
        helper.accessor('createdAt', {
          header: 'Added',
          sortFn: 'text',
          cell: ({ getValue }) => formatDate(getValue()),
        }),
        helper.display({
          id: 'actions',
          header: () => <span className="visually-hidden">Actions</span>,
          cell: ({ row }) =>
            row.original.role !== 'ADMIN' && (
              <button type="button" className="danger" onClick={() => setDeleting(row.original)}>
                Delete<span className="visually-hidden"> {row.original.name}</span>
              </button>
            ),
        }),
      ]),
    [],
  )
  // All users are shown on one page, so paging is switched off.
  const table = useTable({
    features,
    columns,
    data: users.data ?? noUsers,
    getRowId: (user) => user.id,
    manualPagination: true,
  })
  return (
    <div className="content">
      <PageHeader
        eyebrow="Your team"
        title="Users"
        intro="People you add here can upload invoices and see all of the company’s invoices."
      />
      <AddUser />
      {users.isError && <Notice kind="error">{errorText(users.error)}</Notice>}
      {users.isPending && <div className="panel empty">Loading users…</div>}
      {users.data && <DataTable table={table} label="People with access" numeric={['actions']} empty="No users yet." />}
      {deleting && <DeleteUser user={deleting} onClose={() => setDeleting(null)} />}
    </div>
  )
}

function AddUser() {
  const client = useQueryClient()
  const form = useRef<HTMLFormElement>(null)
  const add = useMutation({
    mutationFn: addUser,
    onSuccess: () => {
      form.current?.reset()
      return client.invalidateQueries({ queryKey: usersQuery.queryKey })
    },
  })
  // Looked up in the list, so that the message goes away when the user is deleted.
  const added = useQuery(usersQuery).data?.find((user) => user.id === add.data?.id)
  return (
    <form
      ref={form}
      className="panel add-user"
      aria-label="Add a user"
      onSubmit={(event) => {
        event.preventDefault()
        add.mutate(
          Object.fromEntries(new FormData(event.currentTarget)) as unknown as Omit<Registration, 'companyName'>,
        )
      }}
    >
      <h2>Add a user</h2>
      <Field label="Name" icon={<UserIcon />} name="name" autoComplete="off" maxLength={100} />
      <Field label="Email" icon={<MailIcon />} name="email" type="email" autoComplete="off" maxLength={254} />
      <Field
        label="Password"
        icon={<LockIcon />}
        name="password"
        type="text"
        autoComplete="off"
        spellCheck={false}
        minLength={12}
        maxLength={72}
        hint="At least 12 characters. Give it to them yourself."
      />
      <button className="primary" disabled={add.isPending}>
        {add.isPending ? 'Adding…' : 'Add user'}
      </button>
      {add.isError && <Notice kind="error">{errorText(add.error)}</Notice>}
      {added && (
        <Notice kind="ok">
          {added.name} can now sign in with {added.email}.
        </Notice>
      )}
    </form>
  )
}

function DeleteUser({ user, onClose }: { user: User; onClose: () => void }) {
  const client = useQueryClient()
  const remove = useMutation({
    mutationFn: deleteUser,
    onSuccess: async () => {
      await client.invalidateQueries({ queryKey: usersQuery.queryKey })
      onClose()
    },
  })
  return (
    <ConfirmDelete
      title={`Delete ${user.name}?`}
      action="Delete user"
      pending={remove.isPending}
      error={remove.error}
      onConfirm={() => remove.mutate(user.id)}
      onClose={onClose}
    >
      They lose access immediately. The invoices they uploaded stay with the company.
    </ConfirmDelete>
  )
}
