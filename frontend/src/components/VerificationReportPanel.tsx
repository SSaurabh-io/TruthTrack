import type {
    EvidenceCitation,
    VerificationReport,
} from '../services/investigations'

type Props = {
    report: VerificationReport
    onClose: () => void
}

function verdictStyle(verdict: VerificationReport['verdict']) {
    switch (verdict) {
        case 'SUPPORTED':
            return { background: '#113a2b', color: '#6ee7b7', border: '1px solid #1f6f50' }
        case 'CONTRADICTED':
            return { background: '#3d151b', color: '#fda4af', border: '1px solid #7f1d1d' }
        case 'PARTIALLY_SUPPORTED':
        case 'MIXED_EVIDENCE':
            return { background: '#3b2c12', color: '#fcd34d', border: '1px solid #78551a' }
        default:
            return { background: '#1e293b', color: '#cbd5e1', border: '1px solid #475569' }
    }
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
        <div style={{ marginTop: '1.25rem' }}>
            <h3 style={{ marginBottom: '0.5rem' }}>
                {title} ({items.length})
            </h3>
            {items.length === 0 ? (
                <p style={{ opacity: 0.75 }}>{emptyText}</p>
            ) : (
                <div style={{ display: 'grid', gap: '0.75rem' }}>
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
                                    marginBottom: '0.5rem',
                                }}
                            >
                                {item.sourceUrl.startsWith('http') ? (
                                    <a
                                        href={item.sourceUrl}
                                        target="_blank"
                                        rel="noreferrer"
                                        style={{ color: '#93c5fd', fontWeight: 600 }}
                                    >
                                        {item.sourceTitle} ({item.publisher}) ↗
                                    </a>
                                ) : (
                                    <strong style={{ color: '#93c5fd' }}>
                                        {item.sourceTitle} ({item.publisher})
                                    </strong>
                                )}
                                <span style={{ fontSize: '0.85rem', opacity: 0.8 }}>
                  Relevance: {Math.round(item.relevance * 100)}%
                                    {item.pageNumber != null ? ` · Page ${item.pageNumber}` : ''}
                                    {` · Passage #${item.passageId}`}
                </span>
                            </div>

                            {item.quote && (
                                <p
                                    style={{
                                        background: 'rgba(147, 197, 253, 0.08)',
                                        borderLeft: '3px solid #60a5fa',
                                        padding: '0.5rem 0.75rem',
                                        marginBottom: '0.6rem',
                                    }}
                                >
                                    <strong>Verified quote:</strong> “{item.quote}”
                                </p>
                            )}

                            <p style={{ fontStyle: 'italic', opacity: 0.85, marginBottom: '0.5rem' }}>
                                “{item.passageText}”
                            </p>

                            {item.reasoning && (
                                <p style={{ margin: 0 }}>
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
    const contradictions = report.contradictions ?? []

    return (
        <section className="investigation-panel" id="report-panel">
            <div className="panel-heading">
                <div>
          <span className="section-kicker">
            VERIFICATION REPORT · INVESTIGATION #{report.investigationId}
          </span>
                    <h2>{report.question}</h2>
                </div>

                <button
                    className="secondary-button"
                    type="button"
                    onClick={onClose}
                >
                    Close report
                </button>
            </div>

            <div
                style={{
                    display: 'flex',
                    alignItems: 'center',
                    gap: '0.75rem',
                    flexWrap: 'wrap',
                    marginBottom: '1rem',
                }}
            >
        <span
            style={{
                ...verdictStyle(report.verdict),
                padding: '0.35rem 0.75rem',
                borderRadius: '999px',
                fontWeight: 700,
                fontSize: '0.85rem',
                letterSpacing: '0.04em',
            }}
        >
          {report.verdict.replace(/_/g, ' ')}
        </span>
                <span style={{ fontSize: '0.85rem', opacity: 0.75 }}>
          Model: {report.model} · Generated {new Date(report.generatedAt).toLocaleString()}
        </span>
            </div>

            <div style={{ marginBottom: '1rem' }}>
                <h3>Summary</h3>
                <p>{report.summary}</p>
            </div>

            {report.explanation && (
                <div style={{ marginBottom: '1rem' }}>
                    <h3>Explanation</h3>
                    <p>{report.explanation}</p>
                </div>
            )}

            {contradictions.length > 0 && (
                <div style={{ marginTop: '1.25rem' }}>
                    <h3 style={{ marginBottom: '0.5rem', color: '#fcd34d' }}>
                        Detected Contradictions ({contradictions.length})
                    </h3>
                    <div style={{ display: 'grid', gap: '0.75rem' }}>
                        {contradictions.map((c, idx) => (
                            <article
                                key={idx}
                                className="principle-card"
                                style={{ margin: 0, borderColor: '#78551a' }}
                            >
                                <p style={{ margin: 0 }}>{c.explanation}</p>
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

            <div style={{ marginTop: '1.25rem' }}>
                <h3>Uncertainty &amp; Missing Information</h3>
                <p>{report.uncertaintyAndMissingInfo}</p>
            </div>

            <div style={{ marginTop: '1.25rem' }}>
                <h3>Retrieved Sources ({report.sources.length})</h3>
                {report.sources.length === 0 ? (
                    <p style={{ opacity: 0.75 }}>No external sources were retrieved.</p>
                ) : (
                    <ul style={{ paddingLeft: '1.25rem', display: 'grid', gap: '0.4rem' }}>
                        {report.sources.map((src) => (
                            <li key={src.sourceId}>
                                {src.url.startsWith('http') ? (
                                    <a
                                        href={src.url}
                                        target="_blank"
                                        rel="noreferrer"
                                        style={{ color: '#93c5fd' }}
                                    >
                                        {src.title}
                                    </a>
                                ) : (
                                    <strong>{src.title}</strong>
                                )}{' '}
                                <span style={{ opacity: 0.75 }}>
                  — {src.publisher} ({src.provider})
                </span>
                            </li>
                        ))}
                    </ul>
                )}
            </div>

            {report.queries.length > 0 && (
                <div style={{ marginTop: '1rem', fontSize: '0.85rem', opacity: 0.8 }}>
                    <strong>Search queries used:</strong> {report.queries.join(' · ')}
                </div>
            )}
        </section>
    )
}
