import { useQuery } from '@tanstack/react-query'
import { Link, useLocation } from '@tanstack/react-router'

import { fetchCsrf } from '../auth'
import { LockIcon, MailIcon } from '../icons'
import { Field, Notice, errorText } from '../ui'
import { EntryLayout } from './EntryLayout'

/** A plain form post, so that the backend can continue the sign-in it interrupted. */
export function SignInPage() {
  const flags = new URLSearchParams(useLocation().searchStr)
  const csrf = useQuery({ queryKey: ['csrf'], queryFn: fetchCsrf, gcTime: 0, staleTime: Infinity })
  return (
    <EntryLayout
      eyebrow="Welcome back"
      title="Sign in"
      footer={
        <>
          New here? <Link to="/register">Register your company</Link>
        </>
      }
    >
      {flags.has('error') && <Notice kind="error">The email or password is not right.</Notice>}
      {flags.has('expired') && <Notice kind="error">The page was open for too long. Please sign in again.</Notice>}
      {flags.has('signedOut') && <Notice kind="ok">You are signed out.</Notice>}
      {flags.has('registered') && <Notice kind="ok">Your company is registered. Sign in to add your team.</Notice>}
      {csrf.isError && <Notice kind="error">{errorText(csrf.error)}</Notice>}
      <form method="post" action="/login">
        {csrf.data && <input type="hidden" name={csrf.data.parameterName} value={csrf.data.token} />}
        <Field label="Email" icon={<MailIcon />} name="username" type="email" autoComplete="username" autoFocus />
        <Field label="Password" icon={<LockIcon />} name="password" type="password" autoComplete="current-password" />
        <button className="primary" disabled={!csrf.data}>
          Sign in
        </button>
      </form>
    </EntryLayout>
  )
}
