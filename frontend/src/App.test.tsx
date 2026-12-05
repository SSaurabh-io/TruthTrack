import { describe, expect, it, vi } from 'vitest'
import { render, screen } from '@testing-library/react'
import App from './App'

vi.mock('./services/health', () => ({
  fetchHealth: vi.fn().mockResolvedValue({
    status: 'UP',
    application: 'TruthTrack API',
    version: '0.1.0',
  }),
}))

describe('TruthTrack foundation screen', () => {
  it('renders the product positioning', () => {
    render(<App />)
    expect(screen.getByText('Evidence before conclusions.')).toBeTruthy()
    expect(screen.getByText('Traceable sources')).toBeTruthy()
  })
})
