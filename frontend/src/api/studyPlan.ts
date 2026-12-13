// 学习计划接口封装。支持主题模式（Redis 5 天课）与弱项模式。
import type { CodeLanguage, CodeRunResult } from './questionBank'
import { jsonInit, request, unwrapJson } from './http'

export type StudyPlanType = 'TOPIC' | 'WEAK'

export interface StudyPlanDimensionHint {
  code: string
  label: string
  mastery: number
}

export interface StudyPlanLessonSection {
  kpName: string
  oneLiner: string | null
  explain: string
  analogy: string | null
  example: string | null
  pitfall: string | null
  interview: string | null
}

export interface StudyPlanLesson {
  intro: string | null
  sections: StudyPlanLessonSection[]
  checklist: string[]
}

export interface StudyPlanOutlineDay {
  dayIndex: number
  title: string
  kpNames: string[]
  summary: string | null
  lesson: StudyPlanLesson | null
  coding: boolean
}

export interface StudyPlanGenerated {
  content: string
  keyPoints: string[]
  referenceAnswer: string | null
  questionType: string
}

export interface StudyPlanPreview {
  planType: StudyPlanType
  topic: string | null
  position: string
  recommendedStartDate: string
  recommendedEndDate: string
  recommendedDays: number
  dailyMinutes: number
  weekDays: number
  questionPerDay: number
  codingPerDay: number
  readiness: number
  hasProfile: boolean
  weakDimensions: StudyPlanDimensionHint[]
  notes: string[]
  outline: StudyPlanOutlineDay[]
}

export type StudyTaskType = 'LESSON' | 'QUESTION' | 'AI_QUESTION' | 'CODING'

export interface StudyPlanTaskFeedback {
  hitPoints: string[]
  missedPoints: string[]
  suggestion: string | null
  referenceAnswer: string | null
  detailedFeedback: string | null
  improvements: string[]
  runStatus: string | null
  stdout: string | null
  stderr: string | null
  exitCode: number | null
  runtimeMs: number | null
}

export interface StudyPlanTask {
  id: string
  seq: number
  type: StudyTaskType
  typeLabel: string
  questionId: string | null
  title: string
  domain: string | null
  difficulty: number | null
  kpName: string | null
  dimension: string
  dimensionLabel: string
  done: boolean
  finishedAt: string | null
  answerText: string | null
  generated: StudyPlanGenerated | null
  score: number | null
  comment: string | null
  missedPoints: string[]
  feedback: StudyPlanTaskFeedback | null
}

export interface StudyPlanDay {
  id: string
  dayIndex: number
  date: string
  weekday: string
  title: string
  kpNames: string[]
  lesson: StudyPlanLesson | null
  focusDimension: string
  focusLabel: string
  reason: string | null
  taskCount: number
  doneCount: number
  status: number
  today: boolean
  missed: boolean
  tasks: StudyPlanTask[]
}

export interface StudyPlanDetail {
  id: string
  title: string
  planType: StudyPlanType
  topic: string | null
  position: string | null
  company: string | null
  targetDate: string | null
  startDate: string
  endDate: string
  totalDays: number
  studyDays: number
  dailyMinutes: number
  weekDays: number
  status: number
  taskTotal: number
  taskDone: number
  todayDone: number
  todayTotal: number
  streakDays: number
  daysToTarget: number
  hasToday: boolean
  days: StudyPlanDay[]
}

export interface StudyPlanForm {
  planType?: StudyPlanType
  topic?: string
  position?: string
  company?: string
  targetDate?: string
  days?: number
  dailyMinutes?: number
  weekDays?: number
  recommended?: boolean
  outline?: StudyPlanOutlineDay[]
}

export async function previewStudyPlan(form: StudyPlanForm): Promise<StudyPlanPreview> {
  const res = await request('/api/study-plans/preview', jsonInit('POST', form))
  return unwrapJson<StudyPlanPreview>(res, '加载推荐计划失败')
}

export async function createStudyPlan(form: StudyPlanForm): Promise<StudyPlanDetail> {
  const res = await request('/api/study-plans', jsonInit('POST', form))
  return unwrapJson<StudyPlanDetail>(res, '生成学习计划失败')
}

export async function getCurrentStudyPlan(): Promise<StudyPlanDetail | null> {
  const res = await request('/api/study-plans/current')
  return unwrapJson<StudyPlanDetail | null>(res, '加载学习计划失败')
}

export async function answerStudyTask(
  planId: string,
  taskId: string,
  answer: string,
  language?: CodeLanguage,
): Promise<StudyPlanDetail> {
  const res = await request(`/api/study-plans/${planId}/tasks/${taskId}/answer`,
    jsonInit('POST', { answer, language }))
  return unwrapJson<StudyPlanDetail>(res, '提交作答失败')
}

export async function runStudyTaskCode(
  planId: string,
  taskId: string,
  language: CodeLanguage,
  code: string,
): Promise<CodeRunResult> {
  const res = await request(`/api/study-plans/${planId}/tasks/${taskId}/run`,
    jsonInit('POST', { language, code }))
  return unwrapJson<CodeRunResult>(res, '运行代码失败')
}

export async function completeStudyTask(planId: string, taskId: string): Promise<StudyPlanDetail> {
  const res = await request(`/api/study-plans/${planId}/tasks/${taskId}/complete`, { method: 'POST' })
  return unwrapJson<StudyPlanDetail>(res, '标记完成失败')
}

export async function rebalanceStudyPlan(id: string): Promise<StudyPlanDetail> {
  const res = await request(`/api/study-plans/${id}/rebalance`, { method: 'POST' })
  return unwrapJson<StudyPlanDetail>(res, '重排学习计划失败')
}

export async function abandonStudyPlan(id: string): Promise<void> {
  const res = await request(`/api/study-plans/${id}`, { method: 'DELETE' })
  await unwrapJson<null>(res, '放弃学习计划失败')
}
