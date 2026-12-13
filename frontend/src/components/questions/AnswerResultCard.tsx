import { AlertCircle, CheckCircle2, ChevronDown, ChevronUp, Lightbulb, Sparkles } from 'lucide-react'
import { useState } from 'react'
import MarkdownContent from '../MarkdownContent'
import { ConsoleOutput } from './CodeConsole'

export interface AnswerResult {
  score: number
  hitPoints: string[]
  missedPoints: string[]
  comment?: string | null
  suggestion?: string | null
  detailedFeedback?: string | null
  improvements?: string[]
  referenceAnswer?: string | null
  keyPoints?: string[]
  runStatus?: string | null
  stdout?: string | null
  stderr?: string | null
  exitCode?: number | null
  runtimeMs?: number | null
}

/**
 * 批改结果卡：分数、命中/遗漏要点、点评与参考答案。
 * 问答题与编程题共用，编程题额外显示控制台输出。
 */
function AnswerResultCard({ result, onAgain, againLabel = '再答一次' }: {
  result: AnswerResult
  onAgain?: () => void
  againLabel?: string
}) {
  const [showReference, setShowReference] = useState(false)
  const reference = result.referenceAnswer ?? null
  const keyPoints = result.keyPoints ?? []
  const hasReference = Boolean(reference) || keyPoints.length > 0

  return (
    <div className="space-y-3">
      <section className="rounded-xl border border-slate-200 bg-white px-4 py-4 md:px-5">
        <div className="flex flex-wrap items-center gap-3">
          <span className={`text-4xl font-semibold leading-none ${scoreClass(result.score)}`}>
            {result.score}
          </span>
          <span className="text-xs text-slate-400">/ 5 分</span>
          <span className={`ml-auto rounded-full px-2 py-0.5 text-xs ${
            result.score <= 2 ? 'bg-rose-50 text-rose-600' : 'bg-brand-50 text-brand-700'
          }`}>
            {result.score <= 2 ? '需要再练' : '掌握得不错'}
          </span>
        </div>

        {result.comment && (
          <div className="mt-3">
            <p className="text-xs font-medium text-slate-500">点评</p>
            <MarkdownContent content={result.comment} className="mt-0.5" />
          </div>
        )}
        {result.suggestion && (
          <div className="mt-2">
            <p className="text-xs font-medium text-slate-500">建议</p>
            <MarkdownContent content={result.suggestion} className="mt-0.5" />
          </div>
        )}

        <div className="mt-3 grid gap-3 md:grid-cols-2">
          <PointList
            title="命中的要点"
            points={result.hitPoints}
            tone="brand"
            empty="这次没有识别到明显命中的要点"
          />
          <PointList
            title="遗漏的要点"
            points={result.missedPoints}
            tone="amber"
            empty="没有明显遗漏，继续保持"
          />
        </div>

        {result.detailedFeedback && (
          <div className="mt-3 rounded-lg border border-slate-200 bg-slate-50 px-3 py-2">
            <p className="text-xs font-medium text-slate-500">详细分析</p>
            <MarkdownContent content={result.detailedFeedback} className="mt-1" />
          </div>
        )}

        {(result.improvements ?? []).length > 0 && (
          <div className="mt-2 flex items-start gap-1.5 rounded-lg border border-brand-100 bg-brand-50/50 px-3 py-2 text-xs text-brand-800">
            <Lightbulb size={13} className="mt-0.5 shrink-0" />
            <span>{(result.improvements ?? []).join('；')}</span>
          </div>
        )}

        {(result.runStatus || result.stdout) && (
          <ConsoleOutput
            status={result.runStatus}
            stdout={result.stdout ?? ''}
            stderr={result.stderr ?? ''}
            exitCode={result.exitCode}
            runtimeMs={result.runtimeMs}
          />
        )}
      </section>

      {hasReference && (
        <div className="rounded-xl border border-slate-200 bg-white">
          <button
            type="button"
            onClick={() => setShowReference((prev) => !prev)}
            className="flex w-full items-center justify-between px-4 py-2.5 text-sm font-medium text-slate-600"
          >
            <span className="flex items-center gap-1.5">
              <Sparkles size={14} className="text-brand-600" />
              参考答案与关键要点
            </span>
            {showReference ? <ChevronUp size={15} /> : <ChevronDown size={15} />}
          </button>
          {showReference && (
            <div className="border-t border-slate-100 px-4 py-3">
              {keyPoints.length > 0 && (
                <div className="mb-2 flex flex-wrap gap-1">
                  {keyPoints.map((point) => (
                    <span key={point} className="rounded bg-brand-50 px-2 py-0.5 text-xs text-brand-700">
                      {point}
                    </span>
                  ))}
                </div>
              )}
              {reference && <MarkdownContent content={reference} />}
              <p className="mt-2 text-[11px] text-slate-400">AI 生成，仅供复习参考</p>
            </div>
          )}
        </div>
      )}

      {onAgain && (
        <div className="flex justify-end">
          <button
            type="button"
            onClick={onAgain}
            className="rounded-lg bg-brand-600 px-3.5 py-1.5 text-sm font-medium text-white transition hover:bg-brand-700"
          >
            {againLabel}
          </button>
        </div>
      )}
    </div>
  )
}

function PointList({ title, points, tone, empty }: {
  title: string
  points: string[]
  tone: 'brand' | 'amber'
  empty: string
}) {
  const toneClass = tone === 'brand'
    ? 'border-brand-100 bg-brand-50/60'
    : 'border-amber-100 bg-amber-50/60'
  const iconClass = tone === 'brand' ? 'text-brand-600' : 'text-amber-600'
  return (
    <div className={`rounded-lg border px-3 py-2 ${toneClass}`}>
      <p className="flex items-center gap-1 text-xs font-medium text-slate-600">
        {tone === 'brand'
          ? <CheckCircle2 size={12} className={iconClass} />
          : <AlertCircle size={12} className={iconClass} />}
        {title}
      </p>
      {points.length === 0 ? (
        <p className="mt-1 text-xs text-slate-400">{empty}</p>
      ) : (
        <ul className="mt-1 space-y-1">
          {points.map((point) => (
            <li key={point} className="flex gap-1 text-xs leading-5 text-slate-600">
              <span className={iconClass}>·</span>
              {point}
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}

function scoreClass(score: number): string {
  if (score >= 4) return 'text-brand-700'
  if (score === 3) return 'text-amber-600'
  return 'text-rose-600'
}

export default AnswerResultCard
