// @vitest-environment jsdom
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, test, vi } from 'vitest'
import GlobalError from '@/app/global-error'

// 書体は next/font の plugin が作るので、Vitest では空の値に置き換える
vi.mock('@/lib/font', () => ({ geist: { variable: 'font-geist-test' } }))

/** html と body を描画するので、描画先（container）を document にする（div に描画すると警告が出る） */
function renderGlobalError(retry: () => void, reset: () => void) {
  render(<GlobalError error={new Error('失敗')} reset={reset} retry={retry} />, {
    container: document,
  })
}

describe('共通のレイアウトの外で出るエラーの画面', () => {
  test('AC-681-6 文言の提供者で囲まずに描画しても、見出しと案内の文とボタンを示し、タブの題名も示す', () => {
    renderGlobalError(vi.fn(), vi.fn())

    expect(screen.getByRole('heading', { name: '表示できませんでした' })).toBeInTheDocument()
    expect(screen.getByText('時間をおいて、もう一度お試しください。')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'もう一度読み込む' })).toBeInTheDocument()
    expect(document.title).toBe('表示できませんでした | EC Site')
  })

  test('AC-681-7 「もう一度読み込む」を押すと、retry を呼び、reset は呼ばない', async () => {
    const retry = vi.fn()
    const reset = vi.fn()
    renderGlobalError(retry, reset)

    await userEvent.setup().click(screen.getByRole('button', { name: 'もう一度読み込む' }))

    expect(retry).toHaveBeenCalledTimes(1)
    expect(reset).not.toHaveBeenCalled()
  })
})
