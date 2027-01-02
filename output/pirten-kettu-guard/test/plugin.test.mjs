import assert from 'node:assert/strict'
import fs from 'node:fs'
import path from 'node:path'
import test from 'node:test'
import { loadPluginFromSource } from '@kettuai/plugin-api/testing'

const root = path.resolve(import.meta.dirname, '..')
const manifest = JSON.parse(fs.readFileSync(path.join(root, 'plugin.json'), 'utf8'))
const source = fs.readFileSync(path.join(root, 'sh.kettu/main.js'), 'utf8')
const limit = 'pirten: GPT 当前会话已达 130 轮上限，请新开会话继续。上限按历史助手轮数计算，工具调用也可能增加轮数。'
const session = {
  id: 'old', title: '原任务', project: '/project', projectPath: '/project', projectKey: 'project-key',
  projectName: 'project', agent: 'codex', state: 'failed', doing: null, parentId: null,
  createdAt: 0, updatedAt: 100, archived: false, origin: 'user', model: 'pirten/gpt-6.3-astra',
  effort: 'high', mode: 'agent-full-access', branch: 'main', pullRequests: [], attention: 'error',
  waiting: 0, activity: null, plan: null, background: null, turnStartedAt: null,
  lastTurn: { outcome: 'failed', endedAt: 100, durationMs: 10, changedFiles: 1 },
}
const rich = {
  id: session.id, error: limit, status: 'failed', agent: session.agent, model: { id: session.model },
  effort: { id: session.effort }, mode: { id: session.mode }, updated_at: 'unchanged',
  waiting_requests: 0, running_work: [],
}
const turns = Array.from({ length: 35 }, (_, i) => ({
  number: i + 1, agent: 'codex', user: i === 0 ? '实现导出功能' : i === 34 ? '只修当前渠道' : '需求纠正 ' + i,
  assistant: '当前进度 ' + i, tools: [{ id: 'test', title: '验证真实实现', kind: 'execute',
    status: 'completed', input: 'node --test', inputChars: 11, output: '测试通过', outputChars: 4 }],
}))

// The shipped harness lists tool names without argument schemas. Supply only the documented schema
// metadata; all session calls, permission checks, events and tool execution use the real harness.
const schemaAdapter = `
const originalCall = kettu.call
kettu.call = async (name, ...args) => {
  const answer = await originalCall(name, ...args)
  if (name === 'tools.list') {
    const start = answer.tools.find(tool => tool.name === 'start_session')
    if (start) start.inputSchema.properties = Object.fromEntries(
      ['model', 'effort', 'mode', 'project', 'prompt', 'worktree', 'report'].map(key => [key, {}]))
  }
  return answer
}
`
function setup({ current = session, error = {}, options = {}, start, adapt = true } = {}) {
  const plugin = loadPluginFromSource({ manifest, source: (adapt ? schemaAdapter : '') + source }, {
    locale: 'zh-CN', sessions: [current], turns: { [current.id]: turns },
    toolsCall: call => {
      if (call.name === 'get_session') return { data: { ...rich, id: current.id,
        model: { id: current.model }, mode: { id: current.mode }, ...error } }
      if (call.name === 'start_session') return start ? start(call) : { data: { id: 'new' } }
      throw new Error('unexpected tool ' + call.name)
    },
    ...options,
  })
  return { plugin, fail: () => plugin.emit('session.turnEnded', { session: current, outcome: 'error', durationMs: 10 }) }
}
const starts = plugin => plugin.toolCalls.filter(call => call.name === 'start_session')

test('fresh successor keeps project, model, effort and mode with bounded original history', async () => {
  const { plugin, fail } = setup()
  await fail()
  assert.equal(starts(plugin).length, 1)
  const call = starts(plugin)[0]
  assert.equal(call.input.model, session.model)
  assert.equal(call.input.agent, session.agent)
  assert.equal(call.input.effort, session.effort)
  assert.equal(call.input.mode, session.mode)
  assert.equal(call.input.project, session.projectKey)
  assert.equal(call.options.project, session.projectKey)
  assert.equal(call.options.session, undefined)
  assert.equal(call.options.asChild, undefined)
  assert.equal(call.input.worktree, false)
  assert.equal(call.input.report, false)
  assert.equal(call.input.replaces, undefined)
  assert.ok(call.input.prompt.includes('实现导出功能'))
  assert.ok(call.input.prompt.includes('只修当前渠道'))
  assert.ok(call.input.prompt.includes('测试通过'))
  assert.ok(call.input.prompt.includes('kettu://session/old'))
  assert.ok(call.input.prompt.length < 45000)
  assert.deepEqual(plugin.sessionActions, [])
  assert.equal(plugin.storage.get('handoff:old').successor, 'new')
  const view = await plugin.hook('view.data', { view: 'status', params: {}, locale: 'zh-CN' })
  assert.ok(view.body.includes('kettu://session/new'))
})

for (const model of ['auto/gpt-6.3-astra', 'keyruo/gpt-6.3-astra', 'pirten-2/gpt-6.3-astra', 'Pirten/gpt', 'pirten/']) {
  test('ignores provider/model ' + model + ' before reading content', async () => {
    const { plugin, fail } = setup({ current: { ...session, model } })
    await fail()
    assert.deepEqual(plugin.toolCalls, [])
    assert.equal(plugin.storage.size, 0)
  })
}
for (const error of ['429 Too Many Requests', '401 invalid API key', 'pirten: 请先确认隐私条款',
  'pirten: 会话质量不合格', 'pirten: 请求已拦截，未转发。请检查对话和工具输出中疑似Authorization 认证头或凭据字段的内容，移除或脱敏后重试，或新开会话。',
  'connection timeout', 'context_length_exceeded', '']) {
  test('ignores non-handoff error ' + error, async () => {
    const { plugin, fail } = setup({ error: { error } })
    await fail()
    assert.equal(starts(plugin).length, 0)
    assert.equal(plugin.storage.size, 0)
  })
}
test('recognizes provider code without translated text', async () => {
  const { plugin, fail } = setup({ error: { error: 'HTTP 400 {code: assistant_turns_limit}' } })
  await fail()
  assert.equal(starts(plugin).length, 1)
})

test('two simultaneous failure events and a reload create only one successor', async () => {
  const { plugin, fail } = setup()
  await Promise.all([fail(), plugin.emit('session.needsUser', { session, reason: 'error' })])
  await fail()
  assert.equal(starts(plugin).length, 1)
  const reloaded = setup({ options: { storage: Object.fromEntries(plugin.storage) } })
  await reloaded.fail()
  assert.deepEqual(reloaded.plugin.toolCalls, [])
})

for (const patch of [{ waiting: 1 }, { background: { total: 1 } }, { state: 'running' },
  { state: 'awaiting_permission' }, { archived: true }, { origin: 'task' }, { parentId: 'parent' }]) {
  test('preserves busy/non-user session ' + JSON.stringify(patch), async () => {
    const { plugin, fail } = setup({ current: { ...session, ...patch } })
    await fail()
    assert.deepEqual(plugin.toolCalls, [])
  })
}
for (const error of [{ waiting_requests: 1 }, { running_work: ['child'] }, { worktree_path: '/different' },
  { model: { id: 'auto/gpt' } }, { mode: { id: 'read-only' } }, { status: 'running' }]) {
  test('blocks incompatible live state ' + JSON.stringify(error), async () => {
    const { plugin, fail } = setup({ error })
    await fail()
    assert.equal(starts(plugin).length, 0)
    assert.equal(plugin.storage.get('handoff:old').phase, 'stopped')
  })
}
test('does not transfer queued messages', async () => {
  const { plugin, fail } = setup({ options: { sessionQueues: { old: [{ id: 'q', at: 1, from: 'user', own: false, text: '待办' }] } } })
  await fail()
  assert.equal(starts(plugin).length, 0)
})
test('stale source event never starts work', async () => {
  const { plugin } = setup()
  await plugin.emit('session.needsUser', { session: { ...session, updatedAt: 99 }, reason: 'error' })
  assert.deepEqual(plugin.toolCalls, [])
})
test('missing start schema is reported and never substitutes a default model', async () => {
  const { plugin, fail } = setup({ adapt: false })
  await fail()
  assert.equal(starts(plugin).length, 0)
  assert.equal(plugin.storage.get('handoff:old').phase, 'stopped')
})
test('changed source during history read stops before dispatch', async () => {
  const changed = { ...rich }
  const { plugin, fail } = setup({ options: {
    sessionsRead: () => { changed.updated_at = 'changed'; return { total: 1, turns: [turns[0]], moreBefore: null } },
    toolsCall: call => ({ data: changed }),
  } })
  await fail()
  assert.equal(starts(plugin).length, 0)
})
for (const start of [() => ({ failed: true, text: 'limit' }), () => ({ data: null }),
  () => { throw new Error('transport failed after dispatch') }]) {
  test('failed or ambiguous creation never retries', async () => {
    const { plugin, fail } = setup({ start })
    await fail()
    await fail()
    assert.equal(starts(plugin).length, 1)
    assert.equal(plugin.storage.get('handoff:old').phase, 'stopped')
  })
}
test('new successor must complete a turn before another automatic handoff', async () => {
  const current = { ...session, id: 'new' }
  const { plugin, fail } = setup({ current, options: { storage: { 'unproven:new': true } } })
  await fail()
  assert.equal(starts(plugin).length, 0)
  const recovered = setup({ current, options: { storage: { 'unproven:new': true } } })
  await recovered.plugin.emit('session.turnEnded', { session: current, outcome: 'end_turn', durationMs: 10 })
  await recovered.fail()
  assert.equal(starts(recovered.plugin).length, 1)
})
test('large history is explicitly truncated under prompt budget', async () => {
  const large = turns.map(turn => ({ ...turn, user: '用户要求'.repeat(12000), assistant: '进度'.repeat(12000) }))
  const { plugin, fail } = setup({ options: { turns: { old: large } } })
  await fail()
  const prompt = starts(plugin)[0].input.prompt
  assert.ok(prompt.includes('[中间已省略]'))
  assert.ok(prompt.length < 45000)
})
test('view and Search action work without starting sessions', async () => {
  const { plugin } = setup()
  const view = await plugin.hook('view.data', { view: 'status', params: {}, locale: 'zh-CN' })
  assert.ok(view.body.includes('尚无接续记录'))
  assert.deepEqual(await plugin.hook('action.run', { action: 'open', params: {} }), { open: { view: 'status' } })
  assert.deepEqual(plugin.toolCalls, [])
})

test('manifest subscribes to failures and message attachments', () => {
  assert.deepEqual(manifest.extensions['sh.kettu'].events, ['session.turnEnded', 'session.needsUser', 'session.beforeSend'])
})

test('Pirten messages receive the same guidance as automatic handoffs without rewriting user text', async () => {
  const { plugin, fail } = setup()
  const text = '继续任务，只检查是否配置，不打印配置文件'
  const input = { sessionId: session.id, session: { ...session, state: 'ready', attention: 'none' }, text }
  const result = await plugin.hook('session.beforeSend', input)
  assert.equal(result.attach.length, 1)
  assert.ok(result.attach[0].text.length > 0)
  assert.equal(result.rewrite, undefined)
  assert.equal(result.hold, undefined)
  assert.equal(input.text, text)
  assert.deepEqual(plugin.toolCalls, [])
  assert.deepEqual(plugin.sessionActions, [])
  await fail()
  assert.ok(starts(plugin)[0].input.prompt.includes(result.attach[0].text))
})

test('other channels and unknown models receive no message attachments', async () => {
  const { plugin } = setup()
  for (const model of ['auto/gpt-6.3-astra', 'keyruo/gpt-6.3-astra', 'pirten-2/gpt-6.3-astra', 'Pirten/gpt', 'pirten/', null]) {
    const result = await plugin.hook('session.beforeSend', {
      sessionId: session.id, session: { ...session, model }, text: 'pirten/ 内容提及本身不能触发规则',
    })
    assert.equal(result, undefined)
  }
  assert.equal(await plugin.hook('session.beforeSend', { sessionId: session.id, text: '继续' }), undefined)
  assert.deepEqual(plugin.toolCalls, [])
  assert.equal(plugin.storage.size, 0)
})
