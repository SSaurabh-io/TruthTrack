import { useState } from 'react'
import type { FormEvent } from 'react'
import {
    forgotPassword,
    getCurrentUser,
    login,
    register,
    resendVerification,
    resetPassword,
    verifyEmail,
    type User,
} from '../services/auth'

const API_BASE_URL = import.meta.env.PROD ? '' : (import.meta.env.VITE_API_BASE_URL ?? 'http://localhost:8081')

type AuthMode = 'login' | 'register' | 'verify' | 'forgot' | 'reset'

type Props = {
    onAuthenticated: (user: User) => Promise<void> | void
}

export default function AuthPanel({ onAuthenticated }: Props) {
    const [mode, setMode] = useState<AuthMode>('login')
    const [name, setName] = useState('')
    const [email, setEmail] = useState('')
    const [password, setPassword] = useState('')
    const [otpCode, setOtpCode] = useState('')
    const [newPassword, setNewPassword] = useState('')
    const [loading, setLoading] = useState(false)
    const [error, setError] = useState<string | null>(null)
    const [notice, setNotice] = useState<string | null>(null)

    function switchMode(next: AuthMode) {
        setMode(next)
        setError(null)
        setNotice(null)
    }

    async function handleSubmit(event: FormEvent<HTMLFormElement>) {
        event.preventDefault()
        setLoading(true)
        setError(null)
        setNotice(null)

        try {
            if (mode === 'register') {
                await register({
                    name: name.trim(),
                    email: email.trim(),
                    password,
                })
                setMode('verify')
                setNotice(
                    'Account created! Enter the 6-digit OTP sent to your email.',
                )
            } else if (mode === 'verify') {
                const res = await verifyEmail(email.trim(), otpCode.trim())
                setOtpCode('')
                setMode('login')
                setNotice(res.message)
            } else if (mode === 'forgot') {
                const res = await forgotPassword(email.trim())
                setMode('reset')
                setNotice(res.message)
            } else if (mode === 'reset') {
                const res = await resetPassword(
                    email.trim(),
                    otpCode.trim(),
                    newPassword,
                )
                setOtpCode('')
                setNewPassword('')
                setPassword('')
                setMode('login')
                setNotice(res.message)
            } else {
                await login({
                    email: email.trim(),
                    password,
                })
                const currentUser = await getCurrentUser()
                setPassword('')
                await onAuthenticated(currentUser)
            }
        } catch (err) {
            const msg =
                err instanceof Error ? err.message : 'Authentication request failed'
            setError(msg)
            if (msg.toLowerCase().includes('not verified')) {
                setMode('verify')
            }
        } finally {
            setLoading(false)
        }
    }

    async function handleResend() {
        if (!email.trim()) {
            setError('Enter your email address first.')
            return
        }
        setLoading(true)
        setError(null)
        try {
            const res = await resendVerification(email.trim())
            setNotice(res.message)
        } catch (err) {
            setError(err instanceof Error ? err.message : 'Unable to resend code')
        } finally {
            setLoading(false)
        }
    }

    const headingByMode: Record<AuthMode, { kicker: string; title: string; desc: string; button: string }> = {
        login: {
            kicker: 'WELCOME BACK',
            title: 'Sign in to TruthTrack',
            desc: 'Sign in with your verified email or Continue with Google.',
            button: 'Sign in',
        },
        register: {
            kicker: 'CREATE ACCOUNT',
            title: 'Create your workspace',
            desc: 'Register with email OTP verification or Continue with Google.',
            button: 'Create account',
        },
        verify: {
            kicker: 'EMAIL VERIFICATION',
            title: 'Verify your email',
            desc: 'Enter the 6-digit OTP code sent to your email address.',
            button: 'Verify email',
        },
        forgot: {
            kicker: 'PASSWORD RECOVERY',
            title: 'Forgot your password?',
            desc: 'Enter your email to receive a 6-digit reset code.',
            button: 'Send reset code',
        },
        reset: {
            kicker: 'RESET PASSWORD',
            title: 'Set a new password',
            desc: 'Enter the 6-digit reset code and your new password.',
            button: 'Update password',
        },
    }

    const copy = headingByMode[mode]

    return (
        <section className="investigation-panel" id="investigate">
            <div className="panel-heading">
                <div>
                    <span className="section-kicker">{copy.kicker}</span>
                    <h2>{copy.title}</h2>
                    <p>{copy.desc}</p>
                </div>
                <span className="panel-mark">01</span>
            </div>

            <form onSubmit={handleSubmit}>
                {mode === 'register' && (
                    <>
                        <label className="question-label" htmlFor="name">
                            YOUR NAME
                        </label>
                        <input
                            id="name"
                            type="text"
                            value={name}
                            onChange={(event) => setName(event.target.value)}
                            placeholder="Enter your name"
                            required
                            maxLength={120}
                        />
                    </>
                )}

                <label className="question-label" htmlFor="email">
                    EMAIL ADDRESS
                </label>
                <input
                    id="email"
                    type="email"
                    value={email}
                    onChange={(event) => setEmail(event.target.value)}
                    placeholder="you@example.com"
                    required
                    maxLength={255}
                />

                {(mode === 'login' || mode === 'register') && (
                    <>
                        <label className="question-label" htmlFor="password">
                            PASSWORD
                        </label>
                        <input
                            id="password"
                            type="password"
                            value={password}
                            onChange={(event) => setPassword(event.target.value)}
                            placeholder="Enter your password"
                            required
                            minLength={8}
                            maxLength={72}
                        />
                    </>
                )}

                {(mode === 'verify' || mode === 'reset') && (
                    <>
                        <label className="question-label" htmlFor="otp-code">
                            6-DIGIT OTP CODE
                        </label>
                        <input
                            id="otp-code"
                            type="text"
                            inputMode="numeric"
                            value={otpCode}
                            onChange={(event) => setOtpCode(event.target.value)}
                            placeholder="123456"
                            required
                            minLength={6}
                            maxLength={6}
                        />
                    </>
                )}

                {mode === 'reset' && (
                    <>
                        <label className="question-label" htmlFor="new-password">
                            NEW PASSWORD
                        </label>
                        <input
                            id="new-password"
                            type="password"
                            value={newPassword}
                            onChange={(event) => setNewPassword(event.target.value)}
                            placeholder="At least 8 characters"
                            required
                            minLength={8}
                            maxLength={72}
                        />
                    </>
                )}

                {notice && (
                    <p role="status" style={{ color: '#6ee7b7' }}>
                        {notice}
                    </p>
                )}

                {error && (
                    <p role="alert" style={{ color: '#fda4af' }}>
                        {error}
                    </p>
                )}

                <div className="investigation-actions">
                    <button className="start-button" type="submit" disabled={loading}>
                        {loading ? 'Please wait...' : copy.button}
                        <span>↗</span>
                    </button>

                    {(mode === 'login' || mode === 'register') && (
                        <a
                            className="secondary-button"
                            href={`${API_BASE_URL}/oauth2/authorization/google`}
                            style={{ textDecoration: 'none', display: 'inline-flex', alignItems: 'center' }}
                        >
                            Continue with Google ↗
                        </a>
                    )}

                    {mode === 'verify' && (
                        <button
                            className="secondary-button"
                            type="button"
                            disabled={loading}
                            onClick={() => void handleResend()}
                        >
                            Resend code
                        </button>
                    )}
                </div>
            </form>

            <div className="examples">
                <span className="examples-label">ACCOUNT OPTIONS</span>

                {mode !== 'login' && (
                    <button
                        className="example-chip"
                        type="button"
                        onClick={() => switchMode('login')}
                    >
                        Back to Sign in
                    </button>
                )}

                {mode === 'login' && (
                    <>
                        <button
                            className="example-chip"
                            type="button"
                            onClick={() => switchMode('register')}
                        >
                            Create an account
                        </button>
                        <button
                            className="example-chip"
                            type="button"
                            onClick={() => switchMode('forgot')}
                        >
                            Forgot password?
                        </button>
                        <button
                            className="example-chip"
                            type="button"
                            onClick={() => switchMode('verify')}
                        >
                            Verify email OTP
                        </button>
                    </>
                )}
            </div>
        </section>
    )
}
