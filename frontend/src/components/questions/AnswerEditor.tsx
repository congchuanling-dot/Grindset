import { AlertCircle, Loader2, Send, Sparkles, Trash2 } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { useVoiceInput } from '../../hooks/useVoiceInput'
import VoiceInputButton from '../VoiceInputButton'

export interface AnswerEditorProps {
  value: string
  onChange: (value: string) => void
  onSubmit: () => void
  submitting: boolean
  error?: string | null
  draftKey?: string
  maxLength?: number
  minLength?: number
  rows?: number
  placeholder?: string
  hint?: string
}

/**
 * 问答题作答框：语音输入、草稿自动保存、字数统计、Ctrl+Enter 提交。
 * 题库详情页与学习计划的 AI 题共用，保证两处交互一致。
 */
function AnswerEditor({
  value,
  onChange,
  onSubmit,
  submitting,
  error,
  draftKey,
  maxLength = 4000,
  minLength = 10,
  rows = 10,
  placeholder = '先讲核心结论，再补充原理和细节…',
  hint = '按自己的理解写完整，也可以点麦克风直接说，提交后 AI 对照参考答案给出评分和命中/遗漏要点。',
}: AnswerEditorProps) {
  const textareaRef = useRef<HTMLTextAreaElement>(null)
  const voiceBaseRef = useRef('')
  const [voiceError, setVoiceError] = useState('')
  const [saved, setSaved] = useState(false)

  const voice = useVoiceInput({
    maxSeconds: 180,
    onPartial: (text) => onChange((voiceBaseRef.current + text).slice(0, maxLength)),
    onFinal: (text) => {
      onChange((voiceBaseRef.current + text).slice(0, maxLength))
      textareaRef.current?.focus()
    },
    onError: setVoiceError,
  })

  // 进入时恢复草稿：父组件传空值时读取一次本地存储
  useEffect(() => {
    if (!draftKey) return
    const savedDraft = localStorage.getItem(draftKey)
    if (savedDraft) onChange(savedDraft)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [draftKey])

  // 输入停顿 400ms 自动保存，清空时同步删除
  useEffect(() => {
    if (!draftKey) return
    setSaved(false)
    const timer = window.setTimeout(() => {
      if (value.trim()) {
        localStorage.setItem(draftKey, value)
        setSaved(true)
      } else {
        localStorage.removeItem(draftKey)
        setSaved(false)
      }
    }, 400)
    return () => window.clearTimeout(timer)
  }, [value, draftKey])

  function toggleVoice() {
    if (voice.state === 'idle') {
      setVoiceError('')
      voiceBaseRef.current = value
      void voice.start()
    } else if (voice.state === 'recording') {
      void voice.stop()
    }
  }

  function submit() {
    if (submitting) return
    if (value.trim().length < minLength) return
    voice.cancel()
    setVoiceError('')
    onSubmit()
  }

  function clear() {
    voice.cancel()
    onChange('')
    setVoiceError('')
    if (draftKey) localStorage.removeItem(draftKey)
    setSaved(false)
    textareaRef.current?.focus()
  }

  return (
    <section className="overflow-hidden rounded-xl border border-slate-200 bg-white">
      <div className="flex items-center justify-between gap-2 px-4 py-2.5 md:px-5">
        <p className="flex items-center gap-1.5 text-sm font-medium text-slate-700">
          <Sparkles size={15} className="text-brand-600" />
          我的回答
        </p>
        <div className="flex items-center gap-2">
          {voice.state === 'recording' && (
            <span className="hidden text-xs text-rose-500 sm:inline">正在听你说…</span>
          )}
          <span className="text-xs tabular-nums text-slate-400">
            {value.length} / {maxLength}
          </span>
          <VoiceInputButton
            state={voice.state}
            seconds={voice.seconds}
            disabled={submitting}
            onClick={toggleVoice}
          />
        </div>
      </div>

      <div className="px-4 pb-4 md:px-5">
        <p className="text-xs text-slate-400">{hint}</p>

        {voiceError && <p className="mt-1 text-xs text-rose-600">{voiceError}</p>}

        {error && (
          <div className="mt-2 flex items-start gap-2 rounded-lg border border-rose-200 bg-rose-50 px-3 py-2 text-xs text-rose-700">
            <AlertCircle size={14} className="mt-0.5 shrink-0" />
            <span>{error}</span>
          </div>
        )}

        <textarea
          ref={textareaRef}
          value={value}
          maxLength={maxLength}
          onChange={(event) => onChange(event.target.value)}
          onKeyDown={(event) => {
            if ((event.metaKey || event.ctrlKey) && event.key === 'Enter') {
              event.preventDefault()
              submit()
            }
          }}
          rows={rows}
          className="mt-2 w-full resize-y rounded-xl border border-slate-200 px-3 py-2.5 text-sm leading-6 text-slate-700 outline-none transition focus:border-brand-400"
          placeholder={voice.state === 'recording' ? '正在听你说…' : placeholder}
        />

        <div className="mt-2 flex flex-wrap items-center justify-between gap-2">
          <span className="text-xs text-slate-400">
            至少 {minLength} 字 · Ctrl / ⌘ + Enter 提交 ·{' '}
            {saved ? <span className="text-brand-600">草稿已保存</span> : '草稿自动保存'}
          </span>
          <div className="flex items-center gap-2">
            <button
              type="button"
              onClick={clear}
              disabled={!value}
              className="flex items-center gap-1 rounded-lg border border-slate-200 px-2.5 py-1.5 text-xs text-slate-500 transition hover:bg-slate-50 disabled:cursor-not-allowed disabled:text-slate-300"
            >
              <Trash2 size={13} />
              清空
            </button>
            <button
              type="button"
              onClick={submit}
              disabled={value.trim().length < minLength || submitting}
              className="flex items-center gap-1.5 rounded-lg bg-brand-600 px-4 py-2 text-sm font-medium text-white transition hover:bg-brand-700 disabled:cursor-not-allowed disabled:bg-slate-200 disabled:text-slate-400"
            >
              {submitting ? <Loader2 size={14} className="animate-spin" /> : <Send size={14} />}
              {submitting ? 'AI 批改中…' : '提交作答'}
            </button>
          </div>
        </div>
      </div>
    </section>
  )
}

export default AnswerEditor
