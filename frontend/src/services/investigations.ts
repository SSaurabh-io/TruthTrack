import { apiRequest } from './api'

export type InvestigationCategory =
    | 'GENERAL'
    | 'MEDICAL'
    | 'SCIENCE'
    | 'TECHNOLOGY'
    | 'HISTORY'
    | 'BUSINESS'
    | 'GOVERNMENT'
    | 'CURRENT_EVENTS'
    | 'OTHER'

export type ResearchDepth = 'QUICK' | 'STANDARD' | 'DEEP'

export type InvestigationStatus =
    | 'CREATED'
    | 'CLASSIFYING'
    | 'SEARCHING'
    | 'INGESTING'
    | 'EXTRACTING'
    | 'ANALYZING'
    | 'VALIDATING'
    | 'COMPLETED'
    | 'PARTIALLY_COMPLETED'
    | 'FAILED'
    | 'CANCELLED'

export type Verdict =
    | 'SUPPORTED'
    | 'PARTIALLY_SUPPORTED'
    | 'CONTRADICTED'
    | 'MIXED_EVIDENCE'
    | 'INSUFFICIENT_EVIDENCE'

export type Investigation = {
    id: number
    title: string
    question: string
    category: InvestigationCategory
    researchDepth: ResearchDepth
    status: InvestigationStatus
    createdAt: string
    updatedAt: string
}

export type EvidenceCitation = {
    passageId: number
    sourceTitle: string
    sourceUrl: string
    publisher: string
    pageNumber?: number | null
    passageText: string
    quote?: string
    stance: string
    relevance: number
    reasoning: string
}

export type ContradictionSummary = {
    supportingSourceTitle: string
    supportingSourceUrl: string
    contradictingSourceTitle: string
    contradictingSourceUrl: string
    explanation: string
}

export type SourceSummary = {
    sourceId: number
    title: string
    url: string
    publisher: string
    provider: string
}

export type VerificationReport = {
    investigationId: number
    question: string
    status: InvestigationStatus
    verdict: Verdict
    summary: string
    explanation: string
    uncertaintyAndMissingInfo: string
    model: string
    generatedAt: string
    queries: string[]
    supportingEvidence: EvidenceCitation[]
    contradictingEvidence: EvidenceCitation[]
    neutralEvidence: EvidenceCitation[]
    contradictions?: ContradictionSummary[]
    sources: SourceSummary[]
}

export type CreateInvestigationRequest = {
    title: string
    question: string
    category: InvestigationCategory
    researchDepth: ResearchDepth
}

export async function createInvestigation(
    data: CreateInvestigationRequest,
): Promise<Investigation> {
    return apiRequest<Investigation>('/api/v1/investigations', {
        method: 'POST',
        body: JSON.stringify(data),
    })
}

export async function getInvestigations(): Promise<Investigation[]> {
    return apiRequest<Investigation[]>('/api/v1/investigations')
}

export async function runInvestigation(
    id: number,
): Promise<VerificationReport> {
    return apiRequest<VerificationReport>(`/api/v1/investigations/${id}/run`, {
        method: 'POST',
    })
}

export async function getInvestigationReport(
    id: number,
): Promise<VerificationReport> {
    return apiRequest<VerificationReport>(`/api/v1/investigations/${id}/report`)
}

export async function runInvestigationWithPdf(
    id: number,
    file: File,
): Promise<VerificationReport> {
    const formData = new FormData()
    formData.append('file', file)

    return apiRequest<VerificationReport>(
        `/api/v1/investigations/${id}/run-pdf`,
        {
            method: 'POST',
            body: formData,
        },
    )
}

