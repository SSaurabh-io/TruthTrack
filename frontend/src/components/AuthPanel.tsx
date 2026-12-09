import { useState } from 'react'
import type { FormEvent } from 'react'
import {
    forgotPassword,
    getCurrentUser,
    login, loginDemo,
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
    const [showPassword, setShowPassword] = useState(false)
    const [otpCode, setOtpCode] = useState('')
    const [newPassword, setNewPassword] = useState('')
    const [showNewPassword, setShowNewPassword] = useState(false)
    const [loading, setLoading] = useState(false)
    const [error, setError] = useState<string | null>(null)
    const [notice, setNotice] = useState<string | null>(null)

    function switchMode(next: AuthMode) {
        setMode(next)
        setShowPassword(false)
        setShowNewPassword(false)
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
                setShowPassword(false)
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
                setShowNewPassword(false)
                setMode('login')
                setNotice(res.message)
            } else {
                await login({
                    email: email.trim(),
                    password,
                })
                const currentUser = await getCurrentUser()
                setPassword('')
                setShowPassword(false)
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

    async function handleDemoLogin() {
    setLoading(true)
    setError(null)
    setNotice(null)
    try {
      const demoUser = await loginDemo()
      await onAuthenticated(demoUser)
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Unable to start demo session')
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
                        <div className="password-field">
                            <input
                                id="password"
                                type={showPassword ? 'text' : 'password'}
                                value={password}
                                onChange={(event) => setPassword(event.target.value)}
                                placeholder="Enter your password"
                                required
                                minLength={8}
                                maxLength={72}
                            />
                            <button
                                type="button"
                                className="password-toggle"
                                aria-label={showPassword ? 'Hide password' : 'Show password'}
                                onClick={() => setShowPassword((prev) => !prev)}
                            >
                                {showPassword ? 'Hide' : 'Show'}
                            </button>
                        </div>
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
                        <div className="password-field">
                            <input
                                id="new-password"
                                type={showNewPassword ? 'text' : 'password'}
                                value={newPassword}
                                onChange={(event) => setNewPassword(event.target.value)}
                                placeholder="At least 8 characters"
                                required
                                minLength={8}
                                maxLength={72}
                            />
                            <button
                                type="button"
                                className="password-toggle"
                                aria-label={showNewPassword ? 'Hide password' : 'Show password'}
                                onClick={() => setShowNewPassword((prev) => !prev)}
                            >
                                {showNewPassword ? 'Hide' : 'Show'}
                            </button>
                        </div>
                    </>
                )}

                {notice && (
                    <p role="status" className="alert-banner success">
                        {notice}
                    </p>
                )}

                {error && (
                    <p role="alert" className="alert-banner error">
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
          {(mode === 'login' || mode === 'register') && (
            <button
              className="secondary-button"
              type="button"
              disabled={loading}
              onClick={() => void handleDemoLogin()}
            >
              Try Live Demo
            </button>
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
