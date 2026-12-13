import { errMessage } from '../utils/error'
import {
  AlertCircle,
  ChevronDown,
  ChevronLeft,
  ChevronRight,
  ChevronUp,
  Loader2,
  Shuffle,
  Sparkles,
} from 'lucide-react'
import { useEffect, useState } from 'react'
import {
  Link,
  Navigate,
  useNavigate,
  useParams,
  useSearchParams,
} from 'react-router-dom'
import {
  getQuestionDetail,
  getQuestionNeighbors,
  getRandomQuestionId,
  submitQuestionAnswer,
  type QuestionAttemptResult,
  type QuestionAttemptView,
  type QuestionBankDetail,
  type QuestionNeighbors,
} from '../api/questionBank'
import MarkdownContent from '../components/MarkdownContent'
import AnswerEditor from '../components/questions/AnswerEditor'
import AnswerResultCard from '../components/questions/AnswerResultCard'
import {
  DifficultyBadge,
  StatusBadge,
  TYPE_LABELS,
} from '../components/questions/QuestionBadges'
import SimilarQuestions from '../components/questions/SimilarQuestions'

const MAX_ANSWER_LENGTH = 4000

type DetailTab = 'answer' | 'history' | 'comments' | 'similar'

function draftKey(id: string) {
  return `grindset:question-draft:${id}`
}

/**
 * 问答题详情(右侧内容区):题目头 + Tab。
 * 作答、提交历史、评论、相似题各自独立,避免长页面一路往下堆。
 */
function QuestionDetailPage() {
  const { id } = useParams<{ id: string }>()
  const navigate = useNavigate()
  const [searchParams, setSearchParams] = useSearchParams()

  const filterParams = new URLSearchParams(searchParams)
  filterParams.delete('tab')
  const filterSearch = filterParams.toString()

  const tabParam = searchParams.get('tab')
  const tab: DetailTab =
    tabParam === 'history' || tabParam === 'comments' || tabParam === 'similar'
      ? tabParam
      : 'answer'

  const [detail, setDetail] = useState<QuestionBankDetail | null>(null)
  const [neighbors, setNeighbors] = useState<QuestionNeighbors | null>(null)
  const [loading, setLoading] = useState(true)
  const [loadError, setLoadError] = useState<string | null>(null)

  const [answer, setAnswer] = useState('')
  const [submitting, setSubmitting] = useState(false)
  const [submitError, setSubmitError] = useState<string | null>(null)
  const [result, setResult] = useState<QuestionAttemptResult | null>(null)
  const [showReference, setShowReference] = useState(false)
  const [randomizing, setRandomizing] = useState(false)

  useEffect(() => {
    if (!id) return
    let cancelled = false
    // 切题时重置作答与结果
    setLoading(true)
    setLoadError(null)
    setResult(null)
    setSubmitError(null)
    setShowReference(false)
    setNeighbors(null)
    setAnswer('')

    Promise.all([
      getQuestionDetail(id),
      getQuestionNeighbors(id).catch(() => null),
    ])
      .then(([data, neighbor]) => {
        if (cancelled) return
        setDetail(data)
        setNeighbors(neighbor)
      })
      .catch((e: unknown) => {
        if (!cancelled) setLoadError(errMessage(e))
      })
      .finally(() => {
        if (!cancelled) setLoading(false)
      })

    return () => {
      cancelled = true
    }
  }, [id])

  function changeTab(next: DetailTab) {
    const nextParams = new URLSearchParams(searchParams)
    if (next === 'answer') {
      nextParams.delete('tab')
    } else {
      nextParams.set('tab', next)
    }
    setSearchParams(nextParams, { replace: true })
  }

  async function submit() {
    if (!id) return
    const text = answer.trim()
    if (text.length < 10 || submitting) return

    setSubmitting(true)
    setSubmitError(null)
    try {
      const submitted = await submitQuestionAnswer(id, text)
      setResult(submitted)
      setShowReference(true)
      setAnswer('')
      // 刷新详情以更新做题进度和历史作答
      try {
        setDetail(await getQuestionDetail(id))
      } catch {
        // 详情刷新失败不影响本次评分展示
      }
    } catch (e) {
      setSubmitError(errMessage(e))
    } finally {
      setSubmitting(false)
    }
  }

  function again() {
    setResult(null)
    setAnswer('')
    setSubmitError(null)
    setShowReference(false)
  }

  function startAgain() {
    again()
    changeTab('answer')
  }

  function questionLink(questionId: string) {
    return `/questions/${questionId}${filterSearch ? `?${filterSearch}` : ''}`
  }

  async function openRandom() {
    if (randomizing) return
    setRandomizing(true)
    try {
      navigate(questionLink(await getRandomQuestionId(id, 'TEXT')))
    } catch (e) {
      setLoadError(errMessage(e))
    } finally {
      setRandomizing(false)
    }
  }

  // 编程题有独立的左右分栏工作台,这里直接跳过去
  if (!loading && !loadError && detail?.judgeMode === 'CODING') {
    return <Navigate to={`/questions/coding/${detail.id}`} replace />
  }

  return (
    <div className="mx-auto max-w-4xl px-4 pb-6 pt-5 md:px-6">
      <div className="mb-3 flex items-center justify-between gap-2">
        <nav className="min-w-0 truncate text-xs text-slate-400">
          {detail ? (
            <span>
              {detail.domain} · 第 {detail.seq} 题
            </span>
          ) : (
            <span>题目详情</span>
          )}
        </nav>
        <button
          type="button"
          onClick={() => void openRandom()}
          disabled={randomizing}
          className="flex shrink-0 items-center gap-1.5 rounded-lg border border-brand-200 bg-white px-2.5 py-1 text-xs font-medium text-brand-700 transition hover:border-brand-300 hover:bg-brand-50 disabled:opacity-60"
        >
          {randomizing ? <Loader2 size={13} className="animate-spin" /> : <Shuffle size={13} />}
          随机一题
        </button>
      </div>

      {loading ? (
        <div className="mt-10 flex items-center justify-center gap-2 text-xs text-slate-400">
          <Loader2 size={14} className="animate-spin" />
          加载中…
        </div>
      ) : loadError || !detail ? (
        <div className="mt-10 flex flex-col items-center gap-3 text-center">
          <AlertCircle size={22} className="text-rose-500" />
          <p className="text-sm text-slate-600">{loadError || '题目不存在或已下架'}</p>
          <Link
            to={`/questions${filterSearch ? `?${filterSearch}` : ''}`}
            className="rounded-lg border border-slate-200 bg-white px-3 py-1.5 text-sm text-slate-600"
          >
            返回题库
          </Link>
        </div>
      ) : (
        <>
          <article className="overflow-hidden rounded-xl border border-slate-200 bg-white">
            <div className="px-4 py-4 md:px-5">
              <h1 className="text-lg font-semibold leading-7 text-slate-800">{detail.title}</h1>
              <div className="mt-2 flex flex-wrap items-center gap-1.5 text-xs">
                <span className="rounded-full bg-slate-100 px-2 py-0.5 text-slate-600">
                  {TYPE_LABELS[detail.type as keyof typeof TYPE_LABELS] ?? detail.type}
                </span>
                <span className="rounded-full bg-slate-100 px-2 py-0.5 text-slate-600">
                  {detail.domain}
                </span>
                <DifficultyBadge difficulty={detail.difficulty} />
                <StatusBadge status={detail.status} />
                {detail.knowledgePoints.map((point) => (
                  <span key={point} className="rounded-full bg-brand-50 px-2 py-0.5 text-brand-700">
                    {point}
                  </span>
                ))}
              </div>
              <div className="mt-2 flex flex-wrap gap-x-4 gap-y-1 text-xs text-slate-400">
                <span>已作答 {detail.attemptCount} 次</span>
                {detail.bestScore != null && <span>最高 {detail.bestScore} 分</span>}
                {detail.lastScore != null && <span>上次 {detail.lastScore} 分</span>}
                {detail.lastAttemptAt && <span>最近 {detail.lastAttemptAt}</span>}
              </div>
            </div>
          </article>

          <div className="sticky top-0 z-10 -mx-4 mt-3 border-b border-slate-200 bg-slate-50/95 px-4 backdrop-blur md:-mx-6 md:px-6">
            <div className="flex gap-1 overflow-x-auto">
              <DetailTabs tab={tab} attemptCount={detail.attemptCount} onChange={changeTab} />
            </div>
          </div>

          <div className="mt-4">
            {tab === 'answer' && (
              <>
                <section className="rounded-xl border border-slate-200 bg-white px-4 py-4 md:px-5">
                  <MarkdownContent content={detail.content} />
                </section>

                {result ? (
                  <div className="mt-3 space-y-3">
                    <AnswerResultCard
                      result={{
                        score: result.score,
                        hitPoints: result.hitPoints,
                        missedPoints: result.missedPoints,
                        comment: result.comment,
                        suggestion: result.suggestion,
                        referenceAnswer: result.referenceAnswer,
                        keyPoints: result.keyPoints,
                      }}
                      onAgain={again}
                    />

                    <div className="flex justify-end">
                      <Link
                        to={`/questions${filterSearch ? `?${filterSearch}` : ''}`}
                        className="rounded-lg border border-slate-200 bg-white px-3 py-1.5 text-sm text-slate-600 transition hover:bg-slate-50"
                      >
                        返回题库
                      </Link>
                    </div>
                  </div>
                ) : (
                  <div className="mt-3 space-y-3">
                    {detail.referenceAnswer && (
                      <ReferenceCard
                        referenceAnswer={detail.referenceAnswer}
                        keyPoints={detail.keyPoints}
                        open={showReference}
                        onToggle={() => setShowReference((prev) => !prev)}
                      />
                    )}
                    <AnswerEditor
                      value={answer}
                      onChange={setAnswer}
                      onSubmit={() => void submit()}
                      submitting={submitting}
                      error={submitError}
                      draftKey={id ? draftKey(id) : undefined}
                      maxLength={MAX_ANSWER_LENGTH}
                      rows={10}
                    />
                  </div>
                )}
              </>
            )}

            {tab === 'history' && <HistoryTab detail={detail} onAgain={startAgain} />}
            {tab === 'comments' && <CommentsTab />}
            {tab === 'similar' && (
              <SimilarQuestions
                questionId={detail.id}
                judgeMode="TEXT"
                pathPrefix="/questions"
                query={filterSearch}
              />
            )}
          </div>

          <nav className="mt-4 flex items-center justify-between gap-2">
            <button
              type="button"
              onClick={() => {
                if (neighbors?.prevId) navigate(questionLink(neighbors.prevId))
              }}
              disabled={!neighbors?.prevId}
              className="flex items-center gap-1 rounded-lg border border-slate-200 bg-white px-3 py-2 text-sm text-slate-600 transition hover:bg-slate-50 disabled:cursor-not-allowed disabled:text-slate-300"
            >
              <ChevronLeft size={15} />
              上一题
            </button>
            <button
              type="button"
              onClick={() => void openRandom()}
              className="flex items-center gap-1 rounded-lg border border-slate-200 bg-white px-3 py-2 text-sm text-slate-500 transition hover:bg-slate-50"
            >
              <Shuffle size={14} />
              随机一题
            </button>
            <button
              type="button"
              onClick={() => {
                if (neighbors?.nextId) navigate(questionLink(neighbors.nextId))
              }}
              disabled={!neighbors?.nextId}
              className="flex items-center gap-1 rounded-lg border border-slate-200 bg-white px-3 py-2 text-sm text-slate-600 transition hover:bg-slate-50 disabled:cursor-not-allowed disabled:text-slate-300"
            >
              下一题
              <ChevronRight size={15} />
            </button>
          </nav>
        </>
      )}
    </div>
  )
}

function DetailTabs({
  tab,
  attemptCount,
  onChange,
}: {
  tab: DetailTab
  attemptCount: number
  onChange: (tab: DetailTab) => void
}) {
  const tabs: { key: DetailTab; label: string; badge: number | null }[] = [
    { key: 'answer', label: '作答', badge: null },
    { key: 'history', label: '提交历史', badge: attemptCount },
    { key: 'comments', label: '评论', badge: 0 },
    { key: 'similar', label: '相似题', badge: null },
  ]
  return (
    <>
      {tabs.map((item) => {
        const active = tab === item.key
        return (
          <button
            key={item.key}
            type="button"
            onClick={() => onChange(item.key)}
            className={`relative flex shrink-0 items-center gap-1 px-3 py-2.5 text-sm transition ${
              active ? 'font-medium text-brand-700' : 'text-slate-500 hover:text-slate-700'
            }`}
          >
            {item.label}
            {item.badge != null && (
              <span className="rounded-full bg-slate-100 px-1.5 py-0.5 text-[11px] text-slate-500">
                {item.badge}
              </span>
            )}
            {active && <span className="absolute inset-x-2 bottom-0 h-0.5 rounded-full bg-brand-500" />}
          </button>
        )
      })}
    </>
  )
}

function HistoryTab({ detail, onAgain }: { detail: QuestionBankDetail; onAgain: () => void }) {
  if (detail.attempts.length === 0) {
    return (
      <div className="rounded-xl border-2 border-dashed border-slate-200 bg-white px-6 py-12 text-center">
        <p className="text-sm font-medium text-slate-700">还没有提交记录</p>
        <p className="mt-1 text-xs text-slate-400">
          完成第一次作答后，这里会按时间线保留每次回答和 AI 评分。
        </p>
        <button
          type="button"
          onClick={onAgain}
          className="mt-4 rounded-lg bg-brand-600 px-4 py-2 text-sm font-medium text-white transition hover:bg-brand-700"
        >
          去作答
        </button>
      </div>
    )
  }

  return (
    <div>
      <div className="rounded-xl border border-slate-200 bg-white px-4 py-3">
        <div className="flex flex-wrap items-center gap-x-4 gap-y-1 text-xs text-slate-500">
          <span>
            作答 <span className="font-semibold text-slate-800">{detail.attemptCount}</span> 次
          </span>
          {detail.bestScore != null && <span>最高 {detail.bestScore} 分</span>}
          {detail.lastScore != null && <span>最近 {detail.lastScore} 分</span>}
          {detail.lastAttemptAt && <span>最近时间 {detail.lastAttemptAt}</span>}
          <button
            type="button"
            onClick={onAgain}
            className="ml-auto rounded-lg border border-brand-200 bg-brand-50 px-2.5 py-1 text-xs font-medium text-brand-700 transition hover:bg-brand-100"
          >
            再答一次
          </button>
        </div>
      </div>

      <div className="mt-4">
        {detail.attempts.map((attempt, index) => (
          <HistoryItem
            key={attempt.id}
            attempt={attempt}
            ordinal={detail.attemptCount - index}
            latest={index === 0}
            last={index === detail.attempts.length - 1}
          />
        ))}
      </div>
    </div>
  )
}

function HistoryItem({
  attempt,
  ordinal,
  latest,
  last,
}: {
  attempt: QuestionAttemptView
  ordinal: number
  latest: boolean
  last: boolean
}) {
  const [expanded, setExpanded] = useState(latest)
  return (
    <div className="relative flex gap-3">
      <div className="flex w-3 flex-col items-center">
        <span className={`mt-1.5 h-2.5 w-2.5 shrink-0 rounded-full ${scoreDotClass(attempt.score)}`} />
        {!last && <span className="mt-1 w-px flex-1 bg-slate-200" />}
      </div>

      <div className={`min-w-0 flex-1 ${last ? '' : 'pb-5'}`}>
        <div className="flex flex-wrap items-center gap-2 text-xs">
          <span className="font-medium text-slate-700">第 {ordinal} 次</span>
          <span className={`font-semibold ${scoreClass(attempt.score)}`}>{attempt.score} 分</span>
          <span className="text-slate-400">{attempt.createdAt ?? ''}</span>
          <span
            className={`ml-auto rounded-full px-2 py-0.5 ${
              attempt.score <= 2 ? 'bg-rose-50 text-rose-600' : 'bg-brand-50 text-brand-700'
            }`}
          >
            {attempt.score <= 2 ? '已收入错题本' : '已掌握'}
          </span>
        </div>

        {attempt.comment && (
          <p className="mt-1 text-sm leading-6 text-slate-600">点评：{attempt.comment}</p>
        )}

        <button
          type="button"
          onClick={() => setExpanded((prev) => !prev)}
          className="mt-1 text-xs font-medium text-brand-700 hover:text-brand-800"
        >
          {expanded ? '收起' : '展开我的回答与 AI 结果'}
        </button>

        {expanded && (
          <div className="mt-2 space-y-2 rounded-lg border border-slate-200 bg-slate-50 px-3 py-2.5">
            <div>
              <p className="text-xs text-slate-400">我的回答</p>
              <p className="mt-0.5 whitespace-pre-wrap text-xs leading-5 text-slate-600">
                {attempt.answer}
              </p>
            </div>
            {attempt.hitPoints.length > 0 && (
              <PointLine title="命中" points={attempt.hitPoints} tone="brand" />
            )}
            {attempt.missedPoints.length > 0 && (
              <PointLine title="遗漏" points={attempt.missedPoints} tone="amber" />
            )}
            {attempt.suggestion && (
              <p className="text-xs leading-5 text-slate-500">建议：{attempt.suggestion}</p>
            )}
          </div>
        )}
      </div>
    </div>
  )
}

function CommentsTab() {
  return (
    <div className="rounded-xl border border-slate-200 bg-white px-4 py-4 md:px-5">
      <div className="flex items-center justify-between">
        <p className="text-sm font-medium text-slate-700">评论</p>
        <span className="rounded-full bg-amber-50 px-2 py-0.5 text-[11px] text-amber-700">开发中</span>
      </div>

      <div className="mt-3 flex gap-3">
        <div className="flex h-8 w-8 shrink-0 items-center justify-center rounded-full bg-slate-100 text-xs text-slate-400">
          我
        </div>
        <div className="flex-1">
          <textarea
            disabled
            rows={3}
            placeholder="评论功能开发中，先占个位…"
            className="w-full resize-none rounded-xl border border-slate-200 bg-slate-50 px-3 py-2 text-sm text-slate-400 outline-none"
          />
          <div className="mt-1 flex items-center justify-between">
            <span className="text-[11px] text-slate-400">后续支持多用户评论和回复</span>
            <button
              type="button"
              disabled
              className="rounded-lg bg-slate-200 px-3 py-1.5 text-xs text-slate-400"
            >
              发布
            </button>
          </div>
        </div>
      </div>

      <div className="mt-4 rounded-lg border border-dashed border-slate-200 px-4 py-8 text-center">
        <p className="text-sm text-slate-500">还没有评论</p>
        <p className="mt-1 text-xs text-slate-400">评论功能上线后，这里会按时间展示大家的讨论。</p>
      </div>
    </div>
  )
}

function PointLine({ title, points, tone }: { title: string; points: string[]; tone: 'brand' | 'amber' }) {
  return (
    <p className="text-xs leading-5 text-slate-500">
      <span className={tone === 'brand' ? 'text-brand-600' : 'text-amber-600'}>{title}：</span>
      {points.join('；')}
    </p>
  )
}

function ReferenceCard({
  referenceAnswer,
  keyPoints,
  open,
  onToggle,
}: {
  referenceAnswer: string | null
  keyPoints: string[]
  open: boolean
  onToggle: () => void
}) {
  if (!referenceAnswer && keyPoints.length === 0) {
    return null
  }
  return (
    <div className="rounded-xl border border-slate-200 bg-white">
      <button
        type="button"
        onClick={onToggle}
        className="flex w-full items-center justify-between px-4 py-2.5 text-sm font-medium text-slate-600"
      >
        <span className="flex items-center gap-1.5">
          <Sparkles size={14} className="text-brand-600" />
          参考答案与关键要点
        </span>
        {open ? <ChevronUp size={15} /> : <ChevronDown size={15} />}
      </button>
      {open && (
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
          {referenceAnswer && <MarkdownContent content={referenceAnswer} />}
          <p className="mt-2 text-[11px] text-slate-400">AI 生成，仅供复习参考</p>
        </div>
      )}
    </div>
  )
}

function scoreClass(score: number): string {
  if (score >= 4) return 'text-brand-700'
  if (score === 3) return 'text-amber-600'
  return 'text-rose-600'
}

function scoreDotClass(score: number): string {
  if (score >= 4) return 'bg-brand-500'
  if (score === 3) return 'bg-amber-500'
  return 'bg-rose-500'
}

export default QuestionDetailPage
