import {
  BookOpen,
  CalendarDays,
  CheckCircle2,
  ChevronDown,
  ChevronUp,
  Circle,
  Flame,
  Loader2,
  RotateCcw,
  Sparkles,
  Target,
  Trash2,
  X,
} from 'lucide-react'
import { useEffect, useMemo, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import type { CodeLanguage, CodeRunResult } from '../../api/questionBank'
import {
  abandonStudyPlan,
  answerStudyTask,
  completeStudyTask,
  createStudyPlan,
  getCurrentStudyPlan,
  previewStudyPlan,
  rebalanceStudyPlan,
  runStudyTaskCode,
  type StudyPlanDay,
  type StudyPlanDetail,
  type StudyPlanLesson,
  type StudyPlanPreview,
  type StudyPlanTask,
  type StudyPlanType,
} from '../../api/studyPlan'
import AnswerEditor from '../../components/questions/AnswerEditor'
import AnswerResultCard, { type AnswerResult } from '../../components/questions/AnswerResultCard'
import CodeEditorPanel from '../../components/questions/CodeEditorPanel'
import MarkdownContent from '../../components/MarkdownContent'
import { errMessage } from '../../utils/error'

const TOPIC_PRESETS = ['Redis', 'MySQL', 'Java 并发', 'JVM', '计算机网络', '分布式', '消息队列']

/** 学习计划：按主题排课程（讲义 + 题库题 + AI 题），或按弱项补题。 */
function StudyPlanPage() {
  const navigate = useNavigate()
  const [plan, setPlan] = useState<StudyPlanDetail | null>(null)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [busy, setBusy] = useState('')
  const [preview, setPreview] = useState<StudyPlanPreview | null>(null)
  const [selectedDate, setSelectedDate] = useState<string | null>(null)
  const [mode, setMode] = useState<StudyPlanType>('TOPIC')
  const [form, setForm] = useState({
    topic: '',
    position: '',
    company: '',
    targetDate: '',
    days: 5,
    dailyMinutes: 40,
    weekDays: 5,
  })

  useEffect(() => {
    let cancelled = false
    getCurrentStudyPlan()
      .then((result) => {
        if (!cancelled) applyPlan(result)
      })
      .catch((err: unknown) => {
        if (!cancelled) setError(errMessage(err, '加载学习计划失败'))
      })
      .finally(() => {
        if (!cancelled) setLoading(false)
      })
    return () => {
      cancelled = true
    }
  }, [])

  function applyPlan(next: StudyPlanDetail | null) {
    setPlan(next)
    if (next) {
      setMode(next.planType)
    }
    const today = next?.days.find((day) => day.today)
    setSelectedDate(today?.date ?? next?.days[0]?.date ?? null)
    setPreview(null)
  }

  async function runPreview() {
    if (busy) return
    if (mode === 'TOPIC' && form.topic.trim().length < 2) {
      setError('先写想学的主题，比如 Redis')
      return
    }
    setBusy('preview')
    setError('')
    try {
      const result = await previewStudyPlan({
        planType: mode,
        topic: mode === 'TOPIC' ? form.topic.trim() : undefined,
        position: mode === 'WEAK' ? form.position || undefined : undefined,
        targetDate: mode === 'WEAK' ? form.targetDate || undefined : undefined,
        days: mode === 'TOPIC' ? form.days : undefined,
        dailyMinutes: form.dailyMinutes,
        weekDays: form.weekDays,
      })
      setPreview(result)
    } catch (err) {
      setError(errMessage(err, '获取推荐失败'))
    } finally {
      setBusy('')
    }
  }

  async function runCreate(recommended: boolean) {
    if (busy) return
    if (mode === 'TOPIC' && form.topic.trim().length < 2) {
      setError('先写想学的主题，比如 Redis')
      return
    }
    setBusy('create')
    setError('')
    try {
      const result = await createStudyPlan({
        planType: mode,
        topic: mode === 'TOPIC' ? form.topic.trim() : undefined,
        position: mode === 'WEAK' ? form.position || undefined : undefined,
        company: mode === 'WEAK' ? form.company || undefined : undefined,
        targetDate: mode === 'WEAK' ? form.targetDate || undefined : undefined,
        days: mode === 'TOPIC' ? form.days : undefined,
        dailyMinutes: form.dailyMinutes,
        weekDays: form.weekDays,
        recommended,
        outline: recommended && preview ? preview.outline : undefined,
      })
      applyPlan(result)
    } catch (err) {
      setError(errMessage(err, '生成学习计划失败'))
    } finally {
      setBusy('')
    }
  }

  async function runRebalance() {
    if (!plan || busy) return
    if (!window.confirm('会按最近完成率重排今天及之后的题目，今天已有的进度会重置，继续吗？')) {
      return
    }
    setBusy('rebalance')
    setError('')
    try {
      applyPlan(await rebalanceStudyPlan(plan.id))
    } catch (err) {
      setError(errMessage(err, '重排学习计划失败'))
    } finally {
      setBusy('')
    }
  }

  async function runAbandon() {
    if (!plan || busy) return
    if (!window.confirm('放弃后这份计划的进度不再保留，确定吗？')) {
      return
    }
    setBusy('abandon')
    setError('')
    try {
      await abandonStudyPlan(plan.id)
      applyPlan(null)
    } catch (err) {
      setError(errMessage(err, '放弃学习计划失败'))
    } finally {
      setBusy('')
    }
  }

  const activeDay = useMemo(() => {
    if (!plan) return null
    return plan.days.find((day) => day.date === selectedDate) ?? plan.days[0] ?? null
  }, [plan, selectedDate])

  const todayDay = plan?.days.find((day) => day.today) ?? null
  const readonly = !plan || plan.status !== 0

  if (loading) {
    return (
      <div className="flex h-full items-center justify-center bg-slate-50">
        <Loader2 size={20} className="animate-spin text-brand-600" />
      </div>
    )
  }

  return (
    <div className="h-full overflow-y-auto bg-slate-50">
      <div className="mx-auto max-w-4xl px-4 py-6">
        {error && (
          <div className="mb-4 rounded-xl border border-rose-100 bg-rose-50 px-4 py-3 text-xs text-rose-600">
            {error}
          </div>
        )}

        {plan ? (
          <>
            <div className="mb-4 flex flex-wrap items-center gap-2">
              <h1 className="flex items-center gap-2 text-base font-semibold text-slate-800">
                <Target size={17} className="text-brand-600" />
                {plan.title}
              </h1>
              <span className="rounded-full bg-brand-50 px-2 py-0.5 text-[10px] text-brand-700">
                {plan.planType === 'TOPIC' ? `主题 · ${plan.topic ?? ''}` : '按弱项补'}
              </span>
              <StatusChip status={plan.status} />
              <div className="ml-auto flex gap-2">
                {plan.planType === 'WEAK' && plan.status === 0 && (
                  <button
                    type="button"
                    onClick={() => void runRebalance()}
                    disabled={Boolean(busy)}
                    className="flex items-center gap-1.5 rounded-lg border border-slate-200 bg-white px-3 py-2 text-xs text-slate-600 transition hover:bg-slate-50 disabled:opacity-60"
                  >
                    {busy === 'rebalance'
                      ? <Loader2 size={13} className="animate-spin" />
                      : <RotateCcw size={13} />}
                    重新排期
                  </button>
                )}
                {plan.status === 0 ? (
                  <button
                    type="button"
                    onClick={() => void runAbandon()}
                    disabled={Boolean(busy)}
                    className="flex items-center gap-1.5 rounded-lg border border-slate-200 bg-white px-3 py-2 text-xs text-slate-500 transition hover:bg-rose-50 hover:text-rose-600 disabled:opacity-60"
                  >
                    {busy === 'abandon'
                      ? <Loader2 size={13} className="animate-spin" />
                      : <Trash2 size={13} />}
                    放弃
                  </button>
                ) : (
                  <button
                    type="button"
                    onClick={() => applyPlan(null)}
                    className="rounded-lg bg-brand-600 px-3.5 py-2 text-xs font-medium text-white transition hover:bg-brand-700"
                  >
                    新建计划
                  </button>
                )}
              </div>
            </div>

            <div className="mb-4 grid grid-cols-2 gap-3 sm:grid-cols-4">
              <Stat
                label="今日任务"
                value={`${plan.todayDone}/${plan.todayTotal}`}
                hint={plan.hasToday ? '题库题自动打勾，AI 题提交后打勾' : '今天是休息日'}
              />
              <Stat label="总进度" value={`${plan.taskDone}/${plan.taskTotal}`} hint={`共 ${plan.studyDays} 个学习日`} />
              <Stat
                label={plan.planType === 'TOPIC' ? '课程周期' : '剩余天数'}
                value={
                  plan.planType === 'TOPIC'
                    ? `${plan.studyDays} 天`
                    : plan.targetDate ? `${plan.daysToTarget} 天` : '未设置'
                }
                hint={plan.planType === 'TOPIC' ? `${plan.startDate} 起` : (plan.targetDate ?? `${plan.startDate} 起`)}
              />
              <Stat label="连续完成" value={`${plan.streakDays} 天`} hint="断一天重新计数" icon />
            </div>

            <section className="mb-4 rounded-2xl border border-slate-200 bg-white p-4 shadow-sm">
              <h2 className="mb-2 text-xs font-semibold text-slate-700">今天</h2>
              {todayDay ? (
                <DayCard day={todayDay} plan={plan} readonly={readonly} navigate={navigate} onUpdate={applyPlan} />
              ) : (
                <div className="rounded-xl border border-dashed border-slate-200 px-4 py-6 text-center text-xs text-slate-400">
                  今天是休息日，养足精神，明天继续。
                </div>
              )}
            </section>

            <section className="rounded-2xl border border-slate-200 bg-white p-4 shadow-sm">
              <div className="mb-3 flex items-center gap-1.5">
                <CalendarDays size={14} className="text-brand-600" />
                <h2 className="text-xs font-semibold text-slate-700">完整日程</h2>
                <span className="ml-auto text-[10px] text-slate-400">
                  {plan.startDate} ~ {plan.endDate}
                </span>
              </div>
              <div className="flex gap-2 overflow-x-auto pb-2">
                {plan.days.map((day) => (
                  <button
                    key={day.id}
                    type="button"
                    onClick={() => setSelectedDate(day.date)}
                    className={`flex w-16 shrink-0 flex-col items-center gap-1 rounded-xl border px-1.5 py-2 transition ${
                      day.date === activeDay?.date
                        ? 'border-brand-300 bg-brand-50/60'
                        : 'border-slate-200 bg-white hover:border-slate-300'
                    }`}
                  >
                    <span className="text-[10px] text-slate-400">{day.weekday}</span>
                    <span className="text-xs font-medium tabular-nums text-slate-700">
                      {day.date.slice(5)}
                    </span>
                    <span
                      className={`h-1.5 w-1.5 rounded-full ${
                        day.status === 1
                          ? 'bg-emerald-500'
                          : day.missed
                            ? 'bg-rose-400'
                            : day.today
                              ? 'bg-brand-500'
                              : 'bg-slate-200'
                      }`}
                    />
                  </button>
                ))}
              </div>
              {activeDay && (
                <div className="mt-2 border-t border-slate-100 pt-3">
                  <DayCard day={activeDay} plan={plan} readonly={readonly}
                    navigate={navigate} onUpdate={applyPlan} />
                </div>
              )}
            </section>
          </>
        ) : (
          <div className="mx-auto max-w-2xl">
            <div className="mb-5">
              <h1 className="flex items-center gap-2 text-base font-semibold text-slate-800">
                <Target size={17} className="text-brand-600" />
                学习计划
              </h1>
              <p className="mt-1 text-xs text-slate-500">
                想学什么就排什么：AI 先出课程大纲和每日讲义，再从题库挑题、按当天知识点现场出题并批改。
              </p>
            </div>

            <div className="mb-3 flex gap-1 rounded-xl border border-slate-200 bg-white p-1">
              {([['TOPIC', '按主题学'], ['WEAK', '按弱项补']] as const).map(([value, label]) => (
                <button
                  key={value}
                  type="button"
                  onClick={() => {
                    setMode(value)
                    setPreview(null)
                  }}
                  className={`flex-1 rounded-lg px-3 py-2 text-xs transition ${
                    mode === value
                      ? 'bg-brand-600 font-medium text-white'
                      : 'text-slate-500 hover:bg-slate-50'
                  }`}
                >
                  {label}
                </button>
              ))}
            </div>

            <section className="rounded-2xl border border-slate-200 bg-white p-5 shadow-sm">
              {mode === 'TOPIC' ? (
                <>
                  <Field label="想学什么">
                    <input
                      value={form.topic}
                      onChange={(event) => setForm({ ...form, topic: event.target.value })}
                      placeholder="如 Redis、MySQL 索引、Java 并发"
                      className="w-full rounded-lg border border-slate-200 px-3 py-2 text-xs text-slate-700 outline-none focus:border-brand-400"
                    />
                  </Field>
                  <div className="mt-2 flex flex-wrap gap-1.5">
                    {TOPIC_PRESETS.map((topic) => (
                      <button
                        key={topic}
                        type="button"
                        onClick={() => setForm({ ...form, topic })}
                        className={`rounded-full border px-2.5 py-1 text-[10px] transition ${
                          form.topic === topic
                            ? 'border-brand-300 bg-brand-50 text-brand-700'
                            : 'border-slate-200 text-slate-500 hover:border-slate-300'
                        }`}
                      >
                        {topic}
                      </button>
                    ))}
                  </div>
                  <div className="mt-4 grid gap-3 sm:grid-cols-3">
                    <Field label="学几天">
                      <select
                        value={form.days}
                        onChange={(event) => setForm({ ...form, days: Number(event.target.value) })}
                        className="w-full rounded-lg border border-slate-200 px-3 py-2 text-xs text-slate-700 outline-none focus:border-brand-400"
                      >
                        {[3, 5, 7, 10, 14].map((value) => (
                          <option key={value} value={value}>{value} 天</option>
                        ))}
                      </select>
                    </Field>
                    <Field label="每天可投入">
                      <select
                        value={form.dailyMinutes}
                        onChange={(event) => setForm({ ...form, dailyMinutes: Number(event.target.value) })}
                        className="w-full rounded-lg border border-slate-200 px-3 py-2 text-xs text-slate-700 outline-none focus:border-brand-400"
                      >
                        {[20, 30, 45, 60, 90].map((value) => (
                          <option key={value} value={value}>{value} 分钟</option>
                        ))}
                      </select>
                    </Field>
                    <Field label="每周学习">
                      <select
                        value={form.weekDays}
                        onChange={(event) => setForm({ ...form, weekDays: Number(event.target.value) })}
                        className="w-full rounded-lg border border-slate-200 px-3 py-2 text-xs text-slate-700 outline-none focus:border-brand-400"
                      >
                        {[3, 4, 5, 6, 7].map((value) => (
                          <option key={value} value={value}>{value} 天</option>
                        ))}
                      </select>
                    </Field>
                  </div>
                </>
              ) : (
                <div className="grid gap-3 sm:grid-cols-2">
                  <Field label="目标岗位">
                    <input
                      value={form.position}
                      onChange={(event) => setForm({ ...form, position: event.target.value })}
                      placeholder="如 Java 后端开发"
                      className="w-full rounded-lg border border-slate-200 px-3 py-2 text-xs text-slate-700 outline-none focus:border-brand-400"
                    />
                  </Field>
                  <Field label="目标公司（可选）">
                    <input
                      value={form.company}
                      onChange={(event) => setForm({ ...form, company: event.target.value })}
                      placeholder="如 字节跳动"
                      className="w-full rounded-lg border border-slate-200 px-3 py-2 text-xs text-slate-700 outline-none focus:border-brand-400"
                    />
                  </Field>
                  <Field label="面试日期（可选）">
                    <input
                      type="date"
                      value={form.targetDate}
                      onChange={(event) => setForm({ ...form, targetDate: event.target.value })}
                      className="w-full rounded-lg border border-slate-200 px-3 py-2 text-xs text-slate-700 outline-none focus:border-brand-400"
                    />
                  </Field>
                  <Field label="每天可投入">
                    <select
                      value={form.dailyMinutes}
                      onChange={(event) => setForm({ ...form, dailyMinutes: Number(event.target.value) })}
                      className="w-full rounded-lg border border-slate-200 px-3 py-2 text-xs text-slate-700 outline-none focus:border-brand-400"
                    >
                      {[20, 30, 45, 60, 90].map((value) => (
                        <option key={value} value={value}>{value} 分钟</option>
                      ))}
                    </select>
                  </Field>
                  <Field label="每周学习">
                    <select
                      value={form.weekDays}
                      onChange={(event) => setForm({ ...form, weekDays: Number(event.target.value) })}
                      className="w-full rounded-lg border border-slate-200 px-3 py-2 text-xs text-slate-700 outline-none focus:border-brand-400"
                    >
                      {[3, 4, 5, 6, 7].map((value) => (
                        <option key={value} value={value}>{value} 天</option>
                      ))}
                    </select>
                  </Field>
                </div>
              )}

              <div className="mt-4 flex flex-wrap gap-2">
                <button
                  type="button"
                  onClick={() => void runPreview()}
                  disabled={Boolean(busy)}
                  className="flex items-center gap-1.5 rounded-lg border border-slate-200 bg-white px-3 py-2 text-xs text-slate-600 transition hover:bg-slate-50 disabled:opacity-60"
                >
                  {busy === 'preview'
                    ? <Loader2 size={13} className="animate-spin" />
                    : <Sparkles size={13} />}
                  {mode === 'TOPIC' ? '生成课程大纲' : '系统推荐'}
                </button>
                <button
                  type="button"
                  onClick={() => void runCreate(false)}
                  disabled={Boolean(busy)}
                  className="flex items-center gap-1.5 rounded-lg bg-brand-600 px-3.5 py-2 text-xs font-medium text-white transition hover:bg-brand-700 disabled:opacity-60"
                >
                  {busy === 'create' && <Loader2 size={13} className="animate-spin" />}
                  {mode === 'TOPIC' ? '生成课程' : '生成计划'}
                </button>
              </div>

              {preview && (
                <div className="mt-4 rounded-xl border border-brand-100 bg-brand-50/40 p-4">
                  <div className="flex items-center gap-1.5 text-xs font-semibold text-brand-700">
                    <Sparkles size={13} />
                    {preview.planType === 'TOPIC' ? `${preview.topic} · ${preview.recommendedDays} 天课程` : '系统推荐'}
                  </div>
                  {preview.planType === 'TOPIC' ? (
                    <div className="mt-3 space-y-2">
                      {preview.outline.map((day) => (
                        <div key={day.dayIndex} className="rounded-lg border border-brand-100 bg-white px-3 py-2">
                          <div className="flex items-center gap-2">
                            <span className="text-[10px] text-brand-600">D{day.dayIndex}</span>
                            <span className="text-xs font-medium text-slate-800">{day.title}</span>
                            {day.coding && (
                              <span className="rounded bg-indigo-50 px-1.5 py-0.5 text-[10px] text-indigo-600">
                                含编码
                              </span>
                            )}
                          </div>
                          {day.summary && (
                            <p className="mt-1 text-[11px] leading-5 text-slate-500">{day.summary}</p>
                          )}
                          <div className="mt-1 flex flex-wrap gap-1">
                            {day.kpNames.map((kp) => (
                              <span key={kp} className="rounded-full bg-slate-100 px-1.5 py-0.5 text-[10px] text-slate-500">
                                {kp}
                              </span>
                            ))}
                          </div>
                        </div>
                      ))}
                    </div>
                  ) : (
                    <>
                      <div className="mt-2 grid grid-cols-2 gap-2 text-[11px] text-slate-600 sm:grid-cols-4">
                        <span>周期 {preview.recommendedDays} 天</span>
                        <span>每天 {preview.questionPerDay} 道问答</span>
                        <span>{preview.codingPerDay > 0 ? `每天 ${preview.codingPerDay} 道编程` : '不含编程题'}</span>
                        <span>每周 {preview.weekDays} 天</span>
                      </div>
                      {preview.weakDimensions.length > 0 && (
                        <div className="mt-2 flex flex-wrap gap-1.5">
                          {preview.weakDimensions.map((dimension) => (
                            <span key={dimension.code} className="rounded-full bg-white px-2 py-0.5 text-[10px] text-slate-500">
                              {dimension.label} {dimension.mastery}
                            </span>
                          ))}
                        </div>
                      )}
                    </>
                  )}
                  <ul className="mt-2 space-y-1">
                    {preview.notes.map((note) => (
                      <li key={note} className="text-[11px] leading-5 text-slate-500">· {note}</li>
                    ))}
                  </ul>
                  <button
                    type="button"
                    onClick={() => void runCreate(true)}
                    disabled={Boolean(busy)}
                    className="mt-3 rounded-lg bg-brand-600 px-3 py-1.5 text-[11px] font-medium text-white transition hover:bg-brand-700 disabled:opacity-60"
                  >
                    按这个生成
                  </button>
                </div>
              )}
            </section>
          </div>
        )}
      </div>
    </div>
  )
}

function StatusChip({ status }: { status: number }) {
  if (status === 0) {
    return <span className="rounded-full bg-brand-50 px-2 py-0.5 text-[10px] text-brand-700">进行中</span>
  }
  if (status === 2) {
    return <span className="rounded-full bg-slate-100 px-2 py-0.5 text-[10px] text-slate-500">已放弃</span>
  }
  return <span className="rounded-full bg-slate-100 px-2 py-0.5 text-[10px] text-slate-500">已结束</span>
}

function Stat({ label, value, hint, icon }: {
  label: string
  value: string
  hint: string
  icon?: boolean
}) {
  return (
    <div className="rounded-2xl border border-slate-200 bg-white p-3 shadow-sm">
      <div className="flex items-center gap-1 text-[10px] text-slate-400">
        {icon && <Flame size={11} className="text-brand-500" />}
        {label}
      </div>
      <div className="mt-1 text-lg font-semibold tabular-nums text-slate-800">{value}</div>
      <div className="text-[10px] text-slate-400">{hint}</div>
    </div>
  )
}

function DayCard({ day, plan, readonly, navigate, onUpdate }: {
  day: StudyPlanDay
  plan: StudyPlanDetail
  readonly: boolean
  navigate: ReturnType<typeof useNavigate>
  onUpdate: (next: StudyPlanDetail) => void
}) {
  return (
    <div>
      <div className="mb-2 flex items-center gap-2">
        <span className="text-xs font-medium text-slate-800">{day.title}</span>
        {day.kpNames.slice(0, 3).map((kp) => (
          <span key={kp} className="rounded-full bg-slate-100 px-2 py-0.5 text-[10px] text-slate-500">
            {kp}
          </span>
        ))}
        <span className="ml-auto text-[10px] text-slate-400">{day.doneCount}/{day.taskCount}</span>
      </div>
      {day.reason && <p className="mb-2 text-[11px] leading-5 text-slate-500">{day.reason}</p>}
      {day.lesson && <LessonBlock lesson={day.lesson} tasks={day.tasks} />}
      <div className="space-y-2">
        {day.tasks.map((task) => (
          <TaskRow
            key={task.id}
            task={task}
            planId={plan.id}
            readonly={readonly}
            navigate={navigate}
            onUpdate={onUpdate}
          />
        ))}
      </div>
    </div>
  )
}

function LessonBlock({ lesson, tasks }: { lesson: StudyPlanLesson; tasks: StudyPlanTask[] }) {
  const [opened, setOpened] = useState<number[]>([])
  const sections = lesson.sections ?? []
  const allOpen = sections.length > 0 && opened.length === sections.length

  function practiceCount(kpName: string) {
    return tasks.filter((task) => task.kpName === kpName).length
  }

  function toggle(index: number) {
    setOpened((prev) => prev.includes(index)
      ? prev.filter((item) => item !== index)
      : [...prev, index])
  }

  return (
    <div className="mb-3 rounded-xl border border-slate-200 bg-slate-50/60 p-3">
      <div className="flex items-center gap-1.5">
        <BookOpen size={13} className="text-brand-600" />
        <span className="text-[11px] font-medium text-slate-700">今日基础知识</span>
        {sections.length > 0 && (
          <button
            type="button"
            onClick={() => setOpened(allOpen ? [] : sections.map((_, index) => index))}
            className="ml-auto text-[10px] text-slate-500 hover:text-slate-700"
          >
            {allOpen ? '收起全部' : '展开全部'}
          </button>
        )}
      </div>

      {lesson.intro && (
        <p className="mt-2 whitespace-pre-wrap text-[11px] leading-6 text-slate-600">
          {lesson.intro}
        </p>
      )}

      <div className="mt-2 space-y-2">
        {sections.map((section, index) => {
          const open = opened.includes(index)
          return (
            <div key={`${section.kpName}-${index}`} className="overflow-hidden rounded-lg border border-slate-200 bg-white">
              <button
                type="button"
                onClick={() => toggle(index)}
                className="flex w-full items-start gap-2 px-3 py-2 text-left"
              >
                <span className="mt-0.5 shrink-0 rounded bg-brand-50 px-1.5 py-0.5 text-[10px] text-brand-700">
                  {index + 1}
                </span>
                <span className="min-w-0 flex-1">
                  <span className="block text-xs font-medium text-slate-800">{section.kpName}</span>
                  {section.oneLiner && (
                    <span className="mt-0.5 block text-[11px] leading-5 text-slate-500">
                      {section.oneLiner}
                    </span>
                  )}
                  <span className={`mt-1 inline-block rounded px-1.5 py-0.5 text-[10px] ${
                    practiceCount(section.kpName) > 0
                      ? 'bg-slate-100 text-slate-500'
                      : 'bg-amber-50 text-amber-600'
                  }`}>
                    {practiceCount(section.kpName) > 0
                      ? `今日练习 ${practiceCount(section.kpName)} 题`
                      : '本节暂无匹配练习'}
                  </span>
                </span>
                {open ? <ChevronUp size={13} className="shrink-0 text-slate-400" />
                  : <ChevronDown size={13} className="shrink-0 text-slate-400" />}
              </button>

              {open && (
                <div className="space-y-2.5 border-t border-slate-100 px-3 py-2.5">
                  <div className="text-xs leading-6 text-slate-700">
                    <MarkdownContent content={section.explain} />
                  </div>

                  {section.analogy && (
                    <div className="rounded-lg border border-amber-100 bg-amber-50/60 px-3 py-2 text-[11px] leading-5 text-slate-600">
                      <span className="font-medium text-amber-700">打个比方：</span>
                      {section.analogy}
                    </div>
                  )}

                  {section.example && (
                    <div>
                      <p className="mb-1 text-[10px] font-medium text-slate-500">上手看一眼</p>
                      <div className="text-[11px] leading-5">
                        <MarkdownContent content={section.example} />
                      </div>
                    </div>
                  )}

                  {section.pitfall && (
                    <p className="rounded-lg bg-rose-50 px-3 py-2 text-[11px] leading-5 text-rose-600">
                      常见坑：{section.pitfall}
                    </p>
                  )}

                  {section.interview && (
                    <p className="rounded-lg bg-brand-50/60 px-3 py-2 text-[11px] leading-5 text-brand-800">
                      面试怎么答：{section.interview}
                    </p>
                  )}
                </div>
              )}
            </div>
          )
        })}
      </div>

      {(lesson.checklist ?? []).length > 0 && (
        <div className="mt-2 rounded-lg border border-dashed border-slate-300 px-3 py-2">
          <p className="text-[10px] font-medium text-slate-500">学完自检：能不看讲义答上来吗？</p>
          <ul className="mt-1 space-y-1">
            {(lesson.checklist ?? []).map((item) => (
              <li key={item} className="text-[11px] leading-5 text-slate-600">· {item}</li>
            ))}
          </ul>
        </div>
      )}
    </div>
  )
}

function TaskRow({ task, planId, readonly, navigate, onUpdate }: {
  task: StudyPlanTask
  planId: string
  readonly: boolean
  navigate: ReturnType<typeof useNavigate>
  onUpdate: (next: StudyPlanDetail) => void
}) {
  const [expanded, setExpanded] = useState(false)
  const [codingOpen, setCodingOpen] = useState(false)
  const [showResult, setShowResult] = useState(false)
  const [answer, setAnswer] = useState('')
  const [busy, setBusy] = useState(false)
  const [err, setErr] = useState('')

  const bankQuestion = task.questionId !== null
  const lesson = task.type === 'LESSON'
  const aiQuestion = !bankQuestion && task.type === 'AI_QUESTION'
  const coding = !bankQuestion && task.type === 'CODING'

  function goBank() {
    if (!task.questionId || task.done) return
    navigate(task.type === 'CODING'
      ? `/questions/coding/${task.questionId}`
      : `/questions/${task.questionId}`)
  }

  async function submitAi() {
    if (busy) return
    setBusy(true)
    setErr('')
    try {
      onUpdate(await answerStudyTask(planId, task.id, answer))
      setExpanded(false)
      setAnswer('')
      setShowResult(true)
    } catch (error) {
      setErr(errMessage(error, '提交失败'))
    } finally {
      setBusy(false)
    }
  }

  async function markLessonDone() {
    if (busy) return
    setBusy(true)
    setErr('')
    try {
      onUpdate(await completeStudyTask(planId, task.id))
    } catch (error) {
      setErr(errMessage(error, '标记失败'))
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className={`rounded-xl border transition ${
      task.done ? 'border-slate-100 bg-slate-50' : 'border-slate-200 bg-white hover:border-slate-300'
    }`}>
      <div className="flex items-center gap-2 px-3 py-2.5">
        {task.done
          ? <CheckCircle2 size={15} className="shrink-0 text-emerald-500" />
          : <Circle size={15} className="shrink-0 text-slate-300" />}
        <span className={`shrink-0 rounded px-1.5 py-0.5 text-[10px] ${typeClass(task.type)}`}>
          {task.typeLabel}
        </span>
        {task.kpName && (
          <span
            title={`对应知识点：${task.kpName}`}
            className="hidden max-w-[130px] shrink-0 truncate rounded bg-slate-50 px-1.5 py-0.5 text-[10px] text-slate-500 sm:inline"
          >
            {task.kpName}
          </span>
        )}
        {bankQuestion ? (
          <button
            type="button"
            onClick={goBank}
            disabled={task.done}
            className={`min-w-0 flex-1 truncate text-left text-xs ${
              task.done ? 'text-slate-400 line-through' : 'text-slate-800 hover:text-brand-700'
            }`}
          >
            {task.title}
          </button>
        ) : (
          <span className={`min-w-0 flex-1 truncate text-xs ${
            task.done ? 'text-slate-400' : 'text-slate-800'
          }`}>
            {task.title}
          </span>
        )}
        <span className="shrink-0 text-[10px] text-slate-400">
          {task.domain ?? ''}
          {task.difficulty ? ` · ${difficultyLabel(task.difficulty)}` : ''}
        </span>

        {lesson && !task.done && !readonly && (
          <button
            type="button"
            onClick={() => void markLessonDone()}
            disabled={busy}
            className="shrink-0 rounded-lg border border-brand-200 px-2 py-1 text-[10px] text-brand-700 transition hover:bg-brand-50 disabled:opacity-60"
          >
            {busy ? '保存中' : '我学完了'}
          </button>
        )}
        {aiQuestion && !task.done && !readonly && (
          <button
            type="button"
            onClick={() => setExpanded(!expanded)}
            className="shrink-0 rounded-lg border border-slate-200 px-2 py-1 text-[10px] text-slate-600 transition hover:bg-slate-50"
          >
            {expanded ? '收起' : '作答'}
          </button>
        )}
        {coding && !readonly && (
          <button
            type="button"
            onClick={() => setCodingOpen(true)}
            className="shrink-0 rounded-lg border border-indigo-200 px-2 py-1 text-[10px] text-indigo-600 transition hover:bg-indigo-50"
          >
            {task.done ? '查看代码' : '去写代码'}
          </button>
        )}
        {task.done && task.score !== null && (
          <span className="shrink-0 text-[10px] tabular-nums text-emerald-600">{task.score}/5</span>
        )}
        {task.done && task.feedback && (
          <button
            type="button"
            onClick={() => setShowResult(!showResult)}
            className="shrink-0 text-[10px] text-brand-700 hover:text-brand-800"
          >
            {showResult ? '收起批改' : '查看批改'}
          </button>
        )}
      </div>

      {err && <p className="px-3 pb-2 text-[10px] text-rose-500">{err}</p>}

      {aiQuestion && expanded && !task.done && (
        <div className="space-y-2 px-3 pb-3">
          {task.generated?.content && (
            <div className="whitespace-pre-wrap rounded-lg bg-slate-50 px-3 py-2 text-xs leading-6 text-slate-600">
              {task.generated.content}
            </div>
          )}
          <AnswerEditor
            value={answer}
            onChange={setAnswer}
            onSubmit={() => void submitAi()}
            submitting={busy}
            error={null}
            draftKey={`grindset:plan-task:${task.id}`}
            rows={6}
            minLength={10}
            hint="用自己的话答，提交后 AI 按要点批改；草稿自动保存。"
          />
        </div>
      )}

      {aiQuestion && showResult && (
        <div className="px-3 pb-3">
          <AnswerResultCard result={toAnswerResult(task)} />
        </div>
      )}

      {!task.done && task.comment && (
        <p className="px-3 pb-2 text-[11px] leading-5 text-slate-600">{task.comment}</p>
      )}

      {coding && codingOpen && (
        <CodingTaskOverlay
          task={task}
          planId={planId}
          readonly={readonly}
          onUpdate={onUpdate}
          onClose={() => setCodingOpen(false)}
        />
      )}
    </div>
  )
}

const JAVA_STARTER = `public class Main {
    public static void main(String[] args) {
        // 在这里构造输入并调用你的实现
    }
}
`

const PYTHON_STARTER = `def main():
    # 在这里构造输入并调用你的实现
    pass


if __name__ == "__main__":
    main()
`

/** 计划里的编码练习：复用题库的 Monaco 编辑器、自由运行与 AI 批改 */
function CodingTaskOverlay({ task, planId, readonly, onUpdate, onClose }: {
  task: StudyPlanTask
  planId: string
  readonly: boolean
  onUpdate: (next: StudyPlanDetail) => void
  onClose: () => void
}) {
  const restored = task.answerText ?? ''
  const restoredPython = restored.includes('def ')
  const [language, setLanguage] = useState<CodeLanguage>(restoredPython ? 'PYTHON' : 'JAVA')
  const [codes, setCodes] = useState<Partial<Record<CodeLanguage, string>>>({
    JAVA: restoredPython ? JAVA_STARTER : (restored || JAVA_STARTER),
    PYTHON: restoredPython ? restored : PYTHON_STARTER,
  })
  const [running, setRunning] = useState(false)
  const [submitting, setSubmitting] = useState(false)
  const [runResult, setRunResult] = useState<CodeRunResult | null>(null)
  const [error, setError] = useState('')

  const code = codes[language] ?? ''

  async function run() {
    if (running || submitting) return
    setRunning(true)
    setError('')
    try {
      setRunResult(await runStudyTaskCode(planId, task.id, language, code))
    } catch (err) {
      setError(errMessage(err, '运行代码失败'))
    } finally {
      setRunning(false)
    }
  }

  async function submit() {
    if (running || submitting) return
    setSubmitting(true)
    setError('')
    try {
      onUpdate(await answerStudyTask(planId, task.id, code, language))
      setRunResult(null)
    } catch (err) {
      setError(errMessage(err, '提交批改失败'))
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/50 p-3 md:p-6">
      <div className="flex h-full max-h-[94vh] w-full max-w-6xl flex-col overflow-hidden rounded-2xl bg-slate-50 shadow-xl">
        <header className="flex shrink-0 items-center gap-2 border-b border-slate-200 bg-white px-4 py-2.5">
          <span className="rounded-full bg-indigo-50 px-2 py-0.5 text-[10px] text-indigo-600">
            编码练习
          </span>
          <h2 className="min-w-0 truncate text-sm font-semibold text-slate-800">{task.title}</h2>
          <button
            type="button"
            onClick={onClose}
            className="ml-auto rounded-lg p-1 text-slate-400 transition hover:bg-slate-100 hover:text-slate-600"
            aria-label="关闭"
          >
            <X size={16} />
          </button>
        </header>

        <div className="min-h-0 flex-1 space-y-3 overflow-y-auto p-3">
          {task.generated?.content && (
            <div className="whitespace-pre-wrap rounded-xl border border-slate-200 bg-white px-4 py-3 text-xs leading-6 text-slate-600">
              {task.generated.content}
            </div>
          )}
          <CodeEditorPanel
            language={language}
            onLanguageChange={setLanguage}
            code={code}
            onCodeChange={(next) => setCodes((prev) => ({ ...prev, [language]: next }))}
            onRun={() => void run()}
            onReview={readonly ? undefined : () => void submit()}
            running={running}
            reviewing={submitting}
            error={error}
            reviewLabel="提交并批改"
            consoleResult={runResult}
            result={task.done ? toAnswerResult(task) : null}
            editorClass="h-[42vh] min-h-[260px]"
            hint="先点「运行」看控制台输出，确认没问题再「提交并批改」；批改结果会记入今日进度。"
          />
        </div>
      </div>
    </div>
  )
}

function toAnswerResult(task: StudyPlanTask): AnswerResult {
  const feedback = task.feedback
  return {
    score: task.score ?? 0,
    hitPoints: feedback?.hitPoints ?? [],
    missedPoints: feedback?.missedPoints?.length ? feedback.missedPoints : task.missedPoints,
    comment: task.comment,
    suggestion: feedback?.suggestion ?? null,
    detailedFeedback: feedback?.detailedFeedback ?? null,
    improvements: feedback?.improvements ?? [],
    referenceAnswer: feedback?.referenceAnswer ?? task.generated?.referenceAnswer ?? null,
    keyPoints: task.generated?.keyPoints ?? [],
    runStatus: feedback?.runStatus ?? null,
    stdout: feedback?.stdout ?? null,
    stderr: feedback?.stderr ?? null,
    exitCode: feedback?.exitCode ?? null,
    runtimeMs: feedback?.runtimeMs ?? null,
  }
}

function Field({ label, children }: { label: string; children: React.ReactNode }) {
  return (
    <label className="block">
      <span className="mb-1 block text-[11px] text-slate-500">{label}</span>
      {children}
    </label>
  )
}

function typeClass(type: StudyPlanTask['type']) {
  if (type === 'CODING') return 'bg-indigo-50 text-indigo-600'
  if (type === 'AI_QUESTION') return 'bg-brand-50 text-brand-700'
  if (type === 'LESSON') return 'bg-amber-50 text-amber-600'
  return 'bg-slate-100 text-slate-500'
}

function difficultyLabel(value: number) {
  return value <= 1 ? '简单' : value === 2 ? '中等' : '困难'
}

export default StudyPlanPage
