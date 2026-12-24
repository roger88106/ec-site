import { Geist } from 'next/font/google'

/** 本文の書体（CSS の変数 --font-sans で使う）。共通のレイアウトと、その外で出るエラーの画面で共有する */
export const geist = Geist({ subsets: ['latin'], variable: '--font-sans' })
