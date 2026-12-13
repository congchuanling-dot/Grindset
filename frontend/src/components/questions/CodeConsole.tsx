import { Terminal } from 'lucide-react'

/** 编程题运行状态与自由运行控制台输出，题库工作台与学习计划共用。 */
const RUN_STATUS_LABELS: Record<string, string> = {
  SUCCESS: '运行成功',
  COMPILE_ERROR: '编译错误',
  RUNTIME_ERROR: '运行错误',
  TIME_LIMIT_EXCEEDED: '超出时间限制',
  SYSTEM_ERROR: '系统错误',
}

const RUN_STATUS_TONES: Record<string, string> = {
  SUCCESS: 'bg-brand-50 text-brand-700',
  COMPILE_ERROR: 'bg-rose-50 text-rose-600',
  RUNTIME_ERROR: 'bg-rose-50 text-rose-600',
  TIME_LIMIT_EXCEEDED: 'bg-amber-50 text-amber-700',
  SYSTEM_ERROR: 'bg-rose-50 text-rose-600',
}

export function RunStatusChip({ status }: { status: string }) {
  return (
    <span className={`rounded-full px-2 py-0.5 text-[11px] font-medium ${RUN_STATUS_TONES[status] ?? 'bg-slate-100 text-slate-600'}`}>
      {RUN_STATUS_LABELS[status] ?? status}
    </span>
  )
}

export function ConsoleOutput({ status, stdout, stderr, exitCode, runtimeMs }: {
  status?: string | null
  stdout: string
  stderr: string
  exitCode?: number | null
  runtimeMs?: number | null
}) {
  const hasStderr = Boolean(stderr && stderr.trim())
  return (
    <div className="mt-2">
      <p className="flex items-center gap-1.5 text-[11px] font-medium text-slate-600">
        {status && <RunStatusChip status={status} />}
        <Terminal size={12} className="text-slate-400" />
        控制台输出
        {exitCode != null && <span className="text-slate-400">退出码 {exitCode}</span>}
        {runtimeMs != null && runtimeMs > 0 && <span className="text-slate-400">{runtimeMs}ms</span>}
      </p>
      <pre className="mt-1 max-h-40 overflow-auto whitespace-pre-wrap rounded-lg bg-slate-900 px-3 py-2 font-mono text-[11px] leading-5 text-slate-100">
        {(stdout ?? '').trim() || '(无标准输出)'}
      </pre>
      {hasStderr && (
        <pre className="mt-1 max-h-32 overflow-auto whitespace-pre-wrap rounded-lg bg-slate-900 px-3 py-2 font-mono text-[11px] leading-5 text-rose-200">
          {stderr}
        </pre>
      )}
    </div>
  )
}
