import { useEffect, useState } from 'react'
import type { FormEvent } from 'react'

import VerificationReportPanel from './components/VerificationReportPanel'
import { fetchHealth, type HealthResponse } from './services/health'
import {
  login,
  register,
  getCurrentUser,
  logout,
  type User,
} from './services/auth'
import {
  createInvestigation,
  getInvestigations,
  getInvestigationReport,
  runInvestigation,
  runInvestigationWithPdf,
  type Investigation,
  type InvestigationCategory,
  type ResearchDepth,
  type VerificationReport,
} from './services/investigations'

const examples = [
  'Does intermittent fasting improve cardiovascular health?',
  'Are electric vehicles better for the environment?',
  'How reliable are current AI coding benchmarks?',
]

export default function App() {
  // Backend health
  const [health, setHealth] = useState<HealthResponse | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [checking, setChecking] = useState(true)

  // Authentication
  const [user, setUser] = useState<User | null>(null)
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [name, setName] = useState('')
  const [authMode, setAuthMode] = useState<'login' | 'register'>('login')
  const [authError, setAuthError] = useState<string | null>(null)
  const [authLoading, setAuthLoading] = useState(false)

  // Investigation
  const [question, setQuestion] = useState('')
  const [investigations, setInvestigations] = useState<Investigation[]>([])
  const [category, setCategory] =
      useState<InvestigationCategory>('GENERAL')
  const [researchDepth, setResearchDepth] =
      useState<ResearchDepth>('STANDARD')
  const [submitting, setSubmitting] = useState(false)
  const [investigationError, setInvestigationError] =
      useState<string | null>(null)
  const [successMessage, setSuccessMessage] =
      useState<string | null>(null)

  // Research runner & report
  const [activeReport, setActiveReport] = useState<VerificationReport | null>(null)
  const [runningId, setRunningId] = useState<number | null>(null)
  const [reportError, setReportError] = useState<string | null>(null)

  // Check backend availability
  async function checkBackend() {
    setChecking(true)
    setError(null)

    try {
      const result = await fetchHealth()
      setHealth(result)
    } catch (err) {
      setHealth(null)
      setError(
          err instanceof Error
              ? err.message
              : 'Unable to contact backend',
      )
    } finally {
      setChecking(false)
    }
  }

  // Load investigations belonging to the logged-in user
  async function loadInvestigations() {
    try {
      const data = await getInvestigations()
      setInvestigations(data)
      setInvestigationError(null)
    } catch (err) {
      setInvestigationError(
          err instanceof Error
              ? err.message
              : 'Unable to load investigations',
      )
    }
  }

  // Restore an existing login session after page refresh
  async function restoreSession() {
    try {
      const currentUser = await getCurrentUser()
      setUser(currentUser)
      await loadInvestigations()
    } catch {
      setUser(null)
      setInvestigations([])
    }
  }

  // Login or register
  async function handleAuthentication(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()

    setAuthLoading(true)
    setAuthError(null)

    try {
      if (authMode === 'register') {
        await register({
          name: name.trim(),
          email: email.trim(),
          password,
        })
      }

      await login({
        email: email.trim(),
        password,
      })

      const currentUser = await getCurrentUser()

      setUser(currentUser)
      setPassword('')
      setAuthError(null)

      await loadInvestigations()
    } catch (err) {
      setAuthError(
          err instanceof Error
              ? err.message
              : 'Authentication failed',
      )
    } finally {
      setAuthLoading(false)
    }
  }

  // Logout
  async function handleLogout() {
    setAuthError(null)

    try {
      await logout()

      setUser(null)
      setInvestigations([])
      setQuestion('')
      setSuccessMessage(null)
      setInvestigationError(null)
      setActiveReport(null)
      setRunningId(null)
      setReportError(null)
    } catch (err) {
      setAuthError(
          err instanceof Error
              ? err.message
              : 'Logout failed',
      )
    }
  }

  // Create an investigation
  async function handleCreateInvestigation() {
    if (!question.trim()) {
      return
    }

    setSubmitting(true)
    setInvestigationError(null)
    setSuccessMessage(null)

    try {
      const created = await createInvestigation({
        title: question.trim().slice(0, 200),
        question: question.trim(),
        category,
        researchDepth,
      })

      setInvestigations((current) => [created, ...current])
      setQuestion('')

      setSuccessMessage(
          `Investigation #${created.id} was created. Click "Run research" or "Verify against PDF" below.`,
      )
    } catch (err) {
      setInvestigationError(
          err instanceof Error
              ? err.message
              : 'Unable to create investigation',
      )
    } finally {
      setSubmitting(false)
    }
  }

  // Run real research & AI evidence analysis
  async function handleRunInvestigation(id: number) {
    setRunningId(id)
    setReportError(null)

    try {
      const report = await runInvestigation(id)
      setActiveReport(report)
      await loadInvestigations()
    } catch (err) {
      setReportError(
          err instanceof Error
              ? err.message
              : 'Unable to run investigation',
      )
    } finally {
      setRunningId(null)
    }
  }

  // Verify claim against an uploaded text-based PDF
  async function handleRunWithPdf(id: number, file: File | undefined) {
    if (!file) {
      return
    }

    setRunningId(id)
    setReportError(null)

    try {
      const report = await runInvestigationWithPdf(id, file)
      setActiveReport(report)
      await loadInvestigations()
    } catch (err) {
      setReportError(
          err instanceof Error
              ? err.message
              : 'Unable to verify PDF document',
      )
    } finally {
      setRunningId(null)
    }
  }

  // Load saved verification report
  async function handleViewReport(id: number) {
    setReportError(null)

    try {
      const report = await getInvestigationReport(id)
      setActiveReport(report)
    } catch (err) {
      setReportError(
          err instanceof Error
              ? err.message
              : 'No saved report found yet',
      )
    }
  }

  // Initial health and session checks
  useEffect(() => {
    void checkBackend()
    void restoreSession()
  }, [])

  return (
      <main className="app-shell">
        <aside className="sidebar">
          <a className="brand" href="/" aria-label="TruthTrack home">
            <span className="brand-symbol">T</span>
            <span>truthtrack</span>
          </a>

          <div className="workspace-label">WORKSPACE</div>

          <nav className="side-nav" aria-label="Main navigation">
            <a className="nav-item active" href="#overview">
              <span className="nav-icon">⌂</span>
              Overview
            </a>

            <a className="nav-item" href="#investigate">
              <span className="nav-icon">⌕</span>
              Investigate
            </a>

            <a className="nav-item" href="#recent">
              <span className="nav-icon">▤</span>
              My investigations
            </a>

            <a className="nav-item" href="#sources">
              <span className="nav-icon">◈</span>
              Source library
            </a>
          </nav>

          <div className="sidebar-bottom">
            <div className="sidebar-note">
              <span className="note-indicator" />
              Evidence first. Always.
            </div>

            <div className="profile">
              <div className="profile-avatar">
                {user ? user.name.slice(0, 2).toUpperCase() : 'TT'}
              </div>

              <div>
                <strong>
                  {user ? user.name : 'Research workspace'}
                </strong>
                <span>
                {user ? user.email : 'Local development'}
              </span>
              </div>
            </div>
          </div>
        </aside>

        <section className="main-area" id="overview">
          <header className="topbar">
            <div className="breadcrumb">
              Workspace <span>/</span> Overview
            </div>

            <div className="topbar-right">
            <span className="environment-tag">
              LOCAL ENVIRONMENT
            </span>

              <div
                  className={`connection-indicator ${
                      health ? 'connected' : 'disconnected'
                  }`}
              >
                <span />
                {checking
                    ? 'Checking connection'
                    : health
                        ? 'System operational'
                        : 'Backend offline'}
              </div>

              {user && (
                  <button
                      className="secondary-button"
                      type="button"
                      onClick={() => void handleLogout()}
                  >
                    Log out
                  </button>
              )}
            </div>
          </header>

          <div className="page-content">
            <section className="welcome-section">
              <div className="eyebrow">
                <span className="eyebrow-line" />
                THE EVIDENCE INTELLIGENCE WORKSPACE
              </div>

              <h1>
                Before you believe it,
                <br />
                <span>look into it.</span>
              </h1>

              <p className="welcome-description">
                Investigate claims, examine original sources, and
                understand what the evidence actually says. Not just
                what the internet says.
              </p>
            </section>

            {!user ? (
                <section className="investigation-panel" id="investigate">
                  <div className="panel-heading">
                    <div>
                  <span className="section-kicker">
                    {authMode === 'login' ? 'WELCOME BACK' : 'CREATE ACCOUNT'}
                  </span>

                      <h2>
                        {authMode === 'login'
                            ? 'Sign in to TruthTrack'
                            : 'Create your workspace'}
                      </h2>

                      <p>
                        {authMode === 'login'
                            ? 'Sign in to access your research workspace.'
                            : 'Register to start saving your investigations.'}
                      </p>
                    </div>

                    <span className="panel-mark">01</span>
                  </div>

                  <form onSubmit={handleAuthentication}>
                    {authMode === 'register' && (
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

                    {authError && (
                        <p role="alert">{authError}</p>
                    )}

                    <div className="investigation-actions">
                      <button
                          className="start-button"
                          type="submit"
                          disabled={authLoading}
                      >
                        {authLoading
                            ? 'Please wait...'
                            : authMode === 'login'
                                ? 'Sign in'
                                : 'Create account'}
                        <span>↗</span>
                      </button>
                    </div>
                  </form>

                  <div className="examples">
                <span className="examples-label">
                  {authMode === 'login'
                      ? 'NEW TO TRUTHTRACK?'
                      : 'ALREADY REGISTERED?'}
                </span>

                    <button
                        className="example-chip"
                        type="button"
                        onClick={() => {
                          setAuthMode(
                              authMode === 'login' ? 'register' : 'login',
                          )
                          setAuthError(null)
                        }}
                    >
                      {authMode === 'login'
                          ? 'Create an account'
                          : 'Sign in instead'}
                    </button>
                  </div>
                </section>
            ) : (
                <>
                  <section className="investigation-panel" id="investigate">
                    <div className="panel-heading">
                      <div>
                    <span className="section-kicker">
                      NEW INVESTIGATION
                    </span>

                        <h2>What would you like to verify?</h2>

                        <p>
                          Start with a claim or question, then verify it
                          against live web/scientific sources or an uploaded PDF.
                        </p>
                      </div>

                      <span className="panel-mark">01</span>
                    </div>

                    <label
                        className="question-label"
                        htmlFor="research-question"
                    >
                      YOUR RESEARCH QUESTION
                    </label>

                    <textarea
                        id="research-question"
                        value={question}
                        onChange={(event) => setQuestion(event.target.value)}
                        placeholder="Enter a claim, question, or something you've come across..."
                        rows={3}
                        maxLength={10000}
                    />

                    <label className="question-label" htmlFor="category">
                      INVESTIGATION CATEGORY
                    </label>

                    <select
                        id="category"
                        value={category}
                        onChange={(event) =>
                            setCategory(event.target.value as InvestigationCategory)
                        }
                    >
                      <option value="GENERAL">General</option>
                      <option value="MEDICAL">Medical</option>
                      <option value="SCIENCE">Science</option>
                      <option value="TECHNOLOGY">Technology</option>
                      <option value="HISTORY">History</option>
                      <option value="BUSINESS">Business</option>
                      <option value="GOVERNMENT">Government</option>
                      <option value="CURRENT_EVENTS">Current events</option>
                      <option value="OTHER">Other</option>
                    </select>

                    <label className="question-label" htmlFor="research-depth">
                      RESEARCH DEPTH
                    </label>

                    <select
                        id="research-depth"
                        value={researchDepth}
                        onChange={(event) =>
                            setResearchDepth(event.target.value as ResearchDepth)
                        }
                    >
                      <option value="QUICK">Quick</option>
                      <option value="STANDARD">Standard</option>
                      <option value="DEEP">Deep</option>
                    </select>

                    <div className="investigation-actions">
                  <span className="input-hint">
                    Be specific. Clear questions lead to better
                    investigations.
                  </span>

                      <button
                          className="start-button"
                          type="button"
                          disabled={!question.trim() || submitting}
                          onClick={() => void handleCreateInvestigation()}
                      >
                        {submitting
                            ? 'Creating...'
                            : 'Prepare investigation'}
                        <span>↗</span>
                      </button>
                    </div>

                    {investigationError && (
                        <p role="alert">{investigationError}</p>
                    )}

                    {successMessage && (
                        <p role="status">{successMessage}</p>
                    )}

                    <div className="examples">
                      <span className="examples-label">NEED AN IDEA?</span>

                      {examples.map((example) => (
                          <button
                              type="button"
                              className="example-chip"
                              key={example}
                              onClick={() => setQuestion(example)}
                          >
                            {example}
                          </button>
                      ))}
                    </div>
                  </section>

                  {reportError && (
                      <section className="investigation-panel">
                        <p role="alert">{reportError}</p>
                      </section>
                  )}

                  {activeReport && (
                      <VerificationReportPanel
                          report={activeReport}
                          onClose={() => setActiveReport(null)}
                      />
                  )}

                  <section className="investigation-panel" id="recent">
                    <div className="panel-heading">
                      <div>
                    <span className="section-kicker">
                      YOUR WORKSPACE
                    </span>

                        <h2>My investigations</h2>

                        <p>
                          Your saved investigation records.
                        </p>
                      </div>

                      <span className="panel-mark">
                    {String(investigations.length).padStart(2, '0')}
                  </span>
                    </div>

                    {investigations.length === 0 ? (
                        <p>
                          No investigations yet. Submit a research question
                          to create your first one.
                        </p>
                    ) : (
                        <div style={{ display: 'grid', gap: '0.75rem' }}>
                          {investigations.map((item) => (
                              <article
                                  className="principle-card"
                                  key={item.id}
                              >
                        <span className="principle-number">
                          INVESTIGATION #{item.id}
                        </span>

                                <h3>{item.title}</h3>

                                <p>{item.question}</p>

                                <p>
                                  Category: {item.category} · Depth:{' '}
                                  {item.researchDepth} · Status: {item.status}
                                </p>

                                <p>
                                  Created:{' '}
                                  {new Date(item.createdAt).toLocaleString()}
                                </p>

                                <div
                                    style={{
                                      display: 'flex',
                                      gap: '0.75rem',
                                      flexWrap: 'wrap',
                                      marginTop: '0.75rem',
                                    }}
                                >
                                  <button
                                      className="start-button"
                                      type="button"
                                      disabled={runningId !== null}
                                      onClick={() => void handleRunInvestigation(item.id)}
                                  >
                                    {runningId === item.id
                                        ? 'Researching with Ollama...'
                                        : item.status === 'COMPLETED'
                                            ? 'Re-run research'
                                            : 'Run research'}
                                    <span>↗</span>
                                  </button>

                                  <label
                                      className="secondary-button"
                                      style={{
                                        cursor: runningId !== null ? 'not-allowed' : 'pointer',
                                        opacity: runningId !== null ? 0.6 : 1,
                                      }}
                                  >
                                    Verify against PDF
                                    <input
                                        type="file"
                                        accept=".pdf,application/pdf"
                                        disabled={runningId !== null}
                                        style={{ display: 'none' }}
                                        onChange={(event) => {
                                          const file = event.target.files?.[0]
                                          event.target.value = ''
                                          void handleRunWithPdf(item.id, file)
                                        }}
                                    />
                                  </label>

                                  {item.status === 'COMPLETED' && (
                                      <button
                                          className="secondary-button"
                                          type="button"
                                          onClick={() => void handleViewReport(item.id)}
                                      >
                                        View report
                                      </button>
                                  )}
                                </div>
                              </article>
                          ))}
                        </div>
                    )}
                  </section>
                </>
            )}

            <section className="principles-section" id="sources">
              <div className="section-title-row">
                <div>
                  <span className="section-kicker">OUR APPROACH</span>
                  <h2>Trust the process, not the headline.</h2>
                </div>

                <span className="small-caption">
                HOW TRUTHTRACK WORKS
              </span>
              </div>

              <div className="principle-grid">
                <article className="principle-card">
                  <span className="principle-number">01 / TRACE</span>
                  <div className="principle-icon">↗</div>
                  <h3>Go to the source</h3>
                  <p>
                    Trace claims back to original publications,
                    documents, and reliable references.
                  </p>
                </article>

                <article className="principle-card">
                  <span className="principle-number">02 / COMPARE</span>
                  <div className="principle-icon">⇄</div>
                  <h3>Examine both sides</h3>
                  <p>
                    Compare supporting, contradicting, and inconclusive
                    evidence without hiding disagreement.
                  </p>
                </article>

                <article className="principle-card">
                <span className="principle-number">
                  03 / UNDERSTAND
                </span>
                  <div className="principle-icon">◎</div>
                  <h3>Make uncertainty visible</h3>
                  <p>
                    See limitations and evidence gaps instead of
                    receiving an unjustified confident verdict.
                  </p>
                </article>
              </div>
            </section>

            <section className="system-panel">
              <div>
                <span className="section-kicker">SYSTEM STATUS</span>
                <h2>Your research environment</h2>

                <p>
                  {health
                      ? `${health.application} is responding. Version ${health.version}.`
                      : error ||
                      'Checking the connection to the TruthTrack backend.'}
                </p>
              </div>

              <button
                  className="secondary-button"
                  type="button"
                  onClick={() => void checkBackend()}
                  disabled={checking}
              >
                {checking ? 'Checking...' : '↻ Check connection'}
              </button>
            </section>

            <footer className="page-footer">
              <span>TRUTHTRACK · INVESTIGATE. CORRELATE. VERIFY.</span>
              <span>PHASE 3 · MULTI-SOURCE &amp; PDF VERIFICATION</span>
            </footer>
          </div>
        </section>
      </main>
  )
}
