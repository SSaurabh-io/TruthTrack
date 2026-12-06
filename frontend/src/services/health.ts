const apiBaseUrl = import.meta.env.PROD
    ? ''
    : (import.meta.env.VITE_API_BASE_URL ?? 'http://localhost:8081')


export type HealthResponse = {
  status: string
  application: string
  version: string
}

export async function fetchHealth(): Promise<HealthResponse> {
  const response = await fetch(`${apiBaseUrl}/api/v1/health`, {
    headers: { Accept: 'application/json' },
  })

  if (!response.ok) {
    throw new Error(`Backend returned HTTP ${response.status}`)
  }

  return response.json() as Promise<HealthResponse>
}
