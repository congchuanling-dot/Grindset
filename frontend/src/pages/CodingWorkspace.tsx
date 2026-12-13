import { errMessage } from '../utils/error'
import { AlertCircle, ArrowLeft, Clock, ExternalLink, FileText, Lightbulb, Loader2 } from 'lucide-react'
import { useCallback, useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import {
  getCodingDetail,
  getCodingReviews,
  questionTagLabel,
  reviewCode,
  runCode,
  type CodeLanguage,
  type CodeRunResult,
  type CodingDetail,
  type CodingReviewResult,
  type CodingReviewView,
  type QuestionStatus,
} from '../api/questionBank'
import MarkdownContent from '../components/MarkdownContent'
import CodeEditorPanel from '../components/questions/CodeEditorPanel'
import { difficultyClass, difficultyLabel } from '../components/questions/QuestionBadges'
import SimilarQuestions from '../components/questions/SimilarQuestions'

const PROGRESS_LABELS: Record<QuestionStatus, string> = {
  TODO: '未作答',
  DONE: '已掌握',
  WRONG: '待改进',
}

export interface CodingWorkspaceProps {
  questionId: string
}

/**
 * 编程题工作台:左侧题面,右侧 Monaco 编辑器。
 * 用户写完整 main、自己构造输入并运行;点「AI 点评」由大模型检查逻辑与边界。
 */
function CodingWorkspace({ questionId }: CodingWorkspaceProps) {
  const navigate = useNavigate()

  const [detail, setDetail] = useState<CodingDetail | null>(null)
  const [reviews, setReviews] = useState<CodingReviewView[]>([])
  const [loading, setLoading] = useState(true)
  const [loadError, setLoadError] = useState<string | null>(null)

  const [language, setLanguage] = useState<CodeLanguage>('JAVA')
  const [codes, setCodes] = useState<Partial<Record<CodeLanguage, string>>>({})

  const [running, setRunning] = useState(false)
  const [reviewing, setReviewing] = useState(false)
  const [actionError, setActionError] = useState<string | null>(null)
  const [runResult, setRunResult] = useState<CodeRunResult | null>(null)
  const [reviewResult, setReviewResult] = useState<CodingReviewResult | null>(null)

  useEffect(() => {
    let cancelled = false
    setLoading(true)
    setLoadError(null)

    Promise.all([getCodingDetail(questionId), getCodingReviews(questionId)])
      .then(([coding, history]) => {
        if (cancelled) return
        setDetail(coding)
        setReviews(history)
        setCodes({
          JAVA: coding.starterCode.JAVA ?? '',
          PYTHON: coding.starterCode.PYTHON ?? '',
        })
        if (!coding.starterCode.JAVA && coding.starterCode.PYTHON) {
          setLanguage('PYTHON')
        }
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
  }, [questionId])

  const code = codes[language] ?? ''

  function changeCode(next: string) {
    setCodes((prev) => ({ ...prev, [language]: next }))
  }

  const run = useCallback(async () => {
    if (!detail || running || reviewing) return
    setRunning(true)
    setActionError(null)
    try {
      setRunResult(await runCode(questionId, language, code))
      setReviewResult(null)
    } catch (e) {
      setActionError(errMessage(e))
    } finally {
      setRunning(false)
    }
  }, [code, detail, language, questionId, reviewing, running])

  const review = useCallback(async () => {
    if (!detail || running || reviewing) return
    setReviewing(true)
    setActionError(null)
    try {
      const result = await reviewCode(questionId, language, code)
      setReviewResult(result)
      setRunResult(null)
      setDetail((prev) => (prev ? { ...prev, status: result.progressStatus } : prev))
      setReviews((prev) => [
        {
          id: result.createdAt ?? String(Date.now()),
          code,
          score: result.score,
          hitPoints: result.hitPoints,
          missedPoints: result.missedPoints,
          comment: result.comment,
          suggestion: result.suggestion,
          createdAt: result.createdAt,
        },
        ...prev,
      ])
    } catch (e) {
      setActionError(errMessage(e))
    } finally {
      setReviewing(false)
    }
  }, [code, detail, language, questionId, reviewing, running])

  return (
    <div className="flex h-full flex-col overflow-hidden bg-slate-50">
      <header className="flex shrink-0 items-center gap-2 border-b border-slate-200 bg-white px-4 py-2.5 md:px-6">
        <button
          type="button"
          onClick={() => navigate('/questions/coding')}
          className="flex items-center gap-1 rounded-lg px-2 py-1 text-xs text-slate-500 transition hover:bg-slate-100 hover:text-slate-700"
        >
          <ArrowLeft size={14} />
          返回编程题
        </button>
        {detail && (
          <div className="ml-1 flex min-w-0 flex-wrap items-center gap-1.5">
            <h1 className="truncate text-sm font-semibold text-slate-800">{detail.title}</h1>
            <span className="rounded-full bg-slate-100 px-2 py-0.5 text-[11px] text-slate-600">
              {detail.domain}
            </span>
            <span className={`rounded-full px-2 py-0.5 text-[11px] ${difficultyClass(detail.difficulty)}`}>
              {difficultyLabel(detail.difficulty)}
            </span>
            {(detail.tags ?? []).filter((entry) => entry !== 'CODETOP').slice(0, 3).map((entry) => (
              <span key={entry} className="rounded-full bg-amber-50 px-2 py-0.5 text-[11px] text-amber-700">
                {questionTagLabel(entry)}
              </span>
            ))}
            <span className="rounded-full bg-brand-50 px-2 py-0.5 text-[11px] text-brand-700">
              自由运行
            </span>
            <span className="rounded-full bg-slate-100 px-2 py-0.5 text-[11px] text-slate-600">
              {PROGRESS_LABELS[detail.status]}
            </span>
            {(detail.companies ?? []).length > 0 && (
              <span className="truncate rounded-full bg-slate-100 px-2 py-0.5 text-[11px] text-slate-500">
                考察公司 {(detail.companies ?? []).slice(0, 2).join(' / ')}
                {(detail.companies ?? []).length > 2 ? ` +${(detail.companies ?? []).length - 2}` : ''}
              </span>
            )}
            {detail.leetcodeSlug && (
              <a
                href={`https://leetcode.cn/problems/${detail.leetcodeSlug}/`}
                target="_blank"
                rel="noreferrer"
                className="flex items-center gap-0.5 rounded-full border border-slate-200 px-2 py-0.5 text-[11px] text-slate-500 transition hover:border-brand-300 hover:text-brand-700"
              >
                力扣原题
                <ExternalLink size={10} />
              </a>
            )}
          </div>
        )}
      </header>

      {loading ? (
        <div className="flex flex-1 items-center justify-center gap-2 text-xs text-slate-400">
          <Loader2 size={14} className="animate-spin" />
          加载中…
        </div>
      ) : loadError || !detail ? (
        <div className="flex flex-1 flex-col items-center justify-center gap-3 text-center">
          <AlertCircle size={22} className="text-rose-500" />
          <p className="text-sm text-slate-600">{loadError || '题目不存在或已下架'}</p>
          <button
            type="button"
            onClick={() => navigate('/questions/coding')}
            className="rounded-lg border border-slate-200 bg-white px-3 py-1.5 text-sm text-slate-600"
          >
            返回编程题
          </button>
        </div>
      ) : (
        <div className="grid min-h-0 flex-1 grid-cols-1 gap-3 overflow-y-auto p-3 lg:grid-cols-2 lg:overflow-hidden">
          {/* 左侧:题面与点评历史 */}
          <section className="flex min-h-0 flex-col overflow-hidden rounded-xl border border-slate-200 bg-white">
            <div className="flex shrink-0 items-center gap-1.5 border-b border-slate-200 px-4 py-2.5">
              <FileText size={14} className="text-brand-600" />
              <p className="text-xs font-semibold text-slate-700">题目描述</p>
              <span className="ml-auto text-[11px] text-slate-400">
                时限 {detail.timeLimitMs || 5000}ms · 内存 {detail.memoryLimitMb || 256}MB
              </span>
            </div>

            <div className="min-h-0 flex-1 overflow-y-auto px-4 py-4">
              <MarkdownContent content={normalizeQuestionContent(detail.content)} />

              <div className="mt-4 rounded-lg border border-brand-100 bg-brand-50/60 px-3 py-2.5">
                <p className="flex items-center gap-1.5 text-[11px] font-medium text-brand-700">
                  <Lightbulb size={12} />
                  开放式编码
                </p>
                <p className="mt-1 text-[11px] leading-5 text-slate-600">
                  平台不提供测试用例。请在自己的 main 里构造输入、调用解法，用控制台输出结果；
                  点「AI 点评」会检查逻辑是否正确、有没有漏掉的边界或潜在 bug。
                </p>
              </div>

              <div className="mt-4">
                <SimilarQuestions
                  questionId={detail.id}
                  judgeMode="CODING"
                  pathPrefix="/questions/coding"
                  compact
                />
              </div>

              {reviews.length > 0 && (
                <div className="mt-6">
                  <p className="flex items-center gap-1.5 text-xs font-semibold text-slate-700">
                    <Clock size={13} className="text-slate-400" />
                    点评历史（最近 {reviews.length} 次）
                  </p>
                  <div className="mt-2 space-y-1.5">
                    {reviews.map((item) => (
                      <div key={item.id} className="rounded-lg border border-slate-200 bg-slate-50 px-2.5 py-1.5">
                        <div className="flex items-center gap-2">
                          <span className="rounded-full bg-amber-50 px-2 py-0.5 text-[11px] font-medium text-amber-700">
                            {item.score} / 5
                          </span>
                          <span className="ml-auto text-[11px] text-slate-400">{item.createdAt ?? ''}</span>
                        </div>
                        {item.comment && (
                          <p className="mt-1 text-[11px] leading-5 text-slate-600">{item.comment}</p>
                        )}
                      </div>
                    ))}
                  </div>
                </div>
              )}
            </div>
          </section>

          {/* 右侧:编辑器 + 操作 + 结果 */}
          <CodeEditorPanel
            language={language}
            onLanguageChange={setLanguage}
            code={code}
            onCodeChange={changeCode}
            onRun={() => void run()}
            onReview={() => void review()}
            running={running}
            reviewing={reviewing}
            error={actionError}
            consoleResult={runResult}
            result={reviewResult ? toAnswerResult(reviewResult) : null}
          />
        </div>
      )}
    </div>
  )
}

function toAnswerResult(result: CodingReviewResult) {
  return {
    score: result.score,
    hitPoints: result.hitPoints,
    missedPoints: result.missedPoints,
    comment: result.comment,
    suggestion: result.suggestion,
    runStatus: result.runStatus,
    stdout: result.stdout,
    stderr: result.stderr,
    exitCode: result.exitCode,
    runtimeMs: result.runtimeMs,
  }
}

/**
 * 题面既可能是 Markdown(带配图、代码块),也可能是带换行的纯文本。
 * 纯文本的单个换行在 Markdown 里会被合并成一行,这里补成硬换行,保留原有断行。
 */
function normalizeQuestionContent(content: string): string {
  const lines = content.replace(/\r\n/g, '\n').split('\n')
  let inFence = false
  return lines
    .map((line) => {
      const isFence = /^\s*```/.test(line)
      if (isFence) inFence = !inFence
      if (inFence || isFence || !line.trim()) return line
      if (/^\s*(#{1,6}\s|[-*+]\s|\d+\.\s|\||>)/.test(line)) return line
      return `${line}  `
    })
    .join('\n')
}

export default CodingWorkspace
