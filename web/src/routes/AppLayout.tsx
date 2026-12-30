import { useMutation, useSuspenseQuery } from '@tanstack/react-query'
import { Link, Outlet } from '@tanstack/react-router'
import { useEffect, useState } from 'react'

import { meQuery } from '../api'
import type { User } from '../api'
import { signOut } from '../auth'
import { BankIcon, CloseIcon, DownIcon, FileIcon, LeftIcon, MenuIcon, RightIcon, UsersIcon } from '../icons'
import { Brand } from '../ui'

export function AppLayout() {
  const { user, companyName } = useSuspenseQuery(meQuery).data
  const [collapsed, setCollapsed] = useState(false)
  // On a phone the sidebar is a drawer over the page.
  const [open, setOpen] = useState(false)
  const close = () => setOpen(false)
  useEffect(() => {
    if (!open) return
    const onKey = (event: KeyboardEvent) => event.key === 'Escape' && setOpen(false)
    document.addEventListener('keydown', onKey)
    return () => document.removeEventListener('keydown', onKey)
  }, [open])
  return (
    <div className={`shell${collapsed ? ' collapsed' : ''}${open ? ' open' : ''}`}>
      {open && <button type="button" className="backdrop" aria-label="Close menu" onClick={close} />}
      <aside className="sidebar">
        <div className="sidebar-head">
          <Brand />
          <button type="button" className="icon-button phone-only" aria-label="Close menu" onClick={close}>
            <CloseIcon />
          </button>
        </div>
        <nav aria-label="Main">
          <Link to="/invoices" className="side-link" title="Invoices" onClick={close}>
            <FileIcon />
            <span>Invoices</span>
          </Link>
          {user.role === 'ADMIN' && (
            <Link to="/statements" className="side-link" title="Bank statements" onClick={close}>
              <BankIcon />
              <span>Bank statements</span>
            </Link>
          )}
          {user.role === 'ADMIN' && (
            <Link to="/users" className="side-link" title="Users" onClick={close}>
              <UsersIcon />
              <span>Users</span>
            </Link>
          )}
        </nav>
        <button
          type="button"
          className="side-link collapse"
          title={collapsed ? 'Expand menu' : 'Collapse menu'}
          onClick={() => setCollapsed(!collapsed)}
        >
          {collapsed ? <RightIcon /> : <LeftIcon />}
          <span>Collapse</span>
        </button>
      </aside>
      <div className="stage">
        <header className="topbar">
          <button
            type="button"
            className="icon-button phone-only"
            aria-label="Open menu"
            aria-expanded={open}
            onClick={() => setOpen(true)}
          >
            <MenuIcon />
          </button>
          <strong className="company">{companyName}</strong>
          <UserMenu user={user} />
        </header>
        <main>
          <Outlet />
        </main>
      </div>
    </div>
  )
}

function UserMenu({ user }: { user: User }) {
  const leave = useMutation({ mutationFn: signOut })
  const role = user.role === 'ADMIN' ? 'Admin' : 'Uploader'
  return (
    <>
      <button type="button" className="user-trigger" popoverTarget="user-menu" aria-label={`Account of ${user.name}`}>
        <span className="avatar" aria-hidden="true">
          {initials(user.name)}
        </span>
        <span className="user-copy">
          <strong>{user.name}</strong>
          <small>{role}</small>
        </span>
        <DownIcon />
      </button>
      {/* The browser closes a popover on Escape and on a click elsewhere. */}
      <div id="user-menu" className="user-menu" popover="auto">
        <div>
          <strong>{user.name}</strong>
          <small>{user.email}</small>
        </div>
        <button type="button" onClick={() => leave.mutate()} disabled={leave.isPending}>
          Sign out
        </button>
      </div>
    </>
  )
}

function initials(name: string) {
  const words = name.trim().split(/\s+/)
  return [words[0], words.length > 1 ? words.at(-1) : undefined]
    .map((word) => (word ? Array.from(word)[0] : ''))
    .join('')
    .toUpperCase()
}
