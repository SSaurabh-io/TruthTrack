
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

export async function getCurrentUser(): Promise<User> {
    return apiRequest<User>('/api/v1/auth/me')
}

export async function logout(): Promise<void> {
    await apiRequest<void>('/api/v1/auth/logout', {
        method: 'POST',
    })
}
