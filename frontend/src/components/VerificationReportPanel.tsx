import { useEffect, useState } from 'react'
import type {
    EvidenceCitation,
    VerificationReport,
} from '../services/investigations'

type Props = {
    report: VerificationReport
    onClose: () => void
}

type ReportTab = 'ALL' | 'SUPPORTING' | 'CONTRADICTING' | 'SOURCES'

function verdictClass(verdict: VerificationReport['verdict']): string {
    switch (verdict) {
        case 'SUPPORTED':
            return 'verdict-badge supported'
        case 'CONTRADICTED':
            return 'verdict-badge contradicted'
        case 'PARTIALLY_SUPPORTED':
        case 'MIXED_EVIDENCE':
            return 'verdict-badge mixed'
        default:
            return 'verdict-badge insufficient'
    }
}

function buildMarkdownReport(report: VerificationReport): string {
    const lines: string[] = [
        `# TruthTrack Verification Report (#${report.investigationId})`,
        '',
        `**Question / Claim:** ${report.question}`,
        `**Verdict:** ${report.verdict.replace(/_/g, ' ')}`,
        `**Model:** ${report.model}`,
        `**Generated:** ${new Date(report.generatedAt).toISOString()}`,
        '',
    ]

    if (report.medicalDisclaimer) {
        lines.push(`> **${report.medicalDisclaimer}**`, '')
    }

    lines.push('## Summary', report.summary, '')

    if (report.explanation) {
        lines.push('## Explanation', report.explanation, '')
    }

    const contradictions = report.contradictions ?? []
    if (contradictions.length > 0) {
        lines.push(`## Detected Contradictions (${contradictions.length})`)
        for (const c of contradictions) {
            lines.push(`- ${c.explanation}`)
        }
        lines.push('')
    }

    const appendGroup = (heading: string, items: EvidenceCitation[]) => {
        lines.push(`## ${heading} (${items.length})`)
        if (items.length === 0) {
            lines.push('_None._', '')
            return
        }
        for (const item of items) {
            const pageTag = item.pageNumber != null ? ` · Page ${item.pageNumber}` : ''
            lines.push(
                `- **${item.sourceTitle}** (${item.publisher}${pageTag} · Relevance ${Math.round(item.relevance * 100)}%) — ${item.sourceUrl}`,
            )
            if (item.quote) {
                lines.push(`  - Verified quote: "${item.quote}"`)
            }
            if (item.reasoning) {
                lines.push(`  - Analysis: ${item.reasoning}`)
            }
        }
        lines.push('')
    }

    appendGroup('Supporting Evidence', report.supportingEvidence)
    appendGroup('Contradicting Evidence', report.contradictingEvidence)
    if (report.neutralEvidence.length > 0) {
        appendGroup('Neutral / Contextual Evidence', report.neutralEvidence)
    }

    lines.push('## Uncertainty & Missing Information', report.uncertaintyAndMissingInfo, '')

    lines.push(`## Retrieved Sources (${report.sources.length})`)
    for (const src of report.sources) {
        lines.push(`- [${src.title}](${src.url}) — ${src.publisher} (${src.provider})`)
    }
    lines.push('')

    if (report.queries.length > 0) {
        lines.push(`**Search queries used:** ${report.queries.join(' · ')}`)
    }

    return lines.join('\n')
}

function downloadMarkdownReport(report: VerificationReport) {
    const markdown = buildMarkdownReport(report)
    const blob = new Blob([markdown], { type: 'text/markdown;charset=utf-8' })
    const url = URL.createObjectURL(blob)
    const link = document.createElement('a')
    link.href = url
    link.download = `truthtrack-report-${report.investigationId}.md`
    document.body.appendChild(link)
    link.click()
    document.body.removeChild(link)
    URL.revokeObjectURL(url)
}

function EvidenceGroup({
                           title,
                           items,
                           emptyText,
                       }: {
    title: string
    items: EvidenceCitation[]
    emptyText: string
}) {
    return (
        <div style={{ marginTop: '1.4rem' }}>
            <h3 className="report-heading">
                {title} ({items.length})
            </h3>
            {items.length === 0 ? (
                <p className="report-muted">{emptyText}</p>
            ) : (
                <div style={{ display: 'grid', gap: '0.85rem' }}>
                    {items.map((item) => (
                        <article
                            key={item.passageId}
                            className="principle-card"
                            style={{ margin: 0 }}
                        >
                            <div
                                style={{
                                    display: 'flex',
                                    justifyContent: 'space-between',
                                    gap: '0.75rem',
                                    flexWrap: 'wrap',
                                    marginBottom: '0.6rem',
                                }}
                            >
                                {item.sourceUrl.startsWith('http') ? (
                                    <a
                                        href={item.sourceUrl}
                                        target="_blank"
                                        rel="noreferrer"
                                        className="report-link"
                                    >
                                        {item.sourceTitle} ({item.publisher}) ↗
                                    </a>
                                ) : (
                                    <strong className="report-link">
                                        {item.sourceTitle} ({item.publisher})
                                    </strong>
                                )}
                                <span className="report-meta">
                  Relevance: {Math.round(item.relevance * 100)}%
                                    {item.pageNumber != null ? ` · Page ${item.pageNumber}` : ''}
                                    {` · Passage #${item.passageId}`}
                </span>
                            </div>

                            {item.quote && (
                                <p className="report-quote">
                                    <strong>Verified quote:</strong> “{item.quote}”
                                </p>
                            )}

                            <p className="report-passage">“{item.passageText}”</p>

                            {item.reasoning && (
                                <p className="report-body">
                                    <strong>Analysis:</strong> {item.reasoning}
                                </p>
                            )}
                        </article>
                    ))}
                </div>
            )}
        </div>
    )
}

export default function VerificationReportPanel({ report, onClose }: Props) {
    const [activeTab, setActiveTab] = useState<ReportTab>('ALL')
    const [copied, setCopied] = useState(false)

    useEffect(() => {
        setActiveTab('ALL')
        setCopied(false)
    }, [report.investigationId])

    const contradictions = report.contradictions ?? []
    const supportCount = report.supportingEvidence.length
    const contradictCount = report.contradictingEvidence.length
    const neutralCount = report.neutralEvidence.length
    const totalEvidence = supportCount + contradictCount + neutralCount

    async function handleCopySummary() {
        const text = [
            `Claim: ${report.question}`,
            `Verdict: ${report.verdict.replace(/_/g, ' ')}`,
            `Summary: ${report.summary}`,
            `Sources: ${report.sources.length} retrieved (${report.model})`,
        ].join('\n')

        try {
            await navigator.clipboard.writeText(text)
            setCopied(true)
            window.setTimeout(() => setCopied(false), 2000)
        } catch {
            setCopied(false)
        }
    }

    return (
        <section className="investigation-panel" id="report-panel">
            <div className="panel-heading">
                <div>
          <span className="section-kicker">
            VERIFICATION REPORT · INVESTIGATION #{report.investigationId}
          </span>
                    <h2>{report.question}</h2>
                </div>

                <div style={{ display: 'flex', gap: '0.5rem', flexWrap: 'wrap' }}>
                    <button
                        className="secondary-button"
                        type="button"
                        onClick={() => void handleCopySummary()}
                    >
                        {copied ? 'Copied ✓' : 'Copy summary'}
                    </button>
                    <button
                        className="secondary-button"
                        type="button"
                        onClick={() => downloadMarkdownReport(report)}
                    >
                        Export Markdown
                    </button>
                    <button
                        className="secondary-button"
                        type="button"
                        onClick={onClose}
                    >
                        Close
                    </button>
                </div>
            </div>

            {report.medicalDisclaimer && (
                <div className="report-medical-notice">
                    {report.medicalDisclaimer}
                </div>
            )}

            <div
                style={{
                    display: 'flex',
                    alignItems: 'center',
                    gap: '0.75rem',
                    flexWrap: 'wrap',
                    marginBottom: '1.1rem',
                }}
            >
        <span className={verdictClass(report.verdict)}>
          {report.verdict.replace(/_/g, ' ')}
        </span>
                <span className="report-muted">
          Model: {report.model} · Generated {new Date(report.generatedAt).toLocaleString()}
        </span>
            </div>

            <div className="evidence-balance">
                <div className="balance-legend">
          <span>
            <i className="legend-dot support" /> {supportCount} Supporting
          </span>
                    <span>
            <i className="legend-dot contradict" /> {contradictCount} Contradicting
          </span>
                    <span>
            <i className="legend-dot neutral" /> {neutralCount} Neutral
          </span>
                    <span className="balance-sources">
            {report.sources.length} Sources retrieved
          </span>
                </div>

                <div className="balance-bar" aria-label="Evidence distribution">
                    {totalEvidence > 0 ? (
                        <>
                            {supportCount > 0 && (
                                <span
                                    className="bar-segment support"
                                    style={{ width: `${(supportCount / totalEvidence) * 100}%` }}
                                />
                            )}
                            {contradictCount > 0 && (
                                <span
                                    className="bar-segment contradict"
                                    style={{ width: `${(contradictCount / totalEvidence) * 100}%` }}
                                />
                            )}
                            {neutralCount > 0 && (
                                <span
                                    className="bar-segment neutral"
                                    style={{ width: `${(neutralCount / totalEvidence) * 100}%` }}
                                />
                            )}
                        </>
                    ) : (
                        <span className="bar-segment neutral" style={{ width: '100%' }} />
                    )}
                </div>
            </div>

            <div className="report-tabs" role="tablist" aria-label="Report sections">
                <button
                    type="button"
                    role="tab"
                    aria-selected={activeTab === 'ALL'}
                    className={`report-tab ${activeTab === 'ALL' ? 'active' : ''}`}
                    onClick={() => setActiveTab('ALL')}
                >
                    Overview
                </button>
                <button
                    type="button"
                    role="tab"
                    aria-selected={activeTab === 'SUPPORTING'}
                    className={`report-tab ${activeTab === 'SUPPORTING' ? 'active' : ''}`}
                    onClick={() => setActiveTab('SUPPORTING')}
                >
                    Supporting ({supportCount})
                </button>
                <button
                    type="button"
                    role="tab"
                    aria-selected={activeTab === 'CONTRADICTING'}
                    className={`report-tab ${activeTab === 'CONTRADICTING' ? 'active' : ''}`}
                    onClick={() => setActiveTab('CONTRADICTING')}
                >
                    Contradicting ({contradictCount})
                </button>
                <button
                    type="button"
                    role="tab"
                    aria-selected={activeTab === 'SOURCES'}
                    className={`report-tab ${activeTab === 'SOURCES' ? 'active' : ''}`}
                    onClick={() => setActiveTab('SOURCES')}
                >
                    Sources ({report.sources.length})
                </button>
            </div>

            {activeTab === 'ALL' && (
                <>
                    <div style={{ marginBottom: '1.25rem' }}>
                        <h3 className="report-heading">Summary</h3>
                        <p className="report-body">{report.summary}</p>
                    </div>

                    {report.explanation && (
                        <div style={{ marginBottom: '1.25rem' }}>
                            <h3 className="report-heading">Explanation</h3>
                            <p className="report-body">{report.explanation}</p>
                        </div>
                    )}

                    {contradictions.length > 0 && (
                        <div style={{ marginTop: '1.4rem' }}>
                            <h3 className="report-heading warn">
                                Detected Contradictions ({contradictions.length})
                            </h3>
                            <div style={{ display: 'grid', gap: '0.75rem' }}>
                                {contradictions.map((c, idx) => (
                                    <article
                                        key={idx}
                                        className="principle-card report-contradiction-card"
                                    >
                                        <p>{c.explanation}</p>
                                    </article>
                                ))}
                            </div>
                        </div>
                    )}

                    <EvidenceGroup
                        title="Supporting Evidence"
                        items={report.supportingEvidence}
                        emptyText="No retrieved passages directly supported this claim."
                    />

                    <EvidenceGroup
                        title="Contradicting Evidence"
                        items={report.contradictingEvidence}
                        emptyText="No retrieved passages directly contradicted this claim."
                    />

                    {report.neutralEvidence.length > 0 && (
                        <EvidenceGroup
                            title="Neutral / Contextual Evidence"
                            items={report.neutralEvidence}
                            emptyText=""
                        />
                    )}

                    <div style={{ marginTop: '1.5rem' }}>
                        <h3 className="report-heading">Uncertainty &amp; Missing Information</h3>
                        <p className="report-body">{report.uncertaintyAndMissingInfo}</p>
                    </div>
                </>
            )}

            {activeTab === 'SUPPORTING' && (
                <EvidenceGroup
                    title="Supporting Evidence"
                    items={report.supportingEvidence}
                    emptyText="No retrieved passages directly supported this claim."
                />
            )}

            {activeTab === 'CONTRADICTING' && (
                <>
                    {contradictions.length > 0 && (
                        <div style={{ marginTop: '1rem' }}>
                            <h3 className="report-heading warn">
                                Detected Contradictions ({contradictions.length})
                            </h3>
                            <div style={{ display: 'grid', gap: '0.75rem' }}>
                                {contradictions.map((c, idx) => (
                                    <article
                                        key={idx}
                                        className="principle-card report-contradiction-card"
                                    >
                                        <p>{c.explanation}</p>
                                    </article>
                                ))}
                            </div>
                        </div>
                    )}

                    <EvidenceGroup
                        title="Contradicting Evidence"
                        items={report.contradictingEvidence}
                        emptyText="No retrieved passages directly contradicted this claim."
                    />
                </>
            )}

            {(activeTab === 'ALL' || activeTab === 'SOURCES') && (
                <div style={{ marginTop: '1.5rem' }}>
                    <h3 className="report-heading">Retrieved Sources ({report.sources.length})</h3>
                    {report.sources.length === 0 ? (
                        <p className="report-muted">No external sources were retrieved.</p>
                    ) : (
                        <ul style={{ paddingLeft: '1.25rem', display: 'grid', gap: '0.45rem', margin: 0 }}>
                            {report.sources.map((src) => (
                                <li key={src.sourceId} className="report-body">
                                    {src.url.startsWith('http') ? (
                                        <a
                                            href={src.url}
                                            target="_blank"
                                            rel="noreferrer"
                                            className="report-link"
                                        >
                                            {src.title}
                                        </a>
                                    ) : (
                                        <strong>{src.title}</strong>
                                    )}{' '}
                                    <span className="report-muted">
                    — {src.publisher} ({src.provider})
                  </span>
                                </li>
                            ))}
                        </ul>
                    )}

                    {report.queries.length > 0 && (
                        <div className="report-queries">
                            <strong>Search queries used:</strong> {report.queries.join(' · ')}
                        </div>
                    )}
                </div>
            )}
        </section>
    )
}
