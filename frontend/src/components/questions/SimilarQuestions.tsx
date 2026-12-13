import { errMessage } from '../../utils/error'
import { AlertCircle, ArrowRight, Loader2, RefreshCw, Sparkles } from 'lucide-react'
import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import {
  getSimilarQuestions,
  type JudgeMode,
  type SimilarQuestionItem,
} from '../../api/questionBank'
import { DifficultyBadge, TYPE_LABELS } from './QuestionBadges'

interface SimilarQuestionsProps {
  questionId: string
  judgeMode: JudgeMode
  /** 题目详情路由前缀：问答题 /questions，编程题 /questions/coding */
  pathPrefix: string
  /** 问答题保留左侧筛选条件时带上的 query */
  query?: string
  /** 编程题左侧栏使用更紧凑的间距 */
  compact?: boolean
}

/**
 * 相似题目列表。题库详情和编程题工作台共用，避免两边各写一套加载与空态。
 * 点击后按判题形态跳到对应的详情/工作台路由。
 */
function SimilarQuestions({
  questionId,
  judgeMode,
  pathPrefix,
  query = '',
  compact = false,
}: SimilarQuestionsProps) {
  const [items, setItems] = useState<SimilarQuestionItem[]>([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [reloadKey, setReloadKey] = useState(0)

  useEffect(() => {
    let cancelled = false
    setLoading(true)
    setError(null)
    getSimilarQuestions(questionId, compact ? 4 : 6)
      .then((data) => {
        if (!cancelled) setItems(data)
      })
      .catch((e: unknown) => {
        if (!cancelled) setError(errMessage(e))
      })
      .finally(() => {
        if (!cancelled) setLoading(false)
      })
    return () => {
      cancelled = true
    }
  }, [questionId, compact, reloadKey])

  function linkOf(id: string) {
    return `${pathPrefix}/${id}${query ? `?${query}` : ''}`
  }

  return (
    <section
      className={`rounded-xl border border-slate-200 bg-white ${
        compact ? 'px-3 py-3' : 'px-4 py-4 md:px-5'
      }`}
    >
      <div className="flex items-center gap-1.5">
        <Sparkles size={14} className="text-brand-600" />
        <p className="text-sm font-medium text-slate-700">相似题目</p>
        <span className="ml-auto text-[11px] text-slate-400">按题干语义 + 知识点推荐</span>
      </div>

      {loading ? (
        <div className="mt-4 flex items-center justify-center gap-2 py-6 text-xs text-slate-400">
          <Loader2 size={14} className="animate-spin" />
          正在找相似题…
        </div>
      ) : error ? (
        <div className="mt-3 flex items-start gap-2 rounded-lg border border-rose-200 bg-rose-50 px-3 py-2 text-xs text-rose-700">
          <AlertCircle size={14} className="mt-0.5 shrink-0" />
          <span className="flex-1">{error}</span>
          <button
            type="button"
            onClick={() => setReloadKey((prev) => prev + 1)}
            className="flex shrink-0 items-center gap-1 font-medium text-rose-700 hover:text-rose-800"
          >
            <RefreshCw size={12} />
            重试
          </button>
        </div>
      ) : items.length === 0 ? (
        <div className="mt-3 rounded-lg border border-dashed border-slate-200 px-4 py-6 text-center">
          <p className="text-xs text-slate-500">
            暂无相似的{judgeMode === 'CODING' ? '编程题' : '问答题'}
          </p>
          <p className="mt-1 text-[11px] text-slate-400">
            题库向量索引可能还没建好，或当前题目还没有足够接近的邻居。
          </p>
        </div>
      ) : (
        <div className={`mt-3 ${compact ? 'space-y-1.5' : 'space-y-2'}`}>
          {items.map((item) => (
            <Link
              key={item.id}
              to={linkOf(item.id)}
              className={`group flex items-start gap-2 rounded-lg border border-slate-200 bg-slate-50/60 transition hover:border-brand-300 hover:bg-brand-50/50 ${
                compact ? 'px-2.5 py-2' : 'px-3 py-2.5'
              }`}
            >
              <div className="min-w-0 flex-1">
                <p className="truncate text-sm font-medium text-slate-700 group-hover:text-brand-800">
                  {item.title}
                </p>
                <div className="mt-1 flex flex-wrap items-center gap-1.5 text-[11px]">
                  <span className="rounded-full bg-white px-2 py-0.5 text-slate-500">
                    {item.domain}
                  </span>
                  <span className="rounded-full bg-white px-2 py-0.5 text-slate-500">
                    {TYPE_LABELS[item.type] ?? item.type}
                  </span>
                  <DifficultyBadge difficulty={item.difficulty} />
                </div>
                {item.reason && (
                  <p className="mt-1 truncate text-[11px] text-slate-400">{item.reason}</p>
                )}
              </div>
              <ArrowRight
                size={14}
                className="mt-1 shrink-0 text-slate-300 transition group-hover:translate-x-0.5 group-hover:text-brand-500"
              />
            </Link>
          ))}
        </div>
      )}
    </section>
  )
}

export default SimilarQuestions
