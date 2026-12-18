import { render, screen } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import App from './App'

describe('App', () => {
  it('renders the AITravel baseline shell with quick actions', () => {
    render(<App />)

    expect(screen.getByRole('heading', { name: 'AITravel' })).toBeInTheDocument()
    expect(screen.getByText('把每一次出发，安排得松弛一点。')).toBeInTheDocument()
    expect(screen.getByText('工程基线已就绪')).toBeInTheDocument()
    expect(screen.getByText('新建旅程')).toBeInTheDocument()
    expect(screen.getByText('记一笔')).toBeInTheDocument()
    expect(screen.getByText('备忘录')).toBeInTheDocument()
  })
})
