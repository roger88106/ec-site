// @vitest-environment jsdom
import { screen } from '@testing-library/react'
import { describe, expect, test, vi } from 'vitest'
import ErrorPage from '@/app/error'
import { renderInBrowser } from '@/test/render'

describe('予期しないエラーの画面', () => {
  test('見出しと案内の文と、「もう一度読み込む」のボタンを示す', () => {
    renderInBrowser(<ErrorPage error={new Error('失敗')} reset={vi.fn()} retry={vi.fn()} />)

    expect(screen.getByRole('heading', { name: '表示できませんでした' })).toBeInTheDocument()
    expect(screen.getByText('時間をおいて、もう一度お試しください。')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'もう一度読み込む' })).toBeInTheDocument()
  })

  test('AC-681-5 「もう一度読み込む」を押すと、データを取得し直す retry を呼び、reset は呼ばない', async () => {
    const retry = vi.fn()
    const reset = vi.fn()
    const { user } = renderInBrowser(<ErrorPage error={new Error('失敗')} reset={reset} retry={retry} />)

    await user.click(screen.getByRole('button', { name: 'もう一度読み込む' }))

    expect(retry).toHaveBeenCalledTimes(1)
    expect(reset).not.toHaveBeenCalled()
  })
})
