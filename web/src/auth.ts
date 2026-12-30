/**
 * Sign-in with the authorization code flow and PKCE. The access token is kept in memory only, so
 * other scripts and later visitors cannot read it from storage. After a reload the backend's session
 * cookie gives a new one without asking for the password again.
 */
const CLIENT_ID = 'invoice-web'
const SCOPE = 'invoices:read invoices:write users:manage'
const PENDING = 'pending-sign-in'

const redirectUri = () => `${window.location.origin}/callback`

let token: { value: string; expiresAt: number } | null = null

export function accessToken(): string | null {
  return token && token.expiresAt > Date.now() ? token.value : null
}

/** Leaves the page, so the returned promise never settles. */
export async function signIn(returnTo: string): Promise<never> {
  token = null
  const verifier = randomString()
  const state = randomString()
  sessionStorage.setItem(PENDING, JSON.stringify({ verifier, state, returnTo }))
  const hash = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(verifier))
  const query = new URLSearchParams({
    response_type: 'code',
    client_id: CLIENT_ID,
    scope: SCOPE,
    redirect_uri: redirectUri(),
    state,
    code_challenge: base64Url(new Uint8Array(hash)),
    code_challenge_method: 'S256',
  })
  window.location.assign(`/oauth2/authorize?${query}`)
  return new Promise<never>(() => {})
}

/** Swaps the code in the address for a token. Returns the page that the person first asked for. */
export async function completeSignIn(query: URLSearchParams): Promise<string> {
  const pending = JSON.parse(sessionStorage.getItem(PENDING) ?? 'null') as {
    verifier: string
    state: string
    returnTo: string
  } | null
  sessionStorage.removeItem(PENDING)
  const code = query.get('code')
  if (!pending || !code || query.get('state') !== pending.state) {
    throw new Error('This sign-in link is no longer valid.')
  }
  const response = await fetch('/oauth2/token', {
    method: 'POST',
    body: new URLSearchParams({
      grant_type: 'authorization_code',
      client_id: CLIENT_ID,
      redirect_uri: redirectUri(),
      code,
      code_verifier: pending.verifier,
    }),
  })
  if (!response.ok) {
    throw new Error('Your account may have been removed. Ask your company’s admin.')
  }
  const body = (await response.json()) as { access_token: string; expires_in: number }
  token = { value: body.access_token, expiresAt: Date.now() + (body.expires_in - 30) * 1000 }
  return pending.returnTo
}

export interface Csrf {
  parameterName: string
  token: string
}

export async function fetchCsrf(): Promise<Csrf> {
  const response = await fetch('/login/csrf')
  if (!response.ok) {
    throw new Error('The server is not responding. Check that the backend is running.')
  }
  return response.json()
}

/** Ends the backend's session with a form post, then lands on the sign-in page. */
export async function signOut(): Promise<void> {
  const csrf = await fetchCsrf()
  const form = document.createElement('form')
  form.method = 'post'
  form.action = '/logout'
  const field = document.createElement('input')
  field.type = 'hidden'
  field.name = csrf.parameterName
  field.value = csrf.token
  form.append(field)
  document.body.append(form)
  form.submit()
}

function randomString(): string {
  return base64Url(crypto.getRandomValues(new Uint8Array(32)))
}

function base64Url(bytes: Uint8Array): string {
  return btoa(String.fromCharCode(...bytes))
    .replaceAll('+', '-')
    .replaceAll('/', '_')
    .replaceAll('=', '')
}
