const API_BASE_URL = import.meta.env.PROD
  ? ''
  : (import.meta.env.VITE_API_BASE_URL ?? 'http://localhost:8081')

type CsrfResponse = {
  token: string
  headerName: string
}

function readCookie(name: string): string | null {
  const match = document.cookie.match(new RegExp('(?:^|; )' + name + '=([^;]*)'))
  return match ? decodeURIComponent(match[1]) : null
}

async function getCsrfToken(): Promise<CsrfResponse> {
  const response = await fetch(`${API_BASE_URL}/api/v1/auth/csrf`, {
    credentials: 'include',
    headers: {
      Accept: 'application/json',
    },
  })

  if (!response.ok) {
    throw new Error(`Unable to obtain CSRF token: HTTP ${response.status}`)
  }

  return response.json() as Promise<CsrfResponse>
}

export async function apiRequest<T>(
  path: string,
  options: RequestInit = {},
): Promise<T> {
  const method = (options.method ?? 'GET').toUpperCase()

  const headers = new Headers(options.headers)
  headers.set('Accept', 'application/json')

  if (options.body && !(options.body instanceof FormData) && !headers.has('Content-Type')) {
    headers.set('Content-Type', 'application/json')
  }

  if (!['GET', 'HEAD', 'OPTIONS'].includes(method)) {
    const cookieToken = readCookie('XSRF-TOKEN')
    if (cookieToken) {
      headers.set('X-XSRF-TOKEN', cookieToken)
    } else {
      const csrf = await getCsrfToken()
      headers.set(csrf.headerName, csrf.token)
    }
  }

  const response = await fetch(`${API_BASE_URL}${path}`, {
    ...options,
    method,
    headers,
    credentials: 'include',
  })

  const responseText = await response.text()

  if (!response.ok) {
    throw new Error(responseText || `Backend returned HTTP ${response.status}`)
  }

  if (!responseText) {
    return undefined as T
  }

  return JSON.parse(responseText) as T
}
