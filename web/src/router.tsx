import type { QueryClient } from '@tanstack/react-query'
import {
  Link,
  Outlet,
  createRootRouteWithContext,
  createRoute,
  createRouter,
  defaultParseSearch,
  redirect,
} from '@tanstack/react-router'
import type { ErrorComponentProps } from '@tanstack/react-router'

import {
  INVOICE_STATUSES,
  invoiceQuery,
  invoicesQuery,
  meQuery,
  statementQuery,
  statementsQuery,
  transactionsQuery,
  usersQuery,
} from './api'
import type { InvoiceStatus } from './api'
import { accessToken, completeSignIn, signIn, signOut } from './auth'
import { AppLayout } from './routes/AppLayout'
import { EntryLayout } from './routes/EntryLayout'
import { InvoicePage } from './routes/InvoicePage'
import { InvoicesPage } from './routes/InvoicesPage'
import { RegisterPage } from './routes/RegisterPage'
import { SignInPage } from './routes/SignInPage'
import { StatementPage } from './routes/StatementPage'
import { StatementsPage } from './routes/StatementsPage'
import { UsersPage } from './routes/UsersPage'
import { Notice, errorText } from './ui'

const root = createRootRouteWithContext<{ queryClient: QueryClient }>()({
  component: Outlet,
  notFoundComponent: () => (
    <EntryLayout title="Page not found">
      <Link to="/invoices">Go to invoices</Link>
    </EntryLayout>
  ),
})

const index = createRoute({
  getParentRoute: () => root,
  path: '/',
  beforeLoad: () => {
    throw redirect({ to: '/invoices' })
  },
})

const login = createRoute({ getParentRoute: () => root, path: '/login', component: SignInPage })

const register = createRoute({ getParentRoute: () => root, path: '/register', component: RegisterPage })

const callback = createRoute({
  getParentRoute: () => root,
  path: '/callback',
  beforeLoad: async () => {
    const target = new URL(await completeSignIn(new URLSearchParams(window.location.search)), window.location.origin)
    throw redirect({ to: target.pathname, search: defaultParseSearch(target.search), replace: true })
  },
  errorComponent: ({ error }: ErrorComponentProps) => (
    <EntryLayout title="Could not sign you in">
      <Notice kind="error">{errorText(error)}</Notice>
      <button type="button" className="primary" onClick={() => void signOut()}>
        Back to sign-in
      </button>
    </EntryLayout>
  ),
})

/** Everything below this route needs a signed-in user. */
const app = createRoute({
  getParentRoute: () => root,
  id: 'app',
  beforeLoad: async ({ context, location }) => {
    if (!accessToken()) await signIn(location.pathname + location.searchStr)
    return { me: await context.queryClient.ensureQueryData(meQuery) }
  },
  component: AppLayout,
})

const pageOf = (search: Record<string, unknown>): { page?: number } => ({
  page: Number(search.page) > 1 ? Math.trunc(Number(search.page)) : undefined,
})

const invoices = createRoute({
  getParentRoute: () => app,
  path: '/invoices',
  validateSearch: (search: Record<string, unknown>): { page?: number; status?: InvoiceStatus } => ({
    ...pageOf(search),
    status: INVOICE_STATUSES.find((value) => value === search.status),
  }),
  loaderDeps: ({ search }) => search,
  loader: ({ context, deps }) => void context.queryClient.prefetchQuery(invoicesQuery(deps.page ?? 1, deps.status)),
  component: InvoicesPage,
})

const invoice = createRoute({
  getParentRoute: () => app,
  path: '/invoices/$id',
  loader: ({ context, params }) => context.queryClient.ensureQueryData(invoiceQuery(params.id)),
  component: InvoicePage,
})

/** Only hides the pages below it; the server decides what an uploader may see and do. */
const admin = createRoute({
  getParentRoute: () => app,
  id: 'admin',
  beforeLoad: ({ context }) => {
    if (context.me.user.role !== 'ADMIN') throw redirect({ to: '/invoices' })
  },
})

const statements = createRoute({
  getParentRoute: () => admin,
  path: '/statements',
  validateSearch: pageOf,
  loaderDeps: ({ search }) => search,
  loader: ({ context, deps }) => void context.queryClient.prefetchQuery(statementsQuery(deps.page ?? 1)),
  component: StatementsPage,
})

const statement = createRoute({
  getParentRoute: () => admin,
  path: '/statements/$id',
  validateSearch: pageOf,
  loaderDeps: ({ search }) => search,
  loader: ({ context, params, deps }) => {
    void context.queryClient.prefetchQuery(transactionsQuery(params.id, deps.page ?? 1))
    return context.queryClient.ensureQueryData(statementQuery(params.id))
  },
  component: StatementPage,
})

const users = createRoute({
  getParentRoute: () => admin,
  path: '/users',
  loader: ({ context }) => void context.queryClient.prefetchQuery(usersQuery),
  component: UsersPage,
})

export const createAppRouter = (queryClient: QueryClient) =>
  createRouter({
    routeTree: root.addChildren([
      index,
      login,
      register,
      callback,
      app.addChildren([invoices, invoice, admin.addChildren([statements, statement, users])]),
    ]),
    context: { queryClient },
    defaultErrorComponent: ({ error }) => (
      <div className="content">
        <Notice kind="error">{errorText(error)}</Notice>
      </div>
    ),
  })

declare module '@tanstack/react-router' {
  interface Register {
    router: ReturnType<typeof createAppRouter>
  }
}
