import Editor, { loader } from '@monaco-editor/react'
import { AlertCircle, Lightbulb, Loader2, Play, Sparkles } from 'lucide-react'
import * as monaco from 'monaco-editor'
import editorWorker from 'monaco-editor/editor/editor.worker?worker'
import type { CodeLanguage, CodeRunResult } from '../../api/questionBank'
import AnswerResultCard, { type AnswerResult } from './AnswerResultCard'
import { ConsoleOutput } from './CodeConsole'

// 用本地打包的 monaco，避免编辑器依赖外部 CDN
self.MonacoEnvironment = { getWorker: () => new editorWorker() }
loader.config({ monaco })

const LANGUAGE_LABELS: Record<CodeLanguage, string> = {
  JAVA: 'Java',
  PYTHON: 'Python',
}

export interface CodeEditorPanelProps {
  language: CodeLanguage
  onLanguageChange: (language: CodeLanguage) => void
  code: string
  onCodeChange: (code: string) => void
  onRun?: () => void
  onReview?: () => void
  running?: boolean
  reviewing?: boolean
  error?: string | null
  result?: AnswerResult | null
  consoleResult?: CodeRunResult | null
  reviewLabel?: string
  hint?: string
  editorClass?: string
}

/**
 * 编程题编辑器面板：语言切换、Monaco、运行与 AI 点评、结果展示。
 * 题库编程工作台与学习计划的编码练习共用。
 */
function CodeEditorPanel({
  language,
  onLanguageChange,
  code,
  onCodeChange,
  onRun,
  onReview,
  running = false,
  reviewing = false,
  error,
  result,
  consoleResult,
  reviewLabel = 'AI 点评',
  hint = '点「运行」执行代码并查看控制台输出；点「AI 点评」会检查逻辑与边界，并记录做题进度。',
  editorClass = 'min-h-[280px] flex-1',
}: CodeEditorPanelProps) {
  const busy = running || reviewing

  return (
    <section className="flex min-h-0 flex-col overflow-hidden rounded-xl border border-slate-200 bg-white">
      <div className="flex shrink-0 flex-wrap items-center gap-2 border-b border-slate-200 px-3 py-2">
        <select
          value={language}
          onChange={(event) => onLanguageChange(event.target.value as CodeLanguage)}
          className="rounded-lg border border-slate-200 bg-white px-2 py-1 text-xs text-slate-700 outline-none focus:border-brand-400"
        >
          {(Object.keys(LANGUAGE_LABELS) as CodeLanguage[]).map((lang) => (
            <option key={lang} value={lang}>
              {LANGUAGE_LABELS[lang]}
            </option>
          ))}
        </select>

        <span className="text-[11px] text-slate-400">
          {language === 'JAVA' ? 'Main.java · 完整程序，自己构造输入' : 'main.py · 完整程序，自己构造输入'}
        </span>

        <div className="ml-auto flex items-center gap-2">
          {onRun && (
            <button
              type="button"
              onClick={onRun}
              disabled={busy}
              className="flex items-center gap-1.5 rounded-lg border border-slate-200 px-3 py-1.5 text-xs font-medium text-slate-600 transition hover:bg-slate-50 disabled:cursor-not-allowed disabled:text-slate-300"
            >
              {running ? <Loader2 size={13} className="animate-spin" /> : <Play size={13} />}
              运行
            </button>
          )}
          {onReview && (
            <button
              type="button"
              onClick={onReview}
              disabled={busy}
              className="flex items-center gap-1.5 rounded-lg bg-brand-600 px-3.5 py-1.5 text-xs font-medium text-white transition hover:bg-brand-700 disabled:cursor-not-allowed disabled:bg-slate-200 disabled:text-slate-400"
            >
              {reviewing ? <Loader2 size={13} className="animate-spin" /> : <Sparkles size={13} />}
              {reviewing ? '批改中…' : reviewLabel}
            </button>
          )}
        </div>
      </div>

      <div className={editorClass}>
        <Editor
          height="100%"
          language={language === 'JAVA' ? 'java' : 'python'}
          theme="vs-dark"
          value={code}
          onChange={(value) => onCodeChange(value ?? '')}
          options={{
            fontSize: 13,
            minimap: { enabled: false },
            scrollBeyondLastLine: false,
            tabSize: 4,
            automaticLayout: true,
            wordWrap: 'on',
            padding: { top: 10 },
          }}
        />
      </div>

      <div className="max-h-[46%] shrink-0 overflow-y-auto border-t border-slate-200 px-3 py-2">
        {error && (
          <div className="mb-2 flex items-start gap-2 rounded-lg border border-rose-200 bg-rose-50 px-3 py-2 text-xs text-rose-700">
            <AlertCircle size={14} className="mt-0.5 shrink-0" />
            <span>{error}</span>
          </div>
        )}
        {result ? (
          <AnswerResultCard result={result} />
        ) : consoleResult ? (
          <ConsoleOutput
            status={consoleResult.runStatus}
            stdout={consoleResult.stdout}
            stderr={consoleResult.stderr}
            exitCode={consoleResult.exitCode}
            runtimeMs={consoleResult.runtimeMs}
          />
        ) : (
          <p className="flex items-start gap-1.5 py-2 text-[11px] leading-5 text-slate-400">
            <Lightbulb size={12} className="mt-0.5 shrink-0 text-slate-300" />
            {hint}
          </p>
        )}
      </div>
    </section>
  )
}

export default CodeEditorPanel
