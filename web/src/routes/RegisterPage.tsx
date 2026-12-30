import { useMutation } from '@tanstack/react-query'
import { Link, useNavigate } from '@tanstack/react-router'

import { registerCompany } from '../api'
import type { Registration } from '../api'
import { CompanyIcon, LockIcon, MailIcon, UserIcon } from '../icons'
import { Field, Notice, errorText } from '../ui'
import { EntryLayout } from './EntryLayout'

export function RegisterPage() {
  const navigate = useNavigate()
  const register = useMutation({
    mutationFn: registerCompany,
    onSuccess: () => navigate({ href: '/login?registered' }),
  })
  return (
    <EntryLayout
      eyebrow="Get started"
      title="Register your company"
      intro="You become its admin and can then add the people who upload invoices."
      footer={
        <>
          Already registered? <Link to="/login">Sign in</Link>
        </>
      }
    >
      <form
        onSubmit={(event) => {
          event.preventDefault()
          register.mutate(Object.fromEntries(new FormData(event.currentTarget)) as unknown as Registration)
        }}
      >
        <Field
          label="Company name"
          icon={<CompanyIcon />}
          name="companyName"
          autoComplete="organization"
          maxLength={200}
          autoFocus
        />
        <Field label="Your name" icon={<UserIcon />} name="name" autoComplete="name" maxLength={100} />
        <Field label="Email" icon={<MailIcon />} name="email" type="email" autoComplete="username" maxLength={254} />
        <Field
          label="Password"
          icon={<LockIcon />}
          name="password"
          type="password"
          autoComplete="new-password"
          minLength={12}
          maxLength={72}
          hint="At least 12 characters"
        />
        {register.isError && <Notice kind="error">{errorText(register.error)}</Notice>}
        <button className="primary" disabled={register.isPending}>
          {register.isPending ? 'Registering…' : 'Register company'}
        </button>
      </form>
    </EntryLayout>
  )
}
