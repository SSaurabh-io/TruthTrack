import { useEffect, useMemo, useState } from 'react'

import AuthPanel from './components/AuthPanel'
import VerificationReportPanel from './components/VerificationReportPanel'
import { fetchHealth, type HealthResponse } from './services/health'
import { getCurrentUser, logout, type User } from './services/auth'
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
  'There are 29 states in India',
]

const WEB_STEPS = [
  'Generating targeted search queries',
  'Retrieving live web, Wikipedia & scientific sources',
  'Scoring passages & verifying verbatim quotes',
  'Synthesizing evidence-grounded verdict',
]

const PDF_STEPS = [
  'Extracting text & page structure from PDF',
  'Chunking passages with page citations',
  'Scoring passages & detecting contradictions',
  'Synthesizing document verification verdict',
]

function formatCategoryLabel(value: string): string {
  return value
      .toLowerCase()
      .split('_')
      .map((part) => part.charAt(0).toUpperCase() + part.slice(1))
      .join(' ')
}

export default function App() {
  const [theme, setTheme] = useState<'light' | 'dark'>(() => {
    try {
      const saved = window.localStorage.getItem('truthtrack-theme')
      if (saved === 'light' || saved === 'dark') {
        return saved
      }
    } catch {
      // ignore storage restrictions
    }
    const hour = new Date().getHours()
    return hour >= 19 || hour < 6 ? 'dark' : 'light'
  })

  const [health, setHealth] = useState<HealthResponse | null>(null)

  const [user, setUser] = useState<User | null>(null)

  const [question, setQuestion] = useState('')
  const [investigations, setInvestigations] = useState<Investigation[]>([])
  const [category, setCategory] = useState<InvestigationCategory>('GENERAL')
  const [researchDepth, setResearchDepth] = useState<ResearchDepth>('STANDARD')
  const [submitting, setSubmitting] = useState(false)
  const [investigationError, setInvestigationError] = useState<string | null>(null)
  const [successMessage, setSuccessMessage] = useState<string | null>(null)

  const [activeReport, setActiveReport] = useState<VerificationReport | null>(null)
  const [runningId, setRunningId] = useState<number | null>(null)
  const [runningMode, setRunningMode] = useState<'WEB' | 'PDF'>('WEB')
  const [runningStep, setRunningStep] = useState(0)
  const [reportError, setReportError] = useState<string | null>(null)

  const [searchQuery, setSearchQuery] = useState('')
  const [categoryFilter, setCategoryFilter] = useState<'ALL' | InvestigationCategory>('ALL')

  useEffect(() => {
    document.documentElement.dataset.theme = theme
  }, [theme])

  async function checkBackend(): Promise<boolean> {
    try {
      const result = await fetchHealth()
      setHealth(result)
      return true
    } catch {
      setHealth(null)
      return false
    }
  }

  async function loadInvestigations() {
    try {
      const data = await getInvestigations()
      setInvestigations(data)
      setInvestigationError(null)
    } catch (err) {
      setInvestigationError(
          err instanceof Error ? err.message : 'Unable to load investigations',
      )
    }
  }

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

  async function handleLogout() {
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
      setSearchQuery('')
      setCategoryFilter('ALL')
    } catch (err) {
      setInvestigationError(
          err instanceof Error ? err.message : 'Logout failed',
      )
    }
  }

  async function handleCreateInvestigation() {
    if (!question.trim() || submitting || runningId !== null) {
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
      setSubmitting(false)
      await handleRunInvestigation(created.id)
    } catch (err) {
      setInvestigationError(
        err instanceof Error ? err.message : 'Unable to start investigation',
      )
      setSubmitting(false)
    }
  }

  async function handleCreateAndRunPdf(file: File | undefined) {
    if (!file || !question.trim() || submitting || runningId !== null) {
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
      setSubmitting(false)
      await handleRunWithPdf(created.id, file)
    } catch (err) {
      setInvestigationError(
        err instanceof Error ? err.message : 'Unable to start PDF verification',
      )
      setSubmitting(false)
    }
  }

  async function handleRunInvestigation(id: number) {
    setRunningMode('WEB')
    setRunningStep(0)
    setRunningId(id)
    setReportError(null)

    try {
      const report = await runInvestigation(id)
      setActiveReport(report)
      setInvestigations((current) =>
        current.map((item) =>
          item.id === id ? { ...item, status: 'COMPLETED' } : item,
        ),
      )
    } catch (err) {
      setReportError(
        err instanceof Error ? err.message : 'Unable to run investigation',
      )
    } finally {
      setRunningId(null)
    }
  }

  async function handleRunWithPdf(id: number, file: File | undefined) {
    if (!file) {
      return
    }

    setRunningMode('PDF')
    setRunningStep(0)
    setRunningId(id)
    setReportError(null)

    try {
      const report = await runInvestigationWithPdf(id, file)
      setActiveReport(report)
      setInvestigations((current) =>
        current.map((item) =>
          item.id === id ? { ...item, status: 'COMPLETED' } : item,
        ),
      )
    } catch (err) {
      setReportError(
        err instanceof Error ? err.message : 'Unable to verify PDF document',
      )
    } finally {
      setRunningId(null)
    }
  }

  async function handleViewReport(id: number) {
    setReportError(null)
    try {
      const report = await getInvestigationReport(id)
      setActiveReport(report)
    } catch (err) {
      setReportError(
          err instanceof Error ? err.message : 'No saved report found yet',
      )
    }
  }

  useEffect(() => {
    void checkBackend()
    void restoreSession()
  }, [])

  useEffect(() => {
    if (health) {
      return
    }
    const retryTimer = window.setInterval(() => {
      void checkBackend().then((online) => {
        if (online) {
          void restoreSession()
        }
      })
    }, 6000)
    return () => window.clearInterval(retryTimer)
  }, [health])

  useEffect(() => {
    if (runningId === null) {
      setRunningStep(0)
      return
    }
    const timer = window.setInterval(() => {
      setRunningStep((current) => (current < 3 ? current + 1 : 3))
    }, 2400)
    return () => window.clearInterval(timer)
  }, [runningId])

  useEffect(() => {
    if (activeReport) {
      document
          .getElementById('report-panel')
          ?.scrollIntoView({ behavior: 'smooth', block: 'start' })
    }
  }, [activeReport])

  const stats = useMemo(() => {
    const completed = investigations.filter((i) => i.status === 'COMPLETED').length
    const sciMed = investigations.filter(
        (i) => i.category === 'MEDICAL' || i.category === 'SCIENCE',
    ).length
    return {
      total: investigations.length,
      completed,
      sciMed,
    }
  }, [investigations])

  const availableCategories = useMemo(() => {
    const unique = new Set<InvestigationCategory>()
    for (const item of investigations) {
      unique.add(item.category)
    }
    return Array.from(unique)
  }, [investigations])

  const filteredInvestigations = useMemo(() => {
    const needle = searchQuery.trim().toLowerCase()
    return investigations.filter((item) => {
      if (categoryFilter !== 'ALL' && item.category !== categoryFilter) {
        return false
      }
      if (!needle) {
        return true
      }
      return (
          item.title.toLowerCase().includes(needle) ||
          item.question.toLowerCase().includes(needle) ||
          String(item.id).includes(needle)
      )
    })
  }, [investigations, searchQuery, categoryFilter])

  const activeSteps = runningMode === 'PDF' ? PDF_STEPS : WEB_STEPS
  const runningItem = runningId !== null
      ? investigations.find((item) => item.id === runningId) ?? null
      : null

  return (
      <main className="app-shell">
        <aside className="sidebar">
          <a className="brand" href="/" aria-label="TruthTrack home">
            <span className="brand-symbol">T</span>
            <span>TruthTrack</span>
          </a>

          <div className="workspace-label">WORKSPACE</div>

          <nav className="side-nav" aria-label="Main navigation">
            <a className="nav-item active" href="#investigate">
              <span className="nav-icon">⌕</span>
              <span>Investigate</span>
            </a>

            <a className="nav-item" href="#recent">
              <span className="nav-icon">▤</span>
              <span style={{ flex: 1 }}>My investigations</span>
              {user && investigations.length > 0 && (
                  <span className="nav-count">{investigations.length}</span>
              )}
            </a>
          </nav>

          <div className="sidebar-bottom">
            <div className="sidebar-note">
              <span className="note-indicator" />
              Evidence before conclusions.
            </div>

            <div className="profile">
              <div className="profile-avatar">
                {user ? user.name.slice(0, 2).toUpperCase() : 'TT'}
              </div>

              <div>
                <strong>{user ? user.name : 'Not signed in'}</strong>
                <span>{user ? user.email : 'Sign in to save reports'}</span>
              </div>
            </div>
          </div>
        </aside>

        <section className="main-area" id="overview">
          <header className="topbar">
            <div className="breadcrumb">
              TruthTrack <span>/</span> {user ? 'Research desk' : 'Sign in'}
            </div>

            <div className="topbar-right">

<button
                  className="secondary-button"
                  type="button"
                  aria-label="Toggle color theme"
                  onClick={() =>
                      setTheme((current) => {
                        const next = current === 'light' ? 'dark' : 'light'
                        try {
                          window.localStorage.setItem('truthtrack-theme', next)
                        } catch {
                          // ignore storage restrictions
                        }
                        return next
                      })
                  }
              >
                {theme === 'light' ? '☾ Night' : '☀ Day'}
              </button>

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
            {!user ? (
                <>
                  <section className="welcome-section">
                    <div className="eyebrow">
                      <span className="eyebrow-line" />
                      EVIDENCE VERIFICATION
                    </div>

                    <h1>Verify claims against real sources, not guesswork.</h1>

                    <p className="welcome-description">
                      Check claims across live web sources, peer-reviewed studies,
                      clinical trials, or your own PDF documents—with traceable
                      quotes and clear uncertainty.
                    </p>
                  </section>

                  <AuthPanel
                      onAuthenticated={async (authenticatedUser) => {
                        setUser(authenticatedUser)
                        await loadInvestigations()
                      }}
                  />
                </>
            ) : (
                <>
                  <section className="metrics-strip" aria-label="Workspace overview">
                    <div className="metric-cell">
                      <span className="metric-label">Saved claims</span>
                      <strong className="metric-value">{stats.total}</strong>
                    </div>
                    <div className="metric-cell">
                      <span className="metric-label">Verified reports</span>
                      <strong className="metric-value">{stats.completed}</strong>
                    </div>
                    <div className="metric-cell">
                      <span className="metric-label">Medical &amp; science</span>
                      <strong className="metric-value">{stats.sciMed}</strong>
                    </div>
                  </section>

                  <section className="investigation-panel" id="investigate">
                    <div className="panel-heading">
                      <div>
                        <span className="section-kicker">NEW INVESTIGATION</span>
                        <h2>What claim would you like to check?</h2>
                        <p>
                          Enter a statement or question, then verify it against live
                          sources or upload a PDF document.
                        </p>
                      </div>
                    </div>

                    <label className="question-label" htmlFor="research-question">
                      CLAIM OR QUESTION
                    </label>

                    <textarea
                        id="research-question"
                        value={question}
                        onChange={(event) => setQuestion(event.target.value)}
                        onKeyDown={(event) => {
                          if ((event.metaKey || event.ctrlKey) && event.key === 'Enter') {
                            event.preventDefault()
                            if (question.trim() && !submitting) {
                              void handleCreateInvestigation()
                            }
                          }
                        }}
                        placeholder="e.g., Does drinking coffee increase the risk of heart disease?"
                        rows={3}
                        maxLength={10000}
                    />

                    <div className="form-row">
                      <div>
                        <label className="question-label" htmlFor="category">
                          CATEGORY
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
                      </div>

                      <div>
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
                      </div>
                    </div>

                    <div className="investigation-actions">
                  <span className="input-hint">
                Specific claims produce sharper citations · Press ⌘/Ctrl + Enter to run
              </span>

              <div style={{ display: 'flex', gap: '0.6rem', alignItems: 'center', flexWrap: 'wrap' }}>
                <label
                  className="secondary-button"
                  style={{
                    cursor: !question.trim() || submitting || runningId !== null ? 'not-allowed' : 'pointer',
                    opacity: !question.trim() || submitting || runningId !== null ? 0.55 : 1,
                    display: 'inline-flex',
                    alignItems: 'center',
                    margin: 0,
                  }}
                >
                  Run against PDF
                  <input
                    type="file"
                    accept="application/pdf,.pdf"
                    disabled={!question.trim() || submitting || runningId !== null}
                    style={{ display: 'none' }}
                    onChange={(event) => {
                      const file = event.target.files?.[0]
                      event.target.value = ''
                      void handleCreateAndRunPdf(file)
                    }}
                  />
                </label>

                <button
                  className="start-button"
                  type="button"
                  disabled={!question.trim() || submitting || runningId !== null}
                  onClick={() => void handleCreateInvestigation()}
                >
                  {submitting ? 'Starting...' : 'Run research'}
                </button>
              </div>
            </div>

            {investigationError && (
                        <p role="alert" className="alert-banner error">
                          {investigationError}
                        </p>
                    )}

                    {successMessage && (
                        <p role="status" className="alert-banner success">
                          {successMessage}
                        </p>
                    )}

                    <div className="examples">
                      <span className="examples-label">SAMPLE CLAIMS</span>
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

                  {runningId !== null && (
                      <section className="progress-panel" aria-live="polite">
                        <div className="progress-header">
                          <span className="pulse-dot" />
                          <strong>
                            {runningMode === 'PDF'
                                ? 'Verifying PDF document'
                                : 'Running live evidence research'}
                            {runningItem ? ` · #${runningItem.id}` : ''}
                          </strong>
                        </div>
                        {runningItem && (
                            <p className="progress-claim">{runningItem.title}</p>
                        )}
                        <ol className="progress-steps">
                          {activeSteps.map((label, index) => (
                              <li
                                  key={label}
                                  className={
                                    index < runningStep
                                        ? 'done'
                                        : index === runningStep
                                            ? 'current'
                                            : ''
                                  }
                              >
                                <span className="step-index">{index + 1}</span>
                                <span>{label}</span>
                              </li>
                          ))}
                        </ol>
                      </section>
                  )}

                  {reportError && (
                      <section className="investigation-panel">
                        <p role="alert" className="alert-banner error" style={{ marginTop: 0 }}>
                          {reportError}
                        </p>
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
                        <span className="section-kicker">HISTORY</span>
                        <h2>My investigations</h2>
                        <p>
                          {investigations.length === 0
                              ? 'Your verified claims and reports will appear here.'
                              : `${filteredInvestigations.length} of ${investigations.length} saved investigation${investigations.length === 1 ? '' : 's'}`}
                        </p>
                      </div>
                    </div>

                    {investigations.length > 0 && (
                        <div className="filter-toolbar">
                          <input
                              type="text"
                              className="search-input"
                              value={searchQuery}
                              onChange={(event) => setSearchQuery(event.target.value)}
                              placeholder="Search claims or #ID…"
                              aria-label="Search investigations"
                          />

                          <div className="filter-pills" role="group" aria-label="Filter by category">
                            <button
                                type="button"
                                className={`filter-pill ${categoryFilter === 'ALL' ? 'active' : ''}`}
                                onClick={() => setCategoryFilter('ALL')}
                            >
                              All
                            </button>
                            {availableCategories.map((cat) => (
                                <button
                                    type="button"
                                    key={cat}
                                    className={`filter-pill ${categoryFilter === cat ? 'active' : ''}`}
                                    onClick={() => setCategoryFilter(cat)}
                                >
                                  {formatCategoryLabel(cat)}
                                </button>
                            ))}
                          </div>
                        </div>
                    )}

                    {investigations.length === 0 ? (
                        <p style={{ color: 'var(--text-muted)', fontSize: '13.5px' }}>
                          No investigations yet. Create one above to get started.
                        </p>
                    ) : filteredInvestigations.length === 0 ? (
                        <p style={{ color: 'var(--text-muted)', fontSize: '13.5px' }}>
                          No investigations match your search or category filter.
                        </p>
                    ) : (
                        <div style={{ display: 'grid', gap: '12px' }}>
                          {filteredInvestigations.map((item) => {
                            const isOpen = activeReport?.investigationId === item.id
                            return (
                                <article
                                    className={`principle-card ${isOpen ? 'active-dossier' : ''}`}
                                    key={item.id}
                                >
                                  <div className="inv-card-header">
                            <span className="principle-number">
                              #{item.id} · {item.category} · {item.researchDepth}
                            </span>
                                    <span
                                        className={`status-pill ${
                                            item.status === 'COMPLETED'
                                                ? 'completed'
                                                : item.status === 'FAILED'
                                                    ? 'failed'
                                                    : ''
                                        }`}
                                    >
                              {item.status}
                            </span>
                                  </div>

                                  <h3>{item.title}</h3>

                                  <p style={{ fontSize: '12px', color: 'var(--text-muted)' }}>
                                    {new Date(item.createdAt).toLocaleString()}
                                  </p>

                                  <div
                                      style={{
                                        display: 'flex',
                                        gap: '8px',
                                        flexWrap: 'wrap',
                                        marginTop: '12px',
                                      }}
                                  >
                                    <button
                                        className="start-button"
                                        type="button"
                                        disabled={runningId !== null}
                                        onClick={() => void handleRunInvestigation(item.id)}
                                    >
                                      {runningId === item.id
                                          ? 'Verifying…'
                                          : item.status === 'COMPLETED'
                                              ? 'Re-run research'
                                              : 'Run research'}
                                    </button>

                                    <label
                                        className="secondary-button"
                                        style={{
                                          cursor: runningId !== null ? 'not-allowed' : 'pointer',
                                          opacity: runningId !== null ? 0.5 : 1,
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
                                          {isOpen ? 'Viewing report' : 'View report'}
                                        </button>
                                    )}
                                  </div>
                                </article>
                            )
                          })}
                        </div>
                    )}
                  </section>
                </>
            )}

            <footer className="page-footer">
              <span>TruthTrack</span>
              <span>Evidence-first claim verification</span>
            </footer>
          </div>
        </section>
      </main>
  )
}
