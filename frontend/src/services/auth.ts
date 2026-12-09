import { apiRequest } from './api'

export type User = {
    id: number
    name: string
    email: string
    status: 'ACTIVE' | 'DISABLED'
    createdAt: string
}

export type RegisterRequest = {
    name: string
    email: string
    password: string
}

export type LoginRequest = {
    email: string
    password: string
}

export type AuthMessageResponse = {
    message: string
}

export async function register(data: RegisterRequest): Promise<User> {
    return apiRequest<User>('/api/v1/auth/register', {
        method: 'POST',
        body: JSON.stringify(data),
    })
}

export async function login(data: LoginRequest): Promise<void> {
    await apiRequest<void>('/api/v1/auth/login', {
        method: 'POST',
        body: JSON.stringify(data),
    })
}

export async function verifyEmail(
    email: string,
    code: string,
): Promise<AuthMessageResponse> {
    return apiRequest<AuthMessageResponse>('/api/v1/auth/verify-email', {
        method: 'POST',
        body: JSON.stringify({ email, code }),
    })
}

export async function resendVerification(
    email: string,
): Promise<AuthMessageResponse> {
    return apiRequest<AuthMessageResponse>('/api/v1/auth/resend-verification', {
        method: 'POST',
        body: JSON.stringify({ email }),
    })
}

export async function forgotPassword(
    email: string,
): Promise<AuthMessageResponse> {
    return apiRequest<AuthMessageResponse>('/api/v1/auth/forgot-password', {
        method: 'POST',
        body: JSON.stringify({ email }),
    })
}

export async function resetPassword(
    email: string,
    code: string,
    newPassword: string,
): Promise<AuthMessageResponse> {
    return apiRequest<AuthMessageResponse>('/api/v1/auth/reset-password', {
        method: 'POST',
        body: JSON.stringify({ email, code, newPassword }),
    })
}

export async function getCurrentUser(): Promise<User> {
    return apiRequest<User>('/api/v1/auth/me')
}

export async function logout(): Promise<void> {
    await apiRequest<void>('/api/v1/auth/logout', {
        method: 'POST',
    })
}

export async function loginDemo(): Promise<User> {
  return apiRequest<User>('/api/v1/auth/demo', {
    method: 'POST',
  })
}
