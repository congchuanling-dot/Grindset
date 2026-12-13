import { errMessage } from '../utils/error'
import {
  AlertCircle,
  CalendarDays,
  ChevronLeft,
  ChevronRight,
  Clock3,
  FileText,
  History,
  Loader2,
  Plus,
  Search,
  Trash2,
  TrendingUp,
} from 'lucide-react'
import { useEffect, useMemo, useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import {
  deleteInterview,
  getInterviewStats,
  listInterviews,
  type InterviewListParams,
  type InterviewStats,
  type InterviewSummary,
} from '../api/interview'
import { listResumes, type ResumeSummary } from '../api/resume'
import { SessionStatus } from '../constants/status'

const PAGE_SIZE = 8

const STYLE_LABELS: Record<string, string> = {
  pressure: '压力面',
  middle: '常规面',
  relaxed: '轻松面',
}

const DIMENSION_LABELS: Record<string, string> = {
  technical: '技术深度',
  logic: '逻辑表达',
  project: '项目经验',
  communication: '沟通表达',
  基础: '基础',
  项目: '项目',
  系统设计: '系统设计',
  表达: '表达',
  编码: '编码',
}

/**
 * 面试记录 = 练习档案：概览 + 趋势 + 高频弱项 + 可筛选的历史会话。
 * 已结束的会话进入独立复盘页，进行中的继续回面试间。
 */
function InterviewRecordsPage() {
  const navigate = useNavigate()

  const [resumes, setResumes] = useState<ResumeSummary[]>([])
  const [selectedResumeIds, setSelectedResumeIds] = useState<string[]>([])
  const [sessions, setSessions] = useState<InterviewSummary[]>([])
  const [total, setTotal] = useState(0)
  const [page, setPage] = useState(1)
  const [stats, setStats] = useState<InterviewStats | null>(null)
  const [loadingResumes, setLoadingResumes] = useState(true)
  const [loadingSessions, setLoadingSessions] = useState(true)
  const [loadingStats, setLoadingStats] = useState(true)
  const [deletingId, setDeletingId] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)

  const [keyword, setKeyword] = useState('')
  const [debouncedKeyword, setDebouncedKeyword] = useState('')
  const [statusFilter, setStatusFilter] = useState<'all' | '0' | '1'>('all')
  const [minScore, setMinScore] = useState('')
  const [maxScore, setMaxScore] = useState('')
  const [fromDate, setFromDate] = useState('')
  const [toDate, setToDate] = useState('')
  const [sort, setSort] = useState<NonNullable<InterviewListParams['sort']>>('createdAt_desc')

  const filtered = useMemo(
    () =>
      Boolean(
        selectedResumeIds.length ||
          debouncedKeyword ||
          statusFilter !== 'all' ||
          minScore ||
          maxScore ||
          fromDate ||
          toDate,
      ),
    [selectedResumeIds, debouncedKeyword, statusFilter, minScore, maxScore, fromDate, toDate],
  )

  useEffect(() => {
    let cancelled = false
    listResumes()
      .then((list) => {
        if (!cancelled) setResumes(list)
      })
      .catch((e: unknown) => {
        if (!cancelled) setError(errMessage(e, '加载简历失败'))
      })
      .finally(() => {
        if (!cancelled) setLoadingResumes(false)
      })
    return () => {
      cancelled = true
    }
  }, [])

  useEffect(() => {
    let cancelled = false
    setLoadingStats(true)
    getInterviewStats()
      .then((data) => {
        if (!cancelled) setStats(data)
      })
      .catch(() => {
        // 统计失败不阻断列表
      })
      .finally(() => {
        if (!cancelled) setLoadingStats(false)
      })
    return () => {
      cancelled = true
    }
  }, [])

  useEffect(() => {
    const timer = window.setTimeout(() => {
      setDebouncedKeyword(keyword.trim())
      setPage(1)
    }, 300)
    return () => window.clearTimeout(timer)
  }, [keyword])

  useEffect(() => {
    let cancelled = false
    setLoadingSessions(true)
    setError(null)
    const params: InterviewListParams = {
      page,
      size: PAGE_SIZE,
      resumeIds: selectedResumeIds,
      status: statusFilter === 'all' ? undefined : Number(statusFilter),
      keyword: debouncedKeyword || undefined,
      minScore: minScore === '' ? undefined : Number(minScore),
      maxScore: maxScore === '' ? undefined : Number(maxScore),
      from: fromDate || undefined,
      to: toDate || undefined,
      sort,
    }
    listInterviews(params)
      .then((result) => {
        if (cancelled) return
        setSessions(result.items)
        setTotal(result.total)
      })
      .catch((e: unknown) => {
        if (!cancelled) setError(errMessage(e, '加载面试记录失败'))
      })
      .finally(() => {
        if (!cancelled) setLoadingSessions(false)
      })
    return () => {
      cancelled = true
    }
  }, [
    page,
    selectedResumeIds,
    statusFilter,
    debouncedKeyword,
    minScore,
    maxScore,
    fromDate,
    toDate,
    sort,
  ])

  function toggleResume(id: string) {
    setPage(1)
    setSelectedResumeIds((prev) =>
      prev.includes(id) ? prev.filter((item) => item !== id) : [...prev, id],
    )
  }

  function clearFilters() {
    setSelectedResumeIds([])
    setKeyword('')
    setDebouncedKeyword('')
    setStatusFilter('all')
    setMinScore('')
    setMaxScore('')
    setFromDate('')
    setToDate('')
    setPage(1)
  }

  async function refreshStats() {
    try {
      setStats(await getInterviewStats())
    } catch {
      // 统计刷新失败不影响列表
    }
  }

  async function handleDelete(id: string) {
    if (deletingId) return
    if (!window.confirm('删除后不可恢复，确定删除这场面试吗？')) return
    setDeletingId(id)
    setError(null)
    try {
      await deleteInterview(id)
      setSessions((prev) => prev.filter((item) => item.id !== id))
      setTotal((prev) => Math.max(0, prev - 1))
      void refreshStats()
    } catch (e) {
      setError(errMessage(e, '删除面试记录失败'))
    } finally {
      setDeletingId(null)
    }
  }

  function openSession(session: InterviewSummary) {
    if (session.status === SessionStatus.FINISHED) {
      navigate(`/records/${session.id}`)
    } else {
      navigate(`/interview/${session.id}`)
    }
  }

  const totalPages = Math.max(1, Math.ceil(total / PAGE_SIZE))

  return (
    <div className="flex h-full flex-col overflow-hidden bg-slate-50">
      <header className="shrink-0 border-b border-slate-200/80 bg-white px-4 py-5 md:px-8">
        <div className="flex flex-wrap items-start justify-between gap-3">
          <div>
            <h1 className="flex items-center gap-2 text-[22px] font-semibold leading-tight tracking-[-0.02em] text-slate-900">
              <History size={18} className="text-brand-700" />
              面试记录
            </h1>
            <p className="mt-1.5 text-sm text-slate-500">
              每场面试的题目、回答、评分和复盘都会自动保存；这里也是你的练习档案。
            </p>
          </div>
          <Link
            to="/interview"
            className="flex items-center gap-1.5 rounded-lg bg-brand-600 px-3.5 py-2 text-sm font-medium text-white transition hover:bg-brand-700"
          >
            <Plus size={15} />
            开始新面试
          </Link>
        </div>
      </header>

      <div className="min-h-0 flex-1 overflow-y-auto p-4 md:p-8">
        {error && (
          <div className="mb-4 flex items-start gap-2 rounded-lg border border-rose-200 bg-rose-50 px-3 py-2 text-sm text-rose-700">
            <AlertCircle size={16} className="mt-0.5 shrink-0" />
            <span className="flex-1">{error}</span>
            <button
              type="button"
              className="text-xs text-rose-500 hover:text-rose-700"
              onClick={() => setError(null)}
            >
              关闭
            </button>
          </div>
        )}

        <Overview stats={stats} loading={loadingStats} />

        {stats && (
          <div className="mt-3 grid gap-3 lg:grid-cols-[1.6fr_1fr]">
            <TrendCard stats={stats} />
            <WeaknessCard stats={stats} />
          </div>
        )}

        <div className="mt-4 grid gap-4 lg:grid-cols-[240px_1fr]">
          <aside className="min-w-0">
            <div className="rounded-xl border border-slate-200 bg-white p-3">
              <div className="flex items-center justify-between">
                <span className="text-xs font-medium text-slate-500">按简历筛选</span>
                {selectedResumeIds.length > 0 && (
                  <button
                    type="button"
                    onClick={() => {
                      setSelectedResumeIds([])
                      setPage(1)
                    }}
                    className="text-[11px] text-brand-600 hover:text-brand-700"
                  >
                    清空
                  </button>
                )}
              </div>

              <button
                type="button"
                onClick={() => {
                  setSelectedResumeIds([])
                  setPage(1)
                }}
                className={`mt-2 flex w-full items-center justify-between rounded-lg px-2 py-1.5 text-left text-xs transition ${
                  selectedResumeIds.length === 0
                    ? 'bg-brand-50 font-medium text-brand-700'
                    : 'text-slate-600 hover:bg-slate-50'
                }`}
              >
                全部简历
              </button>

              {loadingResumes ? (
                <div className="flex items-center gap-2 px-2 py-3 text-xs text-slate-400">
                  <Loader2 size={13} className="animate-spin" />
                  加载简历…
                </div>
              ) : resumes.length === 0 ? (
                <p className="px-2 py-3 text-xs leading-5 text-slate-400">
                  还没有简历，
                  <Link to="/resume" className="text-brand-600 hover:text-brand-700">
                    去上传
                  </Link>
                </p>
              ) : (
                <ul className="mt-1 max-h-72 space-y-0.5 overflow-y-auto">
                  {resumes.map((resume) => {
                    const checked = selectedResumeIds.includes(resume.id)
                    return (
                      <li key={resume.id}>
                        <label className="flex cursor-pointer items-start gap-2 rounded-lg px-2 py-1.5 text-xs text-slate-600 transition hover:bg-slate-50">
                          <input
                            type="checkbox"
                            checked={checked}
                            onChange={() => toggleResume(resume.id)}
                            className="mt-0.5 h-3.5 w-3.5 shrink-0 accent-brand-600"
                          />
                          <span className="min-w-0">
                            <span className="block truncate" title={resume.fileName}>
                              {resume.fileName}
                            </span>
                            {resume.parseStatus !== 1 && (
                              <span className="text-[10px] text-amber-600">解析未完成</span>
                            )}
                          </span>
                        </label>
                      </li>
                    )
                  })}
                </ul>
              )}
            </div>
          </aside>

          <section className="min-w-0">
            <div className="rounded-xl border border-slate-200 bg-white p-3">
              <div className="flex flex-wrap items-center gap-2">
                <label className="relative min-w-[180px] flex-1">
                  <Search
                    size={14}
                    className="pointer-events-none absolute left-2.5 top-1/2 -translate-y-1/2 text-slate-400"
                  />
                  <input
                    value={keyword}
                    onChange={(e) => setKeyword(e.target.value)}
                    placeholder="搜索岗位、公司或简历"
                    className="w-full rounded-lg border border-slate-200 py-1.5 pl-8 pr-2.5 text-xs text-slate-700 outline-none transition focus:border-brand-400"
                  />
                </label>

                <div className="flex rounded-lg border border-slate-200 p-0.5">
                  {[
                    { value: 'all', label: '全部' },
                    { value: '1', label: '已结束' },
                    { value: '0', label: '进行中' },
                  ].map((item) => (
                    <button
                      key={item.value}
                      type="button"
                      onClick={() => {
                        setStatusFilter(item.value as 'all' | '0' | '1')
                        setPage(1)
                      }}
                      className={`rounded-md px-2.5 py-1 text-[11px] transition ${
                        statusFilter === item.value
                          ? 'bg-brand-50 font-medium text-brand-700'
                          : 'text-slate-500 hover:text-slate-700'
                      }`}
                    >
                      {item.label}
                    </button>
                  ))}
                </div>

                <select
                  value={sort}
                  onChange={(e) => {
                    setSort(e.target.value as NonNullable<InterviewListParams['sort']>)
                    setPage(1)
                  }}
                  className="rounded-lg border border-slate-200 px-2 py-1.5 text-[11px] text-slate-600 outline-none focus:border-brand-400"
                >
                  <option value="createdAt_desc">最新优先</option>
                  <option value="createdAt_asc">最早优先</option>
                  <option value="score_desc">分数从高到低</option>
                  <option value="score_asc">分数从低到高</option>
                </select>

                {filtered && (
                  <button
                    type="button"
                    onClick={clearFilters}
                    className="text-[11px] text-slate-400 hover:text-slate-600"
                  >
                    清除筛选
                  </button>
                )}
              </div>

              <div className="mt-2 flex flex-wrap items-center gap-2 text-[11px] text-slate-500">
                <span className="text-slate-400">分数</span>
                <input
                  value={minScore}
                  onChange={(e) => {
                    setMinScore(e.target.value)
                    setPage(1)
                  }}
                  type="number"
                  min={0}
                  max={100}
                  placeholder="最低"
                  className="w-16 rounded-lg border border-slate-200 px-2 py-1 text-[11px] outline-none focus:border-brand-400"
                />
                <span className="text-slate-300">—</span>
                <input
                  value={maxScore}
                  onChange={(e) => {
                    setMaxScore(e.target.value)
                    setPage(1)
                  }}
                  type="number"
                  min={0}
                  max={100}
                  placeholder="最高"
                  className="w-16 rounded-lg border border-slate-200 px-2 py-1 text-[11px] outline-none focus:border-brand-400"
                />

                <span className="ml-2 text-slate-400">时间</span>
                <input
                  type="date"
                  value={fromDate}
                  onChange={(e) => {
                    setFromDate(e.target.value)
                    setPage(1)
                  }}
                  className="rounded-lg border border-slate-200 px-2 py-1 text-[11px] text-slate-600 outline-none focus:border-brand-400"
                />
                <span className="text-slate-300">—</span>
                <input
                  type="date"
                  value={toDate}
                  onChange={(e) => {
                    setToDate(e.target.value)
                    setPage(1)
                  }}
                  className="rounded-lg border border-slate-200 px-2 py-1 text-[11px] text-slate-600 outline-none focus:border-brand-400"
                />
              </div>
            </div>

            <div className="mt-3 flex items-center justify-between">
              <span className="text-xs text-slate-400">
                共 {total} 场面试
                {filtered && ' · 已筛选'}
              </span>
              <span className="text-[11px] text-slate-400">
                第 {page} / {totalPages} 页
              </span>
            </div>

            {loadingSessions ? (
              <div className="flex h-48 items-center justify-center">
                <Loader2 size={20} className="animate-spin text-brand-600" />
              </div>
            ) : sessions.length === 0 ? (
              <EmptyState filtered={filtered} />
            ) : (
              <div className="mt-3 grid gap-2 lg:grid-cols-2">
                {sessions.map((session) => (
                  <SessionCard
                    key={session.id}
                    session={session}
                    deleting={deletingId === session.id}
                    onOpen={() => openSession(session)}
                    onDelete={() => void handleDelete(session.id)}
                  />
                ))}
              </div>
            )}

            {totalPages > 1 && (
              <div className="mt-4 flex items-center justify-center gap-2">
                <button
                  type="button"
                  disabled={page <= 1}
                  onClick={() => setPage((prev) => Math.max(1, prev - 1))}
                  className="flex items-center gap-1 rounded-lg border border-slate-200 bg-white px-2.5 py-1.5 text-xs text-slate-600 transition hover:bg-slate-50 disabled:cursor-not-allowed disabled:text-slate-300"
                >
                  <ChevronLeft size={14} />
                  上一页
                </button>
                <span className="text-xs tabular-nums text-slate-400">
                  {page} / {totalPages}
                </span>
                <button
                  type="button"
                  disabled={page >= totalPages}
                  onClick={() => setPage((prev) => Math.min(totalPages, prev + 1))}
                  className="flex items-center gap-1 rounded-lg border border-slate-200 bg-white px-2.5 py-1.5 text-xs text-slate-600 transition hover:bg-slate-50 disabled:cursor-not-allowed disabled:text-slate-300"
                >
                  下一页
                  <ChevronRight size={14} />
                </button>
              </div>
            )}
          </section>
        </div>
      </div>
    </div>
  )
}

function Overview({ stats, loading }: { stats: InterviewStats | null; loading: boolean }) {
  const cards = stats
    ? [
        { label: '总场次', value: stats.total, hint: '全部练习' },
        { label: '已结束', value: stats.finished, hint: '可查看复盘' },
        { label: '待继续', value: stats.ongoing, hint: '进行中的面试' },
        { label: '平均分', value: stats.avgScore ?? '—', hint: '已结束场次' },
        { label: '最高分', value: stats.bestScore ?? '—', hint: '历史最好' },
        { label: '近 7 天', value: stats.weekCount, hint: '本周练习' },
      ]
    : []

  return (
    <div className="grid grid-cols-2 gap-2 md:grid-cols-3 xl:grid-cols-6">
      {loading
        ? Array.from({ length: 6 }).map((_, index) => (
            <div
              key={index}
              className="h-[78px] animate-pulse rounded-xl border border-slate-200 bg-white"
            />
          ))
        : cards.map((card) => (
            <div key={card.label} className="rounded-xl border border-slate-200 bg-white px-3.5 py-3">
              <p className="text-[11px] text-slate-400">{card.label}</p>
              <p className="mt-1 text-xl font-semibold tabular-nums text-slate-800">{card.value}</p>
              <p className="mt-0.5 text-[10px] text-slate-400">{card.hint}</p>
            </div>
          ))}
    </div>
  )
}

function TrendCard({ stats }: { stats: InterviewStats }) {
  const points = stats.scoreTrend
  const dimensions = Object.entries(stats.dimensionAvg)

  return (
    <div className="rounded-xl border border-slate-200 bg-white p-4">
      <div className="flex items-center gap-1.5">
        <TrendingUp size={14} className="text-brand-600" />
        <p className="text-xs font-semibold text-slate-700">分数趋势</p>
        <span className="ml-auto text-[10px] text-slate-400">最近 {points.length} 场</span>
      </div>

      {points.length < 2 ? (
        <div className="mt-3 flex h-28 items-center justify-center rounded-lg border border-dashed border-slate-200 text-[11px] text-slate-400">
          再完成一场面试，就能看到分数趋势
        </div>
      ) : (
        <ScoreTrend points={points} />
      )}

      {dimensions.length > 0 && (
        <div className="mt-4 grid gap-x-4 gap-y-1.5 sm:grid-cols-2">
          {dimensions.map(([key, value]) => (
            <div key={key} className="flex items-center gap-2">
              <span className="w-16 shrink-0 truncate text-[10px] text-slate-500">
                {DIMENSION_LABELS[key] ?? key}
              </span>
              <span className="h-1.5 flex-1 overflow-hidden rounded-full bg-slate-100">
                <span
                  className="block h-full rounded-full bg-brand-500"
                  style={{ width: `${Math.max(0, Math.min(100, value))}%` }}
                />
              </span>
              <span className="w-7 text-right text-[10px] tabular-nums text-slate-500">{value}</span>
            </div>
          ))}
        </div>
      )}
    </div>
  )
}

function ScoreTrend({ points }: { points: { date: string; score: number }[] }) {
  const width = 320
  const height = 110
  const padding = 12
  const scores = points.map((point) => point.score)
  const rawMin = Math.min(...scores)
  const rawMax = Math.max(...scores)
  const min = Math.max(0, rawMin - 5)
  const max = Math.min(100, rawMax + 5)
  const span = Math.max(1, max - min)
  const step = points.length > 1 ? (width - padding * 2) / (points.length - 1) : 0
  const coordinates = points.map((point, index) => {
    const x = padding + index * step
    const y = height - padding - ((point.score - min) / span) * (height - padding * 2)
    return { x, y, ...point }
  })
  const line = coordinates.map((point) => `${point.x},${point.y}`).join(' ')
  const first = points[0]
  const last = points[points.length - 1]

  return (
    <div className="mt-3">
      <svg viewBox={`0 0 ${width} ${height}`} className="h-28 w-full overflow-visible">
        <line
          x1={padding}
          y1={height - padding}
          x2={width - padding}
          y2={height - padding}
          stroke="#e2e8f0"
          strokeWidth="1"
        />
        <polyline
          points={line}
          fill="none"
          stroke="currentColor"
          className="text-brand-500"
          strokeWidth="2"
          strokeLinejoin="round"
          strokeLinecap="round"
        />
        {coordinates.map((point) => (
          <g key={`${point.date}-${point.score}`}>
            <circle cx={point.x} cy={point.y} r="3.2" className="fill-white stroke-brand-500" strokeWidth="2" />
            <title>{`${point.date} · ${point.score} 分`}</title>
          </g>
        ))}
      </svg>
      <div className="flex justify-between text-[10px] text-slate-400">
        <span>{first.date.slice(5)}</span>
        <span>{last.date.slice(5)}</span>
      </div>
    </div>
  )
}

function WeaknessCard({ stats }: { stats: InterviewStats }) {
  return (
    <div className="rounded-xl border border-slate-200 bg-white p-4">
      <div className="flex items-center gap-1.5">
        <AlertCircle size={14} className="text-rose-500" />
        <p className="text-xs font-semibold text-slate-700">高频弱项</p>
        <Link to="/training" className="ml-auto text-[10px] text-brand-600 hover:text-brand-700">
          去训练
        </Link>
      </div>

      {stats.topWeaknesses.length === 0 ? (
        <p className="mt-3 text-[11px] leading-5 text-slate-400">
          还没有沉淀出高频弱项；完成几场面试后，这里会自动聚合。
        </p>
      ) : (
        <ul className="mt-3 space-y-2">
          {stats.topWeaknesses.map((item) => (
            <li key={item.name} className="flex items-center gap-2">
              <span className="min-w-0 flex-1 truncate text-[11px] text-slate-600" title={item.name}>
                {item.name}
              </span>
              <span className="rounded-full bg-rose-50 px-1.5 py-0.5 text-[10px] text-rose-600">
                {item.count} 次
              </span>
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}

function SessionCard({
  session,
  deleting,
  onOpen,
  onDelete,
}: {
  session: InterviewSummary
  deleting: boolean
  onOpen: () => void
  onDelete: () => void
}) {
  const finished = session.status === SessionStatus.FINISHED
  return (
    <div
      role="button"
      tabIndex={0}
      onClick={onOpen}
      onKeyDown={(e) => {
        if (e.target !== e.currentTarget) return
        if (e.key === 'Enter' || e.key === ' ') {
          e.preventDefault()
          onOpen()
        }
      }}
      className="group cursor-pointer rounded-xl border border-slate-200 bg-white px-4 py-3 text-left transition hover:border-slate-900 focus:outline-none focus-visible:border-slate-900"
    >
      <div className="flex items-start justify-between gap-2">
        <div className="flex min-w-0 items-center gap-1.5">
          <span className="line-clamp-1 text-sm font-medium text-slate-800">
            {session.position}
          </span>
          {session.company && (
            <span className="shrink-0 rounded-full bg-slate-100 px-1.5 py-0.5 text-[10px] text-slate-500">
              {session.company}
            </span>
          )}
          {session.round && (
            <span className="shrink-0 rounded-full bg-slate-100 px-1.5 py-0.5 text-[10px] text-slate-500">
              {session.round}
            </span>
          )}
        </div>
        <div className="flex shrink-0 items-center gap-1">
          {finished ? (
            <span className="rounded-full bg-brand-50 px-2 py-0.5 text-[11px] text-brand-700">
              {session.overallScore != null ? `${session.overallScore} 分` : '已结束'}
            </span>
          ) : (
            <span className="rounded-full bg-amber-50 px-2 py-0.5 text-[11px] text-amber-700">
              进行中
            </span>
          )}
          <button
            type="button"
            title="删除这场面试"
            disabled={deleting}
            onClick={(e) => {
              e.stopPropagation()
              onDelete()
            }}
            className="rounded p-1 text-slate-300 transition hover:bg-rose-50 hover:text-rose-500 disabled:opacity-50"
          >
            {deleting ? <Loader2 size={13} className="animate-spin" /> : <Trash2 size={13} />}
          </button>
        </div>
      </div>

      <p className="mt-1 flex items-center gap-1.5 text-xs text-slate-400">
        <FileText size={11} className="shrink-0" />
        <span className="truncate">{session.resumeFileName}</span>
        <span className="text-slate-300">·</span>
        <span className="shrink-0">{STYLE_LABELS[session.style] ?? session.style}</span>
      </p>

      <div className="mt-2 flex flex-wrap items-center gap-x-3 gap-y-1 text-[11px] text-slate-400">
        <span>
          已完成 {session.completedQuestions}/{session.questionCount} 题
        </span>
        {finished && session.durationMinutes != null && (
          <span className="flex items-center gap-1">
            <Clock3 size={11} />
            {session.durationMinutes} 分钟
          </span>
        )}
        <span className="flex items-center gap-1">
          <CalendarDays size={11} />
          {session.createdAt}
        </span>
      </div>

      {session.topWeakPoints.length > 0 && (
        <div className="mt-2 flex flex-wrap gap-1">
          {session.topWeakPoints.map((point) => (
            <span
              key={point}
              className="rounded-full bg-rose-50 px-1.5 py-0.5 text-[10px] text-rose-600"
            >
              {point}
            </span>
          ))}
        </div>
      )}

      <div className="mt-2 flex items-center justify-end text-[11px] text-brand-600">
        {finished ? (session.reportAvailable ? '查看复盘' : '查看详情') : '继续面试'}
        <ChevronRight size={12} />
      </div>
    </div>
  )
}

function EmptyState({ filtered }: { filtered: boolean }) {
  return (
    <div className="mt-3 flex h-60 flex-col items-center justify-center rounded-xl border-2 border-dashed border-slate-200 bg-white px-6 text-center">
      <span className="flex h-11 w-11 items-center justify-center rounded-full bg-brand-50 text-brand-600">
        <History size={20} />
      </span>
      <h2 className="mt-3 text-sm font-semibold text-slate-800">
        {filtered ? '没有匹配的面试记录' : '还没有面试记录'}
      </h2>
      <p className="mt-1.5 max-w-xs text-xs leading-5 text-slate-500">
        {filtered
          ? '换一个筛选条件，或者清除筛选看看全部记录。'
          : '开始一场 AI 面试后，题目、回答和复盘会自动保存在这里。'}
      </p>
      <Link
        to="/interview"
        className="mt-4 rounded-lg bg-brand-600 px-3.5 py-2 text-sm font-medium text-white transition hover:bg-brand-700"
      >
        去开始面试
      </Link>
    </div>
  )
}

export default InterviewRecordsPage
