import { errMessage } from '../utils/error'
import {
  AlertCircle,
  ArrowLeft,
  CalendarDays,
  ChevronRight,
  Clock3,
  Code2,
  FileText,
  Loader2,
  RotateCcw,
  Sparkles,
} from 'lucide-react'
import { useEffect, useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router-dom'
import {
  getInterview,
  retryInterview,
  type InterviewDetail,
  type InterviewQuestion,
} from '../api/interview'
import { ReportContent } from '../components/interview-room/ReportDialog'
import { QuestionStatus, SessionStatus } from '../constants/status'

const STYLE_LABELS: Record<string, string> = {
  pressure: '压力面',
  middle: '常规面',
  relaxed: '轻松面',
}

/**
 * 单场面试复盘页：概览 + 报告 + 逐题对话 + 代码结果 + 弱项。
 * 已结束的面试不再进面试间，从这里完整回看。
 */
function InterviewReviewPage() {
  const { id } = useParams<{ id: string }>()
  const navigate = useNavigate()
  const [detail, setDetail] = useState<InterviewDetail | null>(null)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [retrying, setRetrying] = useState(false)

  useEffect(() => {
    if (!id) return
    let cancelled = false
    setLoading(true)
    setError(null)
    getInterview(id)
      .then((data) => {
        if (!cancelled) setDetail(data)
      })
      .catch((e: unknown) => {
        if (!cancelled) setError(errMessage(e, '加载面试复盘失败'))
      })
      .finally(() => {
        if (!cancelled) setLoading(false)
      })
    return () => {
      cancelled = true
    }
  }, [id])

  async function handleRetry() {
    if (!id || retrying) return
    setRetrying(true)
    setError(null)
    try {
      const created = await retryInterview(id)
      navigate(`/interview/${created.id}`)
    } catch (e) {
      setError(errMessage(e, '重新开始面试失败'))
    } finally {
      setRetrying(false)
    }
  }

  if (loading) {
    return (
      <div className="flex h-full items-center justify-center gap-2 bg-slate-50 text-xs text-slate-400">
        <Loader2 size={16} className="animate-spin" />
        加载复盘…
      </div>
    )
  }

  if (error || !detail) {
    return (
      <div className="flex h-full flex-col items-center justify-center gap-3 bg-slate-50 text-center">
        <AlertCircle size={24} className="text-rose-500" />
        <p className="text-sm text-slate-600">{error || '面试记录不存在'}</p>
        <Link
          to="/records"
          className="rounded-lg border border-slate-200 bg-white px-3 py-1.5 text-sm text-slate-600"
        >
          返回面试记录
        </Link>
      </div>
    )
  }

  const finished = detail.status === SessionStatus.FINISHED
  const questions = detail.questions.filter((item) => item.status !== QuestionStatus.ABANDONED)

  return (
    <div className="h-full overflow-y-auto bg-slate-50">
      <div className="mx-auto max-w-5xl px-4 pb-10 pt-5 md:px-8">
        <div className="flex items-center justify-between gap-2">
          <Link
            to="/records"
            className="flex items-center gap-1 rounded-lg px-2 py-1 text-xs text-slate-500 transition hover:bg-white hover:text-slate-700"
          >
            <ArrowLeft size={14} />
            返回面试记录
          </Link>
          <button
            type="button"
            onClick={() => void handleRetry()}
            disabled={retrying}
            className="flex items-center gap-1.5 rounded-lg bg-brand-600 px-3.5 py-2 text-sm font-medium text-white transition hover:bg-brand-700 disabled:opacity-60"
          >
            {retrying ? <Loader2 size={14} className="animate-spin" /> : <RotateCcw size={14} />}
            {retrying ? '正在创建…' : '再练一次'}
          </button>
        </div>

        <section className="mt-3 rounded-xl border border-slate-200 bg-white px-4 py-4 md:px-5">
          <div className="flex flex-wrap items-start justify-between gap-3">
            <div className="min-w-0">
              <h1 className="text-lg font-semibold leading-7 text-slate-800">
                {detail.position}
                {detail.company && (
                  <span className="ml-2 rounded-full bg-slate-100 px-2 py-0.5 align-middle text-[11px] font-normal text-slate-500">
                    {detail.company}
                  </span>
                )}
              </h1>
              <div className="mt-1.5 flex flex-wrap items-center gap-x-3 gap-y-1 text-xs text-slate-400">
                <span className="flex items-center gap-1">
                  <FileText size={11} />
                  {detail.resumeFileName}
                </span>
                <span>{STYLE_LABELS[detail.style] ?? detail.style}</span>
                {detail.round && <span>{detail.round}</span>}
                <span className="flex items-center gap-1">
                  <CalendarDays size={11} />
                  {detail.createdAt}
                </span>
                {detail.durationMinutes != null && (
                  <span className="flex items-center gap-1">
                    <Clock3 size={11} />
                    {detail.durationMinutes} 分钟
                  </span>
                )}
              </div>
            </div>
            <div className="flex shrink-0 items-center gap-2">
              {finished ? (
                <span className="rounded-full bg-brand-50 px-2.5 py-1 text-xs font-medium text-brand-700">
                  {detail.overallScore != null ? `总分 ${detail.overallScore}` : '已结束'}
                </span>
              ) : (
                <span className="rounded-full bg-amber-50 px-2.5 py-1 text-xs font-medium text-amber-700">
                  进行中
                </span>
              )}
              <span className="text-xs text-slate-400">
                {detail.completedQuestions}/{detail.questionCount} 题
              </span>
            </div>
          </div>
        </section>

        {!finished && (
          <div className="mt-3 flex flex-wrap items-center gap-2 rounded-xl border border-amber-200 bg-amber-50 px-4 py-3 text-xs text-amber-800">
            <AlertCircle size={14} className="shrink-0" />
            <span className="flex-1">这场面试还在进行中，下面是已经完成的部分。</span>
            <button
              type="button"
              onClick={() => navigate(`/interview/${detail.id}`)}
              className="flex items-center gap-1 rounded-lg bg-amber-600 px-2.5 py-1.5 text-[11px] font-medium text-white transition hover:bg-amber-700"
            >
              继续面试
              <ChevronRight size={12} />
            </button>
          </div>
        )}

        <div className="mt-3 grid gap-3 lg:grid-cols-[1fr_340px]">
          <section className="rounded-xl border border-slate-200 bg-white px-4 py-4 md:px-5">
            <div className="mb-3 flex items-center gap-1.5">
              <Sparkles size={14} className="text-brand-600" />
              <p className="text-sm font-medium text-slate-700">面试复盘</p>
            </div>
            {detail.report ? (
              <ReportContent report={detail.report} sessionId={detail.id} />
            ) : (
              <div className="rounded-lg border border-dashed border-slate-200 px-4 py-8 text-center">
                <p className="text-sm text-slate-500">本场还没有生成复盘报告</p>
                <p className="mt-1 text-xs text-slate-400">
                  可能没有完成任何题目，或者报告生成失败；可以重新练一场。
                </p>
              </div>
            )}
          </section>

          <aside className="space-y-3">
            <section className="rounded-xl border border-slate-200 bg-white px-4 py-3">
              <p className="text-xs font-semibold text-slate-700">本场配置</p>
              <dl className="mt-2 space-y-1.5 text-[11px]">
                <div className="flex justify-between gap-2">
                  <dt className="text-slate-400">岗位级别</dt>
                  <dd className="text-slate-600">{detail.jobLevel || '未指定'}</dd>
                </div>
                <div className="flex justify-between gap-2">
                  <dt className="text-slate-400">面试风格</dt>
                  <dd className="text-slate-600">{STYLE_LABELS[detail.style] ?? detail.style}</dd>
                </div>
                <div className="flex justify-between gap-2">
                  <dt className="text-slate-400">手撕代码</dt>
                  <dd className="text-slate-600">{detail.codingEnabled ? '包含' : '不包含'}</dd>
                </div>
                <div className="flex justify-between gap-2">
                  <dt className="text-slate-400">侧重点</dt>
                  <dd className="text-right text-slate-600">
                    {detail.focus.length > 0 ? detail.focus.join('、') : '未指定'}
                  </dd>
                </div>
              </dl>
            </section>

            <section className="rounded-xl border border-slate-200 bg-white px-4 py-3">
              <p className="text-xs font-semibold text-slate-700">题目得分</p>
              <div className="mt-2 space-y-1.5">
                {questions.length === 0 ? (
                  <p className="text-[11px] text-slate-400">还没有完成的题目</p>
                ) : (
                  questions.map((question) => (
                    <div key={question.id} className="flex items-center gap-2 text-[11px]">
                      <span className="w-8 shrink-0 text-slate-400">第 {question.seq} 题</span>
                      <span className="min-w-0 flex-1 truncate text-slate-600">
                        {question.type === 'CODING' ? question.codingTitle || '手撕代码' : '问答题'}
                      </span>
                      <span className={scoreTextClass(question.score)}>
                        {question.score != null ? `${question.score}/5` : '—'}
                      </span>
                    </div>
                  ))
                )}
              </div>
            </section>
          </aside>
        </div>

        <section className="mt-3 rounded-xl border border-slate-200 bg-white">
          <div className="flex items-center gap-1.5 border-b border-slate-200 px-4 py-3 md:px-5">
            <Sparkles size={14} className="text-brand-600" />
            <p className="text-sm font-medium text-slate-700">逐题复盘</p>
            <span className="ml-auto text-[11px] text-slate-400">{questions.length} 道题</span>
          </div>
          <div className="divide-y divide-slate-100">
            {questions.length === 0 ? (
              <p className="px-4 py-8 text-center text-xs text-slate-400">还没有完成的题目</p>
            ) : (
              questions.map((question) => (
                <QuestionReviewCard key={question.id} question={question} />
              ))
            )}
          </div>
        </section>
      </div>
    </div>
  )
}

function QuestionReviewCard({ question }: { question: InterviewQuestion }) {
  const messages = question.messages ?? []
  return (
    <article className="px-4 py-4 md:px-5">
      <div className="flex flex-wrap items-center gap-1.5">
        <span className="text-xs font-semibold text-slate-700">第 {question.seq} 题</span>
        <span className="rounded-full bg-slate-100 px-2 py-0.5 text-[10px] text-slate-500">
          {question.type === 'CODING' ? '手撕代码' : '问答题'}
        </span>
        {question.competency && (
          <span className="rounded-full bg-brand-50 px-2 py-0.5 text-[10px] text-brand-700">
            {question.competency}
          </span>
        )}
        <span className={`ml-auto text-xs font-semibold ${scoreTextClass(question.score)}`}>
          {question.score != null ? `${question.score} / 5` : '未评分'}
        </span>
      </div>

      {question.knowledgePoints.length > 0 && (
        <div className="mt-1.5 flex flex-wrap gap-1">
          {question.knowledgePoints.map((point) => (
            <span key={point} className="rounded-full bg-slate-100 px-1.5 py-0.5 text-[10px] text-slate-500">
              {point}
            </span>
          ))}
        </div>
      )}

      <div className="mt-3 space-y-2">
        {messages.map((message) => (
          <MessageBubble key={message.id} message={message} />
        ))}
      </div>

      {question.codingTitle && (
        <div className="mt-3 rounded-lg border border-slate-200 bg-slate-50 px-3 py-2 text-[11px] text-slate-600">
          <span className="flex items-center gap-1 font-medium text-slate-700">
            <Code2 size={12} />
            {question.codingTitle}
          </span>
          <div className="mt-1 flex flex-wrap items-center gap-3 text-slate-500">
            <span>判题：{question.judgeStatus || '未运行'}</span>
            {question.passed != null && question.total != null && (
              <span>
                用例 {question.passed}/{question.total}
              </span>
            )}
          </div>
        </div>
      )}

      {question.comment && (
        <p className="mt-2 rounded-lg border border-slate-200 bg-white px-3 py-2 text-[11px] leading-5 text-slate-600">
          点评：{question.comment}
        </p>
      )}
      {question.jdGap && (
        <p className="mt-1.5 rounded-lg border border-amber-100 bg-amber-50/60 px-3 py-2 text-[11px] leading-5 text-amber-800">
          JD 差距：{question.jdGap}
        </p>
      )}
      {question.suggestion && (
        <p className="mt-1.5 rounded-lg border border-brand-100 bg-brand-50/50 px-3 py-2 text-[11px] leading-5 text-brand-800">
          建议：{question.suggestion}
        </p>
      )}
    </article>
  )
}

function MessageBubble({ message }: { message: InterviewQuestion['messages'][number] }) {
  const isUser = message.role === 'USER'
  const isFollowUp = message.type === 'FOLLOW_UP'
  const isFeedback = message.type === 'FEEDBACK'
  const label = isUser ? '我的回答' : isFollowUp ? '追问' : isFeedback ? '点评' : '面试官'
  const tone = isUser
    ? 'border-brand-100 bg-brand-50/40 text-slate-700'
    : isFeedback
      ? 'border-amber-100 bg-amber-50/50 text-slate-600'
      : 'border-slate-200 bg-slate-50 text-slate-700'

  return (
    <div className={`rounded-lg border px-3 py-2 ${tone}`}>
      <p className="text-[10px] font-medium text-slate-400">{label}</p>
      <p className="mt-0.5 whitespace-pre-wrap text-xs leading-5">{message.content}</p>
    </div>
  )
}

function scoreTextClass(score: number | null): string {
  if (score == null) return 'text-slate-400'
  if (score >= 4) return 'text-brand-700'
  if (score === 3) return 'text-amber-600'
  return 'text-rose-600'
}

export default InterviewReviewPage
