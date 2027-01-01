import test from 'node:test'
import assert from 'node:assert/strict'
import http from 'node:http'
import fs from 'node:fs'
import path from 'node:path'
import { once } from 'node:events'
import { setTimeout as delay } from 'node:timers/promises'
import { takeEdgeEnvironment, withEdge } from './s4-edge.mjs'

function componentFixture() {
  const allowedEnvironment = new Set(['SYSTEMROOT', 'WINDIR', 'PATH', 'TEMP', 'TMP', 'COMSPEC', 'PATHEXT', 'USERPROFILE', 'HOME', 'NPM_CONFIG_USERCONFIG', 'NPM_CONFIG_GLOBALCONFIG', 'JELLY_S4_OFFLINE_FIXTURE'])
  assert.equal(process.env.JELLY_S4_OFFLINE_FIXTURE, '1', 'SETUP: use the isolated fixture launcher')
  allowedEnvironment.add('NODE_TEST_CONTEXT')
  const edgeEnv = takeEdgeEnvironment()
  assert.ok(Object.keys(process.env).every(key => allowedEnvironment.has(key.toUpperCase())), 'SETUP: refuse inherited environment')
  const dist = path.resolve('frontend/dist')
  assert.ok(fs.existsSync(path.join(dist, 'index.html')), 'SETUP: build the frontend first')
  const uuid = n => `00000000-0000-4000-8000-${String(n).padStart(12, '0')}`
  return { edgeEnv, dist, uuid }
}

function serveAsset(res, url, dist, profileValue) {
  if (url.pathname.startsWith('/api/')) { res.writeHead(404); return res.end() }
  const file = path.resolve(dist, '.' + (url.pathname === '/' ? '/index.html' : url.pathname))
  if (!file.startsWith(dist + path.sep) || !fs.existsSync(file) || !fs.statSync(file).isFile()) { res.writeHead(404); return res.end() }
  res.setHeader('content-type', file.endsWith('.webp') ? 'image/webp' : file.endsWith('.js') ? 'text/javascript' : file.endsWith('.html') ? 'text/html' : 'text/css')
  if (file === path.join(dist, 'index.html')) {
    const marker = profileValue ? `<meta name="jelly-u3-profile" content="${profileValue}">` : ''
    return res.end(fs.readFileSync(file, 'utf8').replace('</head>', marker + '</head>'))
  }
  res.end(fs.readFileSync(file))
}

// Synthetic component boundary: this does not prove a real session or DB profile.
test('atlas_account_midnight', { timeout: 40000 }, async () => {
  const { edgeEnv, dist, uuid } = componentFixture()
  const items = [
    { id: uuid(21), turnId: uuid(1), seq: 21, role: 'USER', text: 'Synthetic before midnight', createdAt: '2026-06-01T16:59:59Z', attemptId: uuid(2), attemptStatus: 'COMPLETED', citations: [] },
    { id: uuid(22), turnId: uuid(1), seq: 22, role: 'ASSISTANT', text: 'Synthetic after midnight', createdAt: '2026-06-01T17:00:00Z', attemptId: uuid(2), attemptStatus: 'COMPLETED', citations: [] },
  ]
  let seam = false
  let finishPoll
  let releasePage
  let holdPage = false
  let pending
  let reads = 0
  let expireOlder = false
  let generation = 0
  let csrfReads = 0
  let profileValue = 'Asia/Ho_Chi_Minh vi-VN'
  let cursorSeen
  const server = http.createServer((req, res) => {
    const reply = value => { res.writeHead(200, { 'content-type': 'application/json', 'cache-control': 'no-store' }); res.end(JSON.stringify(value)) }
    const url = new URL(req.url, 'http://127.0.0.1')
    if (url.pathname === '/actuator/health') return reply({ status: 'UP' })
    if (pending && url.pathname === '/api/v1/chat/attempts/' + pending.attemptId) {
      finishPoll = () => {
        pending.attemptStatus = 'COMPLETED'
        const message = { ...pending, id: uuid(pending.seq + 1), seq: pending.seq + 1,
          role: 'ASSISTANT', text: 'Committed reply ' + pending.seq + '\nNội dung'.repeat(60) }
        items.push(message)
        reply({ attemptId: pending.attemptId, turnId: pending.turnId, status: 'COMPLETED', message, sources: [], error: null })
      }
      return
    }
    if (url.pathname === '/api/v1/csrf') {
      csrfReads++
      return reply({ headerName: 'X-CSRF-TOKEN', token: 'fixture-' + generation })
    }
    if (['/api/v1/auth/logout', '/api/v1/auth/login'].includes(url.pathname)) {
      assert.equal(req.method, 'POST')
      assert.equal(req.headers['x-csrf-token'], 'fixture-' + generation)
      generation++
      return reply({})
    }
    if (url.pathname === '/api/v1/me') return reply({ displayName: 'Synthetic owner', settingsVersion: 1 })
    if (url.pathname === '/api/v1/chat/messages') {
      reads++
      if (!items.length) return reply({ items: [], nextCursor: null })
      if (!seam) {
        const limit = Number(url.searchParams.get('limit'))
        assert.ok(limit > 0 && limit <= 50)
        const before = url.searchParams.get('before')
        const upper = before ? items.findIndex(item => 'cursor+/' + item.id === before) : items.length
        assert.ok(upper > 0)
        const start = Math.max(0, upper - limit)
        const page = { items: items.slice(start, upper), nextCursor: start ? 'cursor+/' + items[start].id : null }
        if (before && holdPage) {
          holdPage = false
          releasePage = () => reply(page)
          return
        }
        return reply(page)
      }
      if (!url.searchParams.has('before')) return reply({ items: items.slice(1), nextCursor: 'opaque+/=' })
      cursorSeen = url.searchParams.get('before')
      if (expireOlder) { res.writeHead(401, { 'cache-control': 'no-store' }); return res.end() }
      return reply({ items: items.slice(0, 1), nextCursor: null })
    }
    serveAsset(res, url, dist, profileValue)
  })
  server.listen(0, '127.0.0.1'); await once(server, 'listening')
  try {
    await withEdge(server, edgeEnv, async ({call, evaluate, wait, viewport, origin, blocked}) => {
    await viewport(1440)
    await call('Page.navigate', { url: origin + '/' })
    await wait('document.body.textContent.includes("Synthetic before midnight") && document.body.textContent.includes("Synthetic after midnight")')
    assert.equal(blocked(), 0, 'SETUP: fixture attempted no non-loopback requests')
    assert.equal(reads, 1, 'Authenticated startup reads timeline once')
    assert.equal(await evaluate('/Backend:|Health:|Error:/.test(document.body.innerText)'), false,
      'The verified Atlas shell excludes developer diagnostics')
    assert.ok(await evaluate(`(() => {
      const rail = document.querySelector('nav')?.getBoundingClientRect()
      const timeline = document.querySelector('ol').getBoundingClientRect()
      return rail?.width === 204 && rail.left === 0 && rail.height === innerHeight &&
        timeline.left >= rail.right && timeline.width <= 900
    })()`), 'Desktop Atlas has a 204px full-height rail alongside the reading column')
    const checkComposer = async () => assert.ok(await evaluate(`(() => {
      const form = document.querySelector('textarea').form
      const box = form.getBoundingClientRect()
      const send = form.querySelector('button').getBoundingClientRect()
      const column = document.querySelector('ol').getBoundingClientRect()
      return box.bottom <= innerHeight && box.bottom >= innerHeight - 48 &&
        Math.abs(box.left - column.left) <= 1 && Math.abs(box.right - column.right) <= 1 &&
        send.height >= 44 && send.width >= 44 && box.right <= innerWidth
    })()`), 'Composer stays near the viewport foot, aligned with history, with a touch-sized send action')
    await checkComposer()
    assert.deepEqual(await evaluate('[...document.querySelectorAll("ol li time")].map(t => [t.dateTime, t.textContent])'),
      [[items[0].createdAt, '01/06/2026 · 23:59'], [items[1].createdAt, '02/06/2026 · 00:00']],
      'Visible message times agree with the verified day destinations and preserve original instants')
    assert.ok(await evaluate(`(() => {
      const [user, reply] = [...document.querySelectorAll('ol li p')].map(p => p.getBoundingClientRect())
      const history = document.querySelector('ol').getBoundingClientRect()
      return user.left > reply.left && user.right === history.right && reply.right < history.right
    })()`), 'Atlas places short owner messages at right and Jelly replies at left')
    const dates = await evaluate(`[...document.querySelectorAll('button')].map(b => ({text:b.textContent, label:b.getAttribute('aria-label')}))`)
    const june1 = dates.find(d => /(?:01[\/.-]06|1 tháng 6|2026-06-01)/i.test(`${d.text} ${d.label}`))
    const june2 = dates.find(d => /(?:02[\/.-]06|2 tháng 6|2026-06-02)/i.test(`${d.text} ${d.label}`))
    assert.ok(june1 && june2, 'Account-zone midnight provides distinct accessible June 1 and June 2 day destinations')
    await evaluate(`[...document.querySelectorAll('button')].find(b => b.textContent === ${JSON.stringify(june2.text)} && b.getAttribute('aria-label') === ${JSON.stringify(june2.label)}).click()`)
    assert.equal(await evaluate('document.activeElement === document.querySelectorAll("ol li")[1]'), true, 'June 2 selection focuses the first loaded message for that day')
    await viewport(390)
    await wait('innerWidth === 390')
    const opener = 'document.querySelector(\'button[aria-haspopup="dialog"][aria-label="Mở Atlas"]\')'
    for (let i = 0; i < 20 && !await evaluate(opener + '?.offsetWidth >= 44'); i++) await delay(50)
    assert.ok(await evaluate(opener + '?.offsetWidth >= 44'), 'Compact Atlas has a visible drawer opener')
    const key = async (key, windowsVirtualKeyCode) => {
      for (const type of ['keyDown', 'keyUp']) await call('Input.dispatchKeyEvent', {
        type, key, code: key, windowsVirtualKeyCode, text: type === 'keyDown' && key === 'Enter' ? '\r' : '',
      })
    }
    await evaluate(opener + '.focus()')
    await key('Enter', 13)
    await wait('document.querySelector("dialog[open]")?.contains(document.activeElement)')
    await key('Escape', 27)
    await wait('!document.querySelector("dialog[open]") && document.activeElement === ' + opener)
    await key('Enter', 13)
    await wait('Boolean(document.querySelector("dialog[open] nav button[data-day]"))')
    await evaluate('document.querySelectorAll("dialog[open] nav button[data-day]")[1].focus()')
    await key('Enter', 13)
    await wait('!document.querySelector("dialog[open]") && document.activeElement === document.querySelectorAll("ol li")[1]')
    await call('Emulation.setTouchEmulationEnabled', { enabled: true })
    const tap = async selector => {
      const point = await evaluate(`(() => {
        const element = ${selector}
        element.scrollIntoView({block:'center'})
        const {left, top, width, height} = element.getBoundingClientRect()
        return {x:left + width / 2, y:top + height / 2, width, height}
      })()`)
      assert.ok(point.width >= 44 && point.height >= 44)
      await call('Input.dispatchTouchEvent', { type: 'touchStart', touchPoints: [{ x: point.x, y: point.y }] })
      await call('Input.dispatchTouchEvent', { type: 'touchEnd', touchPoints: [] })
    }
    for (const width of [390, 320]) {
      await viewport(width)
      await wait('innerWidth === ' + width)
      await checkComposer()
      await tap(opener)
      await wait('Boolean(document.querySelector("dialog[open] nav button[data-day]"))')
      assert.ok(await evaluate('document.documentElement.scrollWidth <= innerWidth'), 'Compact page reflows without horizontal scrolling')
      await tap('document.querySelector("dialog[open] nav button[data-day]")')
      await wait('!document.querySelector("dialog[open]") && document.activeElement === document.querySelector("ol li")')
    }
    await call('Emulation.setTouchEmulationEnabled', { enabled: false })
    await viewport(1440)
    seam = true
    items[1].text += '\nDòng văn bản thử nghiệm'.repeat(60)
    await call('Page.reload')
    await wait('document.querySelectorAll("ol li").length === 1 && document.querySelector("ol li").textContent.includes("Synthetic after midnight")')
    const top = await evaluate('document.querySelector("ol li").getBoundingClientRect().top')
    await evaluate('[...document.querySelectorAll("button")].find(b => b.textContent === "Tin nhắn trước").click()')
    await wait('document.querySelectorAll("ol li").length === 2')
    assert.equal(cursorSeen, 'opaque+/=')
    assert.deepEqual(await evaluate('[...document.querySelectorAll("ol li p")].map(p => p.textContent)'), items.map(item => item.text))
    assert.deepEqual(await evaluate('[...document.querySelectorAll("nav button[data-day]")].map(b => b.textContent)'), [june1.text, june2.text])
    const after = await evaluate('document.querySelectorAll("ol li")[1].getBoundingClientRect().top')
    assert.ok(Math.abs(after - top) <= 1, 'Prepend preserves the visible message position across account midnight: ' + top + ' -> ' + after)
    const latest = '[...document.querySelectorAll("button")].find(b => b.textContent === "Về tin mới nhất")'
    await evaluate('window.scrollTo(0, 0)')
    await wait('window.scrollY === 0 && document.querySelector("ol").getBoundingClientRect().bottom > innerHeight')
    for (let i = 0; i < 20 && !await evaluate('Boolean(' + latest + ')'); i++) await delay(50)
    assert.ok(await evaluate('Boolean(' + latest + ')'), 'A displaced reader can return to the latest message')
    await evaluate(latest + '.focus()')
    await key('Enter', 13)
    await wait('document.querySelector("ol").getBoundingClientRect().bottom <= innerHeight + 1')
    await delay(350)
    assert.equal(await evaluate('Boolean(' + latest + ')'), false, 'Latest control clears at end, marker offset ' +
      await evaluate('document.querySelector("ol").nextElementSibling.getBoundingClientRect().top - innerHeight'))
    await checkComposer()
    assert.ok(await evaluate('document.querySelector("ol").getBoundingClientRect().bottom <= document.querySelector("textarea").form.getBoundingClientRect().top'), 'Returning to latest leaves the message above the composer')
    assert.ok(await evaluate('document.activeElement === document.querySelector("ol li:last-child")'))
    await evaluate('window.scrollBy(0, document.querySelector("ol").getBoundingClientRect().bottom - innerHeight + 36)')
    await wait('document.querySelector("ol").getBoundingClientRect().bottom > document.querySelector("textarea").form.getBoundingClientRect().top')
    for (let i = 0; i < 20 && !await evaluate('Boolean(' + latest + ')'); i++) await delay(50)
    assert.ok(await evaluate('Boolean(' + latest + ')'), 'Latest remains available when the composer obscures the end of history')
    seam = false
    for (profileValue of ['', 'America/Los_Angeles vi-VN', 'Asia/Ho_Chi_Minh en-US']) {
      items[1].text = 'UTC fallback ' + profileValue
      await call('Page.reload')
      await wait(`document.querySelectorAll("ol li p")[1]?.textContent === ${JSON.stringify(items[1].text)}`)
      assert.equal(await evaluate('document.querySelectorAll("nav button").length'), 0)
      assert.deepEqual(await evaluate('[...document.querySelectorAll("ol li time")].map(t => t.textContent)'), items.map(item => item.createdAt))
    }
    seam = expireOlder = true
    profileValue = 'Asia/Ho_Chi_Minh vi-VN'
    items[1].text = 'Synthetic private timeline'
    await call('Page.reload')
    await wait('document.body.textContent.includes("Synthetic private timeline")')
    await evaluate('document.querySelector("textarea").value = "Synthetic private draft"')
    await evaluate('[...document.querySelectorAll("button")].find(b => b.textContent === "Tin nhắn trước").click()')
    await wait('Boolean(document.querySelector("input[name=username]"))')
    assert.equal(await evaluate('Boolean(document.querySelector("textarea, nav, dialog, ol")) || document.body.textContent.includes("Synthetic")'), false)
    assert.equal(await evaluate('document.activeElement === document.querySelector("input[name=username]")'), true, 'Expired cursor read returns focus to sign-in')
    const signIn = async () => {
      await evaluate(`document.querySelector("input[name=username]").value = "synthetic";
        document.querySelector("input[name=password]").value = "fixture-only";
        document.querySelector("input[name=username]").form.requestSubmit()`)
      await wait('Boolean(document.querySelector("ol li"))')
    }
    await signIn()
    await evaluate(`window.originalRead = window.fetch.bind(window)
      window.fetch = async (...args) => {
        const response = await window.originalRead(...args)
        if (String(args[0]).includes('before=')) {
          await new Promise(resolve => { window.releaseOldRead = resolve })
          window.oldStatus = response.status
        }
        return response
      }`)
    await evaluate('[...document.querySelectorAll("button")].find(b => b.textContent === "Tin nhắn trước").click()')
    await wait('typeof window.releaseOldRead === "function"')
    await evaluate('[...document.querySelectorAll("button")].find(b => b.textContent === "Đăng xuất").click()')
    await wait('Boolean(document.querySelector("input[name=username]"))')
    items[1].text = 'Synthetic fresh session'
    await signIn()
    assert.equal(generation, 3)
    assert.equal(csrfReads, 5)
    await evaluate('window.releaseOldRead()')
    await wait('window.oldStatus === 401')
    await call('Runtime.evaluate', { expression: 'new Promise(done => requestAnimationFrame(() => requestAnimationFrame(() => done(true))))', awaitPromise: true })
    assert.equal(await evaluate('document.body.textContent.includes("Synthetic fresh session")'), true, 'A late 401 cannot sign out the next session')
    seam = false
    for (const seq of [23, 25]) {
      if (seq === 25) {
        const earlier = Array.from({ length: 15 }, (_, i) => ({
          ...items[i % 2], id: uuid(i + 6), seq: i + 6, text: 'Earlier row ' + i,
          createdAt: '2026-06-01T16:50:00Z',
        }))
        items.unshift(...earlier)
      }
      finishPoll = undefined
      pending = { ...items[0], seq, id: uuid(seq), turnId: uuid(seq + 100), attemptId: uuid(seq + 200),
        attemptStatus: 'RUNNING', createdAt: '2026-06-01T17:01:00Z', text: 'Pending ' + seq + '\nĐang đọc'.repeat(60) }
      items.push(pending)
      await call('Page.reload')
      await wait('document.body.textContent.includes("Pending ' + seq + '")')
      for (let i = 0; i < 60 && !finishPoll; i++) await delay(50)
      assert.equal(typeof finishPoll, 'function', 'SETUP: pending attempt observed')
      await evaluate(seq === 23 ? 'window.scrollTo(0, document.body.scrollHeight)' : 'document.querySelector("ol li").scrollIntoView()')
      const before = await evaluate('document.querySelector("ol li").getBoundingClientRect().top')
      if (seq === 25) items[1].text = 'Updated authorized projection'
      finishPoll()
      await wait('document.body.textContent.includes("Committed reply ' + seq + '")')
      if (seq === 23) {
        assert.ok(await evaluate('document.querySelector("ol").getBoundingClientRect().bottom <= innerHeight + 1'), 'Pinned reader follows committed reply')
      } else {
        assert.equal(await evaluate('document.querySelector("ol li p").textContent'), 'Earlier row 0', 'Reader keeps the same message across a moving page boundary')
        assert.equal(await evaluate('document.querySelectorAll("ol li p")[1].textContent'), 'Updated authorized projection')
        assert.ok(Math.abs(await evaluate('document.querySelector("ol li").getBoundingClientRect().top') - before) <= 1, 'Incoming reply preserves older reading position')
      }
    }
    items.length = 0
    for (let seq = 1; seq <= 81; seq++) {
      items.push({ id: uuid(seq), seq, role: seq % 2 ? 'USER' : 'ASSISTANT',
        turnId: uuid(100 + Math.ceil(seq / 2)), attemptId: uuid(200 + Math.ceil(seq / 2)),
        attemptStatus: seq === 81 ? 'RUNNING' : 'COMPLETED', text: 'Window row ' + seq,
        createdAt: '2026-06-02T01:00:00Z', citations: [] })
    }
    pending = items.at(-1)
    finishPoll = undefined
    await call('Page.reload')
    await wait('document.body.textContent.includes("Window row 81")')
    const prepend = () => evaluate('[...document.querySelectorAll("button")].find(b => b.textContent === "Tin nhắn trước").click()')
    for (const count of [40, 60]) {
      await prepend()
      await wait('document.querySelectorAll("ol li").length === ' + count)
    }
    holdPage = true
    await prepend()
    for (let i = 0; i < 60 && (!releasePage || !finishPoll); i++) await delay(50)
    assert.ok(releasePage && finishPoll, 'SETUP: both requests held')
    finishPoll()
    await wait('document.body.textContent.includes("Committed reply 81")')
    assert.deepEqual(await evaluate('[...document.querySelectorAll("ol li p")].map(p => p.textContent)'), items.slice(-61).map(item => item.text))
    releasePage()
    await wait('[...document.querySelectorAll("button")].some(b => b.textContent === "Tin nhắn trước" && !b.disabled)')
    assert.equal(await evaluate('document.querySelectorAll("ol li").length'), 61, 'A superseded page cannot repopulate the refreshed timeline')
    items.length = 0
    await call('Page.reload')
    await wait('document.body.textContent.includes("Chưa có tin nhắn.")')
    assert.ok(await evaluate(`(() => {
      const rail = document.querySelector('nav')
      return !!rail && rail.textContent.includes('Synthetic owner') &&
        rail.querySelectorAll('button[data-day]').length === 0 &&
        rail.querySelector('footer button')?.textContent === 'Đăng xuất'
    })()`), 'Empty Atlas keeps the account and logout without phantom days')
    })
  } finally {
    server.closeAllConnections(); await new Promise(resolve => server.close(resolve))
  }
})

test('atlas_attempt_replay', { timeout: 30000 }, async () => {
  const { edgeEnv, dist, uuid } = componentFixture()
  const text = '  Bản tin thử nghiệm  '
  const posts = []
  const items = []
  const attemptId = uuid(11), turnId = uuid(12), userMessageId = uuid(13)
  const statusUrl = '/api/v1/chat/attempts/' + attemptId
  let polls = 0
  let flags = {version:1, autoEnabled:false, recallEnabled:false}
  let cancelPosts=0
  let releaseCancel
  let reads = 0
  let retryPolls = 0
  const retryTimes = []
  let rejection
  const retryId = uuid(14)
  const retries = []
  const bulletin = { sourceId: 'S1', title: 'Bulletin', url: 'https://news.example.test/',
    fetchedAt: '2026-12-20T00:05:00Z', publishedAt: '2026-12-20', validUntil: null, unit: null }
  const server = http.createServer(async (req, res) => {
    const url = new URL(req.url, 'http://127.0.0.1')
    const reply = value => {
      res.writeHead(200, { 'content-type': 'application/json', 'cache-control': 'no-store' })
      res.end(JSON.stringify(value))
    }
    if (url.pathname === '/api/v1/me') return reply({ displayName: 'Synthetic owner', settingsVersion: 1 })
    if (url.pathname === '/api/v1/csrf') return reply({ headerName: 'X-CSRF-TOKEN', token: 'synthetic' })
    if (url.pathname === '/api/v1/chat/messages') {
      reads++
      return reply({ items, nextCursor: null })
    }
    if (url.pathname === '/api/v1/memories') return reply({items:[],nextCursor:null})
    if (url.pathname === '/api/v1/memory-jobs') return reply([])
    if (url.pathname === '/api/v1/settings/memory') {
      if(req.method==='PATCH') flags={...flags,version:flags.version+1,recallEnabled:!flags.recallEnabled}
      return reply(flags)
    }
    if (url.pathname === statusUrl + '/cancel' && req.method === 'POST') {
      assert.equal(req.headers['x-csrf-token'], 'synthetic')
      cancelPosts++
      releaseCancel = () => {
        items[0].attemptStatus = 'CANCELLED'
        res.writeHead(200,{'content-type':'application/json'})
        res.end('{')
      }
      return
    }
    if (url.pathname === '/api/v1/chat/turns/' + turnId + '/retry' && req.method === 'POST') {
      assert.equal(req.headers['x-csrf-token'], 'synthetic')
      const chunks = []
      for await (const chunk of req) chunks.push(chunk)
      retries.push(JSON.parse(Buffer.concat(chunks).toString()))
      if (retries.length === 1) {
        res.writeHead(409, { 'content-type': 'application/json', 'cache-control': 'no-store' })
        return res.end(JSON.stringify({ code: 'INVALID_STATE', message: 'Operation is not allowed in this state',
          requestId: uuid(88), retryable: false }))
      }
      Object.assign(items[0], { attemptId: retryId, attemptStatus: 'RUNNING' })
      if (retries.length === 2) {
        res.writeHead(201, { 'content-type': 'application/json' })
        return res.end('{')
      }
      return reply({ turnId, userMessageId, attemptId: retryId, status: 'RUNNING', statusUrl: '/api/v1/chat/attempts/' + retryId })
    }
    if (url.pathname === '/api/v1/chat/attempts/' + retryId && req.method === 'GET') {
      retryPolls++
      retryTimes.push(performance.now())
      if (retryPolls === 1) return reply({ attemptId, turnId, status: 'CANCELLED', message: null, sources: [], error: null })
      return reply({ attemptId: retryId, turnId, status: 'RUNNING', message: null, sources: [], error: null })
    }
    if (url.pathname === '/api/v1/chat/attempts/' + retryId + '/cancel' && req.method === 'POST') {
      assert.equal(req.headers['x-csrf-token'], 'synthetic')
      items[0].attemptStatus = 'COMPLETED'
      const message = { id: uuid(15), text: 'The exhibit opens at 09:00.', createdAt: '2026-06-01T17:01:00Z' }
      items.push({ ...message, seq: 2, role: 'ASSISTANT', turnId, attemptId: retryId,
        attemptStatus: 'COMPLETED', citations: [bulletin] })
      return reply({ attemptId: retryId, turnId, status: 'COMPLETED', message, sources: [bulletin], error: null })
    }
    if (url.pathname === '/api/v1/chat/turns' && req.method === 'POST') {
      assert.equal(req.headers['x-csrf-token'], 'synthetic')
      const chunks = []
      for await (const chunk of req) chunks.push(chunk)
      posts.push(JSON.parse(Buffer.concat(chunks).toString()))
      if (rejection) {
        res.writeHead(rejection.status, { 'content-type': 'application/json', 'cache-control': 'no-store' })
        return res.end(JSON.stringify({ code: rejection.code, message: 'Synthetic rejection',
          requestId: uuid(99), retryable: rejection.status === 429 }))
      }
      if (posts.length === 1) {
        items.push({ id: userMessageId, seq: 1, role: 'USER', turnId, attemptId, attemptStatus: 'RUNNING',
          createdAt: '2026-06-01T17:00:00Z', text: posts[0].text, citations: [] })
        res.writeHead(201, { 'content-type': 'application/json' })
        res.write('{')
        res.end()
        return
      }
      return reply({ turnId, userMessageId, attemptId, status: 'RUNNING', statusUrl })
    }
    if (url.pathname === statusUrl && req.method === 'GET') {
      polls++
      return reply({ attemptId, turnId, status: 'RUNNING', message: null, sources: [], error: null })
    }
    serveAsset(res, url, dist, 'Asia/Ho_Chi_Minh vi-VN')
  })
  server.listen(0, '127.0.0.1')
  await once(server, 'listening')
  try {
    await withEdge(server, edgeEnv, async ({ call, evaluate, wait, viewport, origin }) => {
      await viewport(1440)
      await call('Page.navigate', { url: origin + '/' })
      await wait('Boolean(document.querySelector("textarea")?.form.querySelector("button:enabled"))')
      assert.deepEqual(await evaluate(`(() => {
        const box = document.querySelector('textarea')
        box.value = 'Việt'
        let count = 0
        function observe(e) { e.preventDefault(); e.stopPropagation(); count++ }
        box.form.addEventListener('submit', observe)
        const counts = [{isComposing:true},{shiftKey:true},{repeat:true},{}].map(options => {
          box.dispatchEvent(new KeyboardEvent('keydown',{key:'Enter',bubbles:true,cancelable:true,...options}))
          return count
        })
        box.form.removeEventListener('submit', observe)
        return counts
      })()`), [0,0,0,1], 'Only plain Enter submits outside composition')
      await evaluate(`(() => {
        const input = document.querySelector('textarea')
        input.value = ${JSON.stringify(text)}
        input.form.requestSubmit()
        input.form.requestSubmit()
      })()`)
      const confirm = '[...document.querySelectorAll("button")].find(b => b.textContent === "Xác nhận lại thao tác")'
      await wait('Boolean(document.querySelector("ol li")) || Boolean(document.querySelector("[role=alert]"))')
      assert.equal(posts.length, 1, 'Double submit issues a single operation before acknowledgement')
      await wait('(' + confirm + ')?.disabled === false')
      assert.equal(posts.length, 1)
      assert.equal(posts[0].text, text)
      assert.match(posts[0].clientMessageId, /^[a-f0-9-]{36}$/)
      for (let i = 0; i < 45 && !polls; i++) await delay(50)
      assert.equal(await evaluate('document.querySelector("ol li p")?.textContent'), text,
        'Lost acknowledgement reconciles committed history before deliberate replay')
      assert.equal(polls, 1, 'Reconciliation resumes observation of the accepted attempt')
      async function changeFlag() {
        await evaluate('document.querySelector("[data-atlas=open-book]").click()')
        await evaluate('document.querySelector("[data-memory=library]").click()')
        const flag = 'document.querySelector("[data-memory=recall]")'
        await wait(flag + '?.matches(":enabled")')
        const before = flags.version
        await evaluate(flag + '.click()')
        await wait(flag + '?.matches(":enabled") && Boolean(document.querySelector("ol li"))')
        assert.equal(flags.version,before+1)
        await evaluate('[...document.querySelectorAll("dialog button")].find(b=>b.textContent==="Đóng sổ").click()')
        assert.ok(await evaluate('Boolean(' + confirm + ')'), 'Settings refresh preserves unresolved operation identity')
        assert.equal(await evaluate('document.querySelector("textarea").value'), '', 'Uncertain payload is not retained in the composer after private projection invalidation')
      }
      await changeFlag()
      assert.equal(posts.length, 1, 'No implicit resend')
      await evaluate(confirm + '.click()')
      await wait('!(' + confirm + ')')
      assert.deepEqual(posts, [posts[0], posts[0]])
      await call('Page.reload')
      await wait('Boolean(document.querySelector("ol li"))')
      assert.equal(await evaluate('document.querySelectorAll("ol li").length'), 1)
      assert.equal(posts.length, 2, 'Reload never sends')
      await evaluate(`(() => {
        const transport = window.fetch.bind(window)
        window.fetch = async (url, init) => {
          const response = await transport(url, init)
          if (url === ${JSON.stringify(statusUrl)}) {
            const body = await response.json()
            await new Promise(resolve => { window.releaseSnapshot = resolve })
            window.snapshotReleased = true
            return Response.json(body)
          }
          return response
        }
      })()`)
      await wait('typeof window.releaseSnapshot === "function"')
      const cancel = '[...document.querySelectorAll("button")].find(b => b.textContent === "Hủy phản hồi")'
      const retry = '[...document.querySelectorAll("button")].find(b => b.textContent === "Thử lại lượt")'
      await evaluate(cancel + '.click()')
      for (let i = 0; i < 40 && !releaseCancel; i++) await delay(50)
      assert.ok(releaseCancel, 'SETUP: cancellation held')
      assert.ok(await evaluate(`[...document.querySelectorAll('[role=status]')].some(s => s.textContent.includes('Đang yêu cầu hủy'))`),
        'Pending cancellation is announced until the server settles it')
      assert.ok(await evaluate('document.querySelector("textarea").disabled && !(' + retry + ')'))
      releaseCancel()
      for(let i=0;i<30&&!await evaluate('Boolean('+retry+')');i++) await delay(50)
      assert.ok(await evaluate('Boolean('+retry+')'), 'Dropped cancellation acknowledgement reconciles by history while an old poll is held')
      assert.equal(cancelPosts,1,'Cancellation never auto-posts again')
      await wait('(' + retry + ')?.disabled === false')
      assert.equal(retries.length, 0)
      await evaluate(retry + '.click()')
      await wait('Boolean(document.querySelector("[role=alert]")) && (' + retry + ')?.disabled === false')
      assert.equal(retries.length, 1, 'A stale retry rejection is not replayed automatically')
      assert.ok(await evaluate('!(' + confirm + ')'))
      await evaluate(retry + '.click()')
      await wait('(' + confirm + ')?.disabled === false')
      assert.equal(retries.length, 2)
      assert.notEqual(retries[0].retryRequestId, retries[1].retryRequestId)
      await changeFlag()
      assert.equal(retries.length,2)
      await evaluate(confirm + '.click()')
      await wait('(' + cancel + ')?.disabled === false')
      assert.equal(retries.length, 3)
      assert.deepEqual(retries[1], retries[2], 'Uncertain retry reuses its original retry key')
      assert.match(retries[0].retryRequestId, /^[a-f0-9-]{36}$/)
      assert.notEqual(retries[0].retryRequestId, posts[0].clientMessageId)
      const beforeRelease = reads
      await evaluate('window.releaseSnapshot()')
      await wait('window.snapshotReleased')
      for (let i = 0; i < 90 && retryPolls < 2; i++) await delay(50)
      assert.equal(retryPolls, 2)
      assert.equal(reads, beforeRelease, 'A mismatched terminal snapshot must not advance the active retry')
      assert.ok(retryTimes[1] - retryTimes[0] >= 1900, 'Mismatched poll backs off before observing the same attempt')
      assert.equal(polls, 2, 'The old observer never schedules another poll')
      assert.equal(await evaluate('document.querySelectorAll("ol li").length'), 1)
      await evaluate(cancel + '.click()')
      await wait('document.querySelectorAll("ol li").length === 2 && !document.querySelector("textarea").disabled')
      assert.equal(await evaluate('document.querySelector("ol li:last-child p").textContent'), items[1].text)
      assert.ok(await evaluate('!(' + retry + ') && !(' + cancel + ')'))
      assert.ok(await evaluate(`(() => {
        const link = document.querySelector('ol li:last-child a')
        return link?.href === 'https://news.example.test/' && link.target === '_blank' &&
          link.relList.contains('noopener') && link.relList.contains('noreferrer')
      })()`), 'Completion wins the cancellation race and exposes the committed bulletin link')
      items[0].text = '[link](javascript:void(0)) <img src="/untrusted"> **nội dung**'
      items[1].citations = [{ ...bulletin, unit: '°C' }]
      await call('Page.reload')
      await wait('document.querySelector("ol li p")?.textContent === ' + JSON.stringify(items[0].text))
      assert.equal(await evaluate('document.querySelectorAll("ol li:first-child p :is(img,a,strong)").length'), 0)
      assert.equal(await evaluate('document.querySelectorAll("ol a").length'), 0,
        'Inconsistent bulletin and weather metadata cannot inherit a catalog link')
      const missingGuidance = []
      for (const [status, code, expected] of [
        [409, 'GENERATION_BUSY', 'đang có phản hồi'],
        [409, 'IDEMPOTENCY_CONFLICT', 'khác nội dung'],
        [429, 'RATE_LIMIT', 'quá nhanh'],
      ]) {
        rejection = { status, code }
        const sent = posts.length
        await evaluate('document.querySelector("textarea").value="Giữ bản nháp"; document.querySelector("textarea").form.requestSubmit()')
        for (let i = 0; i < 40 && posts.length === sent; i++) await delay(50)
        await wait('!document.querySelector("textarea").disabled && Boolean(document.querySelector("[role=alert]"))')
        assert.equal(posts.length, sent + 1)
        assert.equal(await evaluate('document.querySelector("textarea").value'), 'Giữ bản nháp')
        if (!await evaluate('document.querySelector("[role=alert]").textContent.toLowerCase().includes(' + JSON.stringify(expected) + ')'))
          missingGuidance.push(code)
      }
      assert.deepEqual(missingGuidance, [], 'Each rejection gives distinct recovery guidance without a new send')
    })
  } finally {
    server.closeAllConnections()
    await new Promise(resolve => server.close(resolve))
  }
})

test('atlas_local_search', { timeout: 30000 }, async () => {
  const { edgeEnv, dist, uuid } = componentFixture()
  const titles = [{ id: uuid(1), version: 1, title: 'Đảo Ngọc' }, { id: uuid(2), version: 1, title: 'Mưa' }]
  const documents = titles.map((row, i) => ({ ...row, aliases: [], nextCursor: '', blocks: [{
    id: uuid(i + 10), version: 2, text: i ? 'Tôi thích bầu trời sau mưa.' : 'Tôi thích bầu trời trên đảo.',
    pinned: false, priority: 'NORMAL', epistemic: 'USER_REPORTED', eligible: true, allowed: false,
    sourceRefs: [{ sourceRef: uuid(i + 20), revision: 3, label: 'Owner text' }],
  }] }))
  let detailReads = 0
  let secondBlockPage = false
  let holdMore = false
  let releaseMore
  let rejectEdit
  let previewCount = 0, applyCount = 0, historyReads = 0
  let operationId
  let unavailable = false
  let flags = { version: 1, autoEnabled: false, recallEnabled: false }
  let requests = 0
  let queryDetected = false
  let paged = false
  let cursorUsed
  const server = http.createServer((req, res) => {
    const url = new URL(req.url, 'http://127.0.0.1')
    if (!/^\/assets\/atlas-(dark|light)-[\w-]+\.webp$/.test(url.pathname) || url.search) requests++
    else console.log('Local theme background',url.pathname)
    console.log("Local fixture resource",url.pathname.startsWith("/assets/")?url.pathname:"non-asset",requests)
    if (url.searchParams.has('query') || url.searchParams.has('q')) queryDetected = true
    const reply = value => {
      res.writeHead(200, { 'content-type': 'application/json', 'cache-control': 'no-store' })
      res.end(JSON.stringify(value))
    }
    const doc = documents.find(d => url.pathname === '/api/v1/memories/' + d.id)
    if (doc) {
      detailReads++
      if (secondBlockPage && doc === documents[0] && !url.searchParams.has('cursor')) {
        return reply({ ...doc, blocks: [{ ...doc.blocks[0], id: uuid(9), text: 'Không rõ.', sourceRefs: [] }], nextCursor: uuid(9) })
      }
      if (secondBlockPage && doc === documents[0]) assert.equal(url.searchParams.get('cursor'), uuid(9))
      return reply(doc)
    }
    if (url.pathname === '/api/v1/memory-blocks/' + uuid(10) && req.method === 'PATCH') {
      assert.equal(req.headers['x-csrf-token'], 'synthetic')
      rejectEdit = () => {
        res.writeHead(409, { 'content-type': 'application/json', 'cache-control': 'no-store' })
        res.end(JSON.stringify({ code: 'VERSION_CONFLICT', message: 'Conflict', requestId: uuid(40), retryable: false }))
      }
      return
    }
    switch (url.pathname) {
      case '/api/v1/csrf': return reply({ headerName: 'X-CSRF-TOKEN', token: 'synthetic' })
      case '/api/v1/auth/logout': res.writeHead(204, { 'cache-control': 'no-store' }); return res.end()
      case '/api/v1/me': return reply({ displayName: 'Synthetic owner', settingsVersion: 1 })
      case '/api/v1/chat/messages':
        historyReads++
        return reply({ items: [], nextCursor: null })
      case '/api/v1/privacy/preview':
        previewCount++
        return reply({ previewId: uuid(50 + previewCount), operation: 'REMOVE',
          expiresAt: Date.now() + (previewCount === 1 ? -1000 : 60000),
          affectedCounts: { sources: 1, blocks: 1, attempts: 0 } })
      case '/api/v1/privacy/apply': {
        applyCount++
        let body = ''
        req.on('data', chunk => { body += chunk })
        req.on('end', () => {
          const operation = JSON.parse(body)
          assert.equal(operation.previewId, uuid(50 + previewCount))
          operationId = operation.requestId
          if (unavailable) { res.writeHead(503); return res.end() }
          reply({ requestId: operationId, status: 'PENDING', purgeStatus: 'NONE' })
        })
        return
      }
      case '/api/v1/privacy/operations/' + operationId:
        if (unavailable) { res.writeHead(503); return res.end() }
        return reply({ requestId: operationId, status: 'EFFECTIVE', purgeStatus: 'NONE' })
      case '/api/v1/memories':
        if (url.searchParams.has('cursor')) {
          cursorUsed = url.searchParams.get('cursor')
          if (holdMore) {
            releaseMore = () => reply({ items: [{ id: uuid(4), version: 1, title: 'Stale page' }], nextCursor: '' })
            return
          }
          return reply({ items: [titles[1], { id: uuid(3), version: 1, title: 'Đảo xa' }], nextCursor: '' })
        }
        return reply({ items: titles, nextCursor: paged ? titles[1].id : '' })
      case '/api/v1/memory-jobs': return reply([])
      case '/api/v1/settings/memory': {
        if (req.method === 'GET') return reply(flags)
        assert.equal(req.method, 'PATCH')
        assert.equal(req.headers['x-csrf-token'], 'synthetic')
        let input = ''
        req.on('data', chunk => { input += chunk })
        req.on('end', () => {
          const body = JSON.parse(input)
          assert.equal(body.expectedVersion, flags.version)
          assert.equal(body.autoEnabled, false)
          flags = { ...flags, version: flags.version + 1, recallEnabled: body.recallEnabled }
          reply(flags)
        })
        return
      }
      default: serveAsset(res, url, dist, 'Asia/Ho_Chi_Minh vi-VN')
    }
  })
  server.listen(0, '127.0.0.1')
  await once(server, 'listening')
  try {
    await withEdge(server, edgeEnv, async ({ call, evaluate, wait, viewport, origin }) => {
      await viewport(1440)
      await call('Page.navigate', { url: origin + '/' })
      await wait('document.body.textContent.includes("Chưa có tin nhắn.")')
      await evaluate('document.querySelector("[data-atlas=open-book]").click()')
      await evaluate('document.querySelector("[data-memory=library]").click()')
      const rows = '[...document.querySelectorAll("[data-memory=document]")].map(b => b.textContent)'
      await wait('document.querySelector("[data-memory=recall]")?.matches(":enabled")')
      assert.deepEqual(await evaluate(rows), titles.map(t => t.title))
      const baseline = requests
      const search = async value => {
        await evaluate(`document.querySelector('[aria-label="Tìm bộ nhớ"]').select()`)
        await call('Input.insertText', { text: value })
        await evaluate('[...document.querySelectorAll("button")].find(b => b.textContent === "Tìm").click()')
        await delay(150)
      }
      await search('dao ngoc')
      assert.equal(requests, baseline, 'Loaded-only search must issue zero additional requests')
      assert.equal(queryDetected, false, 'Unfiltered listing omits the query key entirely')
      assert.deepEqual(await evaluate(rows), ['Đảo Ngọc'])
      assert.equal(await evaluate('document.querySelector("[data-memory=document] mark")?.textContent'), 'Đảo Ngọc')
      await search('ƯA')
      assert.deepEqual(await evaluate(rows), ['Mưa'])
      await search('synthetic-sentinel-038')
      assert.deepEqual(await evaluate(rows), [])
      assert.ok(await evaluate('document.body.textContent.includes("Chỉ tìm trong nội dung đã tải")'))
      assert.ok(await evaluate('!location.href.includes("synthetic-sentinel") && localStorage.length === 0 && sessionStorage.length === 0'))
      assert.equal(requests, baseline)
      paged = true
      await evaluate('document.querySelector("[data-memory=library]").click()')
      await wait('document.querySelector("[data-memory=recall]")?.matches(":enabled")')
      await search('dao')
      const beforeMore = requests
      await evaluate('[...document.querySelectorAll("button")].find(b => b.textContent === "Trang sau").click()')
      await wait('document.querySelector("[data-memory=recall]")?.matches(":enabled") && document.body.textContent.includes("Đảo xa")')
      assert.equal(cursorUsed, titles[1].id)
      assert.equal(requests - beforeMore, 1, 'Explicit load more fetches one authorized page only')
      assert.deepEqual(await evaluate(rows), ['Đảo Ngọc', 'Đảo xa'])
      assert.deepEqual(await evaluate('[...document.querySelectorAll("[data-memory=document] mark")].map(m => m.textContent)'), ['Đảo', 'Đảo'])
      await search('mua')
      assert.deepEqual(await evaluate(rows), ['Mưa'])
      assert.equal(queryDetected, false)
      assert.equal(detailReads, 0, 'No automatic detail reads')
      const openTitle = async title => {
        await evaluate('[...document.querySelectorAll("[data-memory=document]")].find(b => b.textContent === ' + JSON.stringify(title) + ').click()')
        await wait('[...document.querySelectorAll(".memory h3")].some(h => h.textContent === ' + JSON.stringify(title) + ')')
      }
      await openTitle('Mưa')
      await search('dao ngoc')
      await openTitle('Đảo Ngọc')
      assert.equal(detailReads, 2)
      const afterOpen = requests
      await search('BAU troi')
      assert.equal(requests, afterOpen)
      assert.deepEqual(await evaluate(rows), ['Đảo Ngọc', 'Mưa'], 'Local search includes previously opened authorized blocks')
      assert.deepEqual(await evaluate('[...document.querySelectorAll("[data-memory=hit] mark")].map(m => m.textContent)'), ['bầu trời', 'bầu trời'])
      for (const [action, index] of [['next', 0], ['next', 1], ['previous', 0]]) {
        await evaluate('document.querySelector("[data-memory=' + action + ']").click()')
        await wait('document.activeElement === document.querySelectorAll("[data-memory=hit]")[' + index + ']')
      }
      assert.equal(requests, afterOpen, 'Local match navigation does not refetch details')
      assert.deepEqual(await evaluate('[...document.querySelectorAll("[data-memory=excerpt]")].map(e=>e.textContent)'),
        documents.map(doc => doc.blocks[0].text), 'Recall-off overview shows verbatim loaded statements in document order')
      assert.equal(requests, afterOpen, 'Overview uses only the opened documents')
      await evaluate('document.querySelectorAll("[data-memory=hit]")[1].click()')
      const leaf = 'document.querySelector("[data-leaf=current]")'
      assert.ok(await evaluate(leaf + '?.textContent.includes("sau mưa")'), 'A search hit opens its authorized reading page')
      await viewport(390)
      await wait('Boolean(document.querySelector(".atlas-open"))')
      assert.ok(await evaluate(leaf + '?.textContent.includes("sau mưa")'))
      assert.ok(await evaluate('document.querySelector("[data-leaf=current] .etch") && document.querySelector(".leaves .bookmark") && document.querySelector(".leaves").getBoundingClientRect().top <= 185'),
        'Compact reader keeps the illustrated page and Jelly bookmark visible above the fold')
      const drag = 'document.querySelector("[data-leaf=drag]")'
      const point = await evaluate('(() => {const r='+drag+'.getBoundingClientRect();return [r.x+r.width/2,r.y+r.height/2]})()')
      await call('Emulation.setTouchEmulationEnabled',{enabled:true,maxTouchPoints:1})
      const touch = (type, offset) => call('Input.dispatchTouchEvent',{type,touchPoints:offset==null?[]:[{x:point[0]+offset,y:point[1]}]})
      await evaluate(`(() => {
        const start = AudioBufferSourceNode.prototype.start
        window.played = 0
        AudioBufferSourceNode.prototype.start = function(...args) {window.played++; return start.apply(this,args)}
        const connect = GainNode.prototype.connect
        GainNode.prototype.connect = function(dest) {
          if(dest !== this.context.destination) return connect.call(this,dest)
          const stream = this.context.createMediaStreamDestination()
          window.recorder = new MediaRecorder(stream.stream,{mimeType:'audio/webm;codecs=opus'})
          recorder.ondataavailable = async event => {
            const data = await event.data.arrayBuffer()
            const decoded = await this.context.decodeAudioData(data.slice(0))
            window.peak = decoded.getChannelData(0).reduce((a,v)=>Math.max(a,Math.abs(v)),0)
            window.foley = btoa(Array.from(new Uint8Array(data),x=>String.fromCharCode(x)).join(''))
          }
          return connect.call(this,stream)
        }
        document.querySelector('[data-atlas=paper]').focus()
      })()`)
      for (const type of ['keyDown','keyUp']) await call('Input.dispatchKeyEvent',{type,key:' ',code:'Space',windowsVirtualKeyCode:32})
      await wait('window.played===1')
      await delay(650)
      await evaluate('recorder.start()')
      const frames = []
      const begin = performance.now()
      const capture = async () => {
        const {data}=await call('Page.captureScreenshot',{format:'jpeg',quality:78})
        frames.push([Math.round(performance.now()-begin),data])
      }
      await capture()
      await touch('touchStart',0)
      for(const x of [24,55,82,110]) {await touch('touchMove',x);await capture()}
      await delay(90)
      assert.ok(await evaluate('document.querySelectorAll("[data-leaf=curve] i").length >= 8 && new Set([...document.querySelectorAll("[data-leaf=curve] i")].map(i=>getComputedStyle(i).transform)).size>4'), 'Dragging bends the leaf in depth')
      const depth = await evaluate('document.documentElement.dataset.depth')
      await evaluate('document.querySelector("dialog[open] [data-atlas=theme]").click()')
      assert.equal(await evaluate('document.documentElement.dataset.depth'),depth,'Hold theme until page settles')
      await touch('touchEnd')
      for(let k=0;k<12;k++) {await capture();await delay(16)}
      await wait(leaf + '?.textContent.includes("trên đảo")')
      await delay(550)
      assert.notEqual(await evaluate('document.documentElement.dataset.depth'),depth,'Apply queued theme after turn')
      assert.equal(await evaluate('window.played'),2,'Committed touch turn plays exactly one paper sound')
      await evaluate('recorder.stop()')
      await wait('Boolean(window.foley)')
      assert.ok(await evaluate('peak>0.001 && peak<=1'),'Rendered paper audio has a non-silent peak')
      const evidence = 'docs/verification/S4-05/runs/final-01/final-motion/'
      fs.writeFileSync(evidence+'paper.webm',Buffer.from(await evaluate('foley'),'base64'))
      console.log('PASS recorded touch turn frames',frames.length,'paper peak',await evaluate('peak'))
      fs.writeFileSync(evidence+'turn.html',`<!doctype html><meta charset=utf-8><title>Atlas · synthetic Edge touch recording</title><style>body{background:#142b36;text-align:center;color:white;font:16px system-ui}img{height:85vh;display:block;margin:auto}</style><img alt="Captured synthetic touch turn"><button>Replay</button><script>const f=${JSON.stringify(frames)};const img=document.querySelector('img');function replay(){document.querySelector('button').disabled=true;for(const [t,jpg] of f)setTimeout(()=>img.src='data:image/jpeg;base64,'+jpg,t);setTimeout(()=>document.querySelector('button').disabled=false,f.at(-1)[0])}document.querySelector('button').onclick=replay; replay()</script>`)
      await evaluate('document.querySelector("[data-leaf=next]").click()')
      await wait(leaf + '?.textContent.includes("sau mưa")')
      await evaluate('document.querySelector("[data-leaf=index]").click()')
      await viewport(1440)
      assert.equal(requests,afterOpen,'Page turns within loaded search results do not fetch')
      await evaluate('document.querySelector("[data-memory=read]").click()')
      await wait('Boolean(document.querySelector("[data-leaf=current]"))')
      assert.ok(await evaluate(leaf + '.textContent.includes("Vài nét về bạn") && document.querySelector(".facing").textContent.includes("trên đảo")'),
        'Reading begins with the authorized overview facing the first loaded block')
      await evaluate('document.querySelector("[data-leaf=index]").click()')

      await evaluate('document.querySelectorAll("[data-memory=excerpt]")[1].click()')
      await wait('document.activeElement?.matches("[data-memory=trace]")')
      assert.equal(detailReads, 3)
      assert.ok(await evaluate('document.activeElement.textContent.includes("Owner text") && document.activeElement.textContent.includes("v2") && document.activeElement.textContent.includes("r3")'))
      await evaluate('document.querySelector("[data-memory=back]").click()')
      await wait('document.activeElement === document.querySelectorAll("[data-memory=excerpt]")[1]')
      const visibility = hidden => evaluate(`(() => {
        Object.defineProperty(document, 'hidden', { configurable: true, value: ${hidden} })
        document.dispatchEvent(new Event('visibilitychange'))
      })()`)
      await visibility(true)
      await delay(100)
      assert.equal(await evaluate('document.querySelectorAll(".memory article, .memory mark, [data-memory=document], .memory input").length'), 0,
        'Losing visibility masks memory details, local matches, titles and drafts')
      await visibility(false)
      await wait('Boolean(document.querySelector("[data-atlas=open-book]"))')
      await evaluate('document.querySelector("[data-atlas=open-book]").click()')
      await wait('document.querySelector("[data-memory=library]:enabled")?.checkVisibility()')
      await evaluate('document.querySelector("[data-memory=library]").click()')
      await wait('document.querySelector("[data-memory=recall]")?.matches(":enabled")')
      assert.equal(await evaluate('document.querySelector(".memory [role=search] input").value'), '')
      holdMore = true
      await evaluate('[...document.querySelectorAll("button")].find(b => b.textContent === "Trang sau").click()')
      for (let i = 0; i < 40 && !releaseMore; i++) await delay(50)
      assert.ok(releaseMore)
      await visibility(true)
      await wait('!document.querySelector("[data-memory=document]")')
      await visibility(false)
      await wait('Boolean(document.querySelector("[data-atlas=open-book]"))')
      await evaluate('document.querySelector("[data-atlas=open-book]").click()')
      await wait('document.querySelector("[data-memory=library]:enabled")?.checkVisibility()')
      releaseMore()
      await delay(150)
      assert.equal(await evaluate('document.body.textContent.includes("Stale page")'), false)
      assert.equal(detailReads, 3, 'Resume does not prefetch details')
      await evaluate('document.querySelector("[data-memory=library]").click()')
      await wait('document.querySelector("[data-memory=recall]")?.matches(":enabled")')
      await openTitle('Đảo Ngọc')
      assert.ok(await evaluate('document.querySelector("[data-memory=forward]")?.matches(":enabled")'), 'Book offers explicit next document')
      for (const [direction,title] of [['forward','Mưa'],['backward','Đảo Ngọc']]) {
        await evaluate('document.querySelector("[data-memory=' + direction + ']").click()')
        await wait('document.activeElement?.matches("h3") && document.activeElement.textContent === ' + JSON.stringify(title))
        await viewport(390)
        await wait('Boolean(document.querySelector(".atlas-open"))')
        assert.equal(await evaluate('document.activeElement.textContent'), title)
        await viewport(1440)
      }
      const clickText = label => evaluate('[...document.querySelectorAll(".memory button")].find(b => b.textContent === ' + JSON.stringify(label) + ').click()')
      await clickText('Thư viện')
      await wait('document.querySelector("[data-memory=recall]")?.matches(":enabled")')
      await openTitle('Đảo Ngọc')
      await search('bau troi')
      await clickText('Sửa')
      await evaluate(`document.querySelector('[aria-label="Sửa bộ nhớ"]').select()`)
      await call('Input.insertText', { text: 'Tôi thích biển.' })
      await clickText('Lưu sửa đổi')
      for(let i=0; i<40 && !rejectEdit; i++) await delay(50)
      assert.ok(rejectEdit, 'SETUP: edit held')
      assert.equal(await evaluate('document.body.textContent.includes("bầu trời") || Boolean(document.querySelector(".memory mark"))'), false,
        'Editing immediately removes uncertain text and search highlights before settlement')
      rejectEdit()
      await wait('document.querySelector(".memory [role=alert]")?.textContent.includes("đã thay đổi")')
      assert.deepEqual(await evaluate(rows), [])
      await clickText('Thư viện')
      await wait('document.querySelector("[data-memory=recall]")?.matches(":enabled")')
      await openTitle('Đảo Ngọc')
      documents[0].blocks[0].sourceRefs[0].revision++
      await evaluate('document.querySelector("[data-memory=excerpt]").click()')
      await wait('document.querySelector(".memory [role=alert]")?.textContent.includes("đã thay đổi")')
      assert.equal(await evaluate('document.body.textContent.includes("bầu trời") || Boolean(document.querySelector("[data-memory=trace], [data-memory=back]"))'), false)
      secondBlockPage = true
      await clickText('Thư viện')
      await wait('document.querySelector("[data-memory=recall]")?.matches(":enabled")')
      await openTitle('Đảo Ngọc')
      assert.equal(await evaluate('document.querySelectorAll("[data-memory=excerpt]").length'), 0)
      await clickText('Xem tiếp')
      await wait('Boolean(document.querySelector("[data-memory=excerpt]"))')
      const beforeTrace = detailReads
      await evaluate('document.querySelector("[data-memory=excerpt]").click()')
      await wait('Boolean(document.querySelector("[data-memory=trace], .memory [role=alert]"))')
      assert.equal(detailReads, beforeTrace + 1)
      assert.ok(await evaluate('document.querySelector("[data-memory=trace]")?.textContent.includes("r4")'),
        'An excerpt on a later page revalidates its own authorized cursor and revision')
      secondBlockPage = false
      const reported = 'The user reports preferring diagrams before code.'
      documents[0].blocks[0].text = reported
      documents[0].blocks[0].sourceRefs[0].label = 'User message'
      await clickText('Thư viện')
      await wait('document.querySelector("[data-memory=recall]")?.matches(":enabled")')
      await openTitle('Đảo Ngọc')
      assert.equal(await evaluate('document.querySelector("[data-memory=excerpt]")?.textContent'), reported,
        'A traceable USER_REPORTED preference from the synthetic producer is quoted verbatim')
      const remove = 'document.querySelector("[data-memory=remove]")'
      await evaluate(remove + '.click()')
      await wait('document.querySelector(".memory fieldset")?.disabled === false && Boolean(document.querySelector("[data-memory=confirm], .memory [role=alert]"))')
      assert.equal(await evaluate('Boolean(document.querySelector("[data-memory=confirm]:enabled"))'), false,
        'Expired preview cannot be confirmed')
      assert.equal(applyCount, 0)
      await evaluate(remove + '.click()')
      await wait('Boolean(document.querySelector("[data-memory=confirm]:enabled"))')
      const historyBefore = historyReads
      await evaluate('document.querySelector("[data-memory=confirm]").click()')
      await wait('Boolean(document.querySelector("[data-memory=blocked]")) && !document.querySelector(".memory fieldset").disabled')
      assert.equal(historyReads, historyBefore, 'Pending privacy receipt cannot refresh private history')
      await evaluate('[...document.querySelectorAll("dialog button")].find(b=>b.textContent==="Đóng sổ").click()')
      const resume = 'document.querySelector("[data-atlas=reconcile]")'
      assert.ok(await evaluate(resume + '?.checkVisibility()'), 'Closing the book leaves a visible route back to the pending receipt')
      await evaluate(resume + '.click()')
      await wait('document.querySelector("[data-memory=blocked]")?.checkVisibility()')
      assert.ok(await evaluate('document.querySelector("[data-memory=library]").disabled && !document.querySelector("[data-memory=verified]")'))
      await clickText('Kiểm tra trạng thái')
      await wait('Boolean(document.querySelector("[data-memory=effective]")) && !document.querySelector(".memory fieldset").disabled')
      assert.equal(historyReads, historyBefore + 1)
      assert.equal(applyCount, 1)
      await clickText('Thư viện')
      await wait('document.querySelector("[data-memory=recall]")?.matches(":enabled")')
      await openTitle('Đảo Ngọc')
      unavailable = true
      await evaluate(remove + '.click()')
      await wait('Boolean(document.querySelector("[data-memory=confirm]:enabled"))')
      await evaluate('document.querySelector("[data-memory=confirm]").click()')
      await wait('Boolean(document.querySelector(".memory [role=alert]")) && !document.querySelector(".memory fieldset").disabled')
      assert.ok(await evaluate('document.querySelector("[data-memory=library]").disabled && Boolean(document.querySelector("[data-memory=blocked]"))'),
        'Unconfirmed privacy operation remains locked and recoverable by request ID')
      unavailable = false
      await visibility(true)
      await wait('!document.querySelector(".memory")')
      await visibility(false)
      await wait('Boolean(document.querySelector("[data-atlas=open-book]"))')
      await evaluate('document.querySelector("[data-atlas=open-book]").click()')
      await delay(250)
      assert.ok(await evaluate('document.querySelector("[data-memory=effective]")?.checkVisibility()'),
        'Revalidate the unresolved receipt by owner-scoped status GET before restoring any private view')
      await wait('Boolean(document.querySelector("[data-memory=effective]")) && !document.querySelector(".memory fieldset").disabled')
      assert.equal(applyCount, 2, 'Reconciliation uses only status GETs')
      await clickText('Thư viện')
      await wait('document.querySelector("[data-memory=recall]")?.matches(":enabled")')
      await openTitle('Đảo Ngọc')
      await search('diagrams')
      for (const enabled of [true, false]) {
        await evaluate('document.querySelector("[data-memory=recall]").click()')
        await wait('document.querySelector("[data-memory=recall]")?.getAttribute("aria-pressed") === "' + enabled + '" && !document.querySelector(".memory fieldset").disabled')
        assert.equal(flags.recallEnabled, enabled)
        assert.equal(await evaluate('document.querySelectorAll(".memory mark, [data-memory=excerpt], [data-memory=document]").length'), 0,
          'A memory policy change clears earlier loaded projections in either direction')
      }
      await clickText('Thư viện')
      await wait('document.querySelector("[data-memory=recall]")?.matches(":enabled")')
      releaseMore = undefined
      await clickText('Trang sau')
      for(let i=0; i<40 && !releaseMore; i++) await delay(50)
      assert.ok(releaseMore, 'SETUP: pagination held at logout')
      await evaluate('[...document.querySelectorAll("button")].find(b=>b.textContent==="Đăng xuất").click()')
      await wait('Boolean(document.querySelector("input[name=username]"))')
      releaseMore()
      await delay(150)
      assert.equal(await evaluate('Boolean(document.querySelector(".memory")) || document.body.textContent.includes("Stale page")'), false)
    })
  } finally {
    server.closeAllConnections()
    await new Promise(resolve => server.close(resolve))
  }
})

test('atlas_scene_resume', { timeout: 35000 }, async () => {
  const { edgeEnv, dist, uuid } = componentFixture()
  const row = { id: uuid(1), title: 'Memory', version: 1 }
  let reads = 0, polls = 0, mutations = 0
  const server = http.createServer((req, res) => {
    if (req.method !== 'GET') mutations++
    const url = new URL(req.url, 'http://127.0.0.1')
    const reply = value => {
      res.writeHead(200, { 'content-type': 'application/json', 'cache-control': 'no-store' })
      res.end(JSON.stringify(value))
    }
    switch (url.pathname) {
      case '/api/v1/me': return reply({ displayName: 'Synthetic owner', settingsVersion: 1 })
      case '/api/v1/chat/messages':
        reads++
        return reply({ items: [{ id: uuid(2), seq: 1, turnId: uuid(3), role: 'USER', text: 'Dòng thử nghiệm. '.repeat(380),
          createdAt: '2026-06-01T17:00:00Z', attemptId: uuid(4), attemptStatus: 'RUNNING', citations: [] }], nextCursor: null })
      case '/api/v1/chat/attempts/' + uuid(4):
        polls++
        return reply({ attemptId: uuid(4), turnId: uuid(3), status: 'RUNNING', message: null, sources: [], error: null })
      case '/api/v1/memories': return reply({ items: [row], nextCursor: '' })
      case '/api/v1/memories/' + uuid(1):
        return reply({ ...row, aliases: [], nextCursor: '', blocks: [{ id: uuid(5), version: 1,
          text: 'Tôi thích sóng biển.', allowed: false, eligible: true, pinned: false, priority: 'NORMAL',
          epistemic: 'USER_REPORTED', sourceRefs: [{ sourceRef: uuid(6), revision: 1, label: 'Owner text' }] }] })
      case '/api/v1/memory-jobs': return reply([])
      case '/api/v1/settings/memory': return reply({ version: 1, autoEnabled: false, recallEnabled: false })
      default: serveAsset(res, url, dist, 'Asia/Ho_Chi_Minh vi-VN')
    }
  })
  server.listen(0, '127.0.0.1')
  await once(server, 'listening')
  try {
    await withEdge(server, edgeEnv, async ({call, evaluate, wait, viewport, origin}) => {
      await viewport(1440)
      await call('Emulation.setEmulatedMedia', { features: [{name:'prefers-color-scheme',value:'light'}] })
      await call('Page.navigate', { url: origin + '/' })
      await wait('Boolean(document.querySelector("ol li"))')
      assert.ok(await evaluate('getComputedStyle(document.querySelector("nav .atlas-brand")).backgroundImage.includes("url(") && Boolean(document.querySelector("nav [aria-current]"))'), 'Atlas engraved route and current destination')
      const mascot = 'document.querySelector("[data-atlas=mascot]")'
      assert.ok(await evaluate(mascot + '?.matches("button")'),'Jelly interaction is keyboard accessible')
      await evaluate(mascot + '.focus(); ' + mascot + '.click()')
      await delay(150)
      assert.ok(await evaluate('document.getElementById("look").hasAttribute("transform")'), 'Jelly acknowledges interaction with a nod')
      const contrast = () => evaluate(`(() => {
        function luminance(rgb) {
          return rgb.match(/[0-9.]+/g).slice(0,3).reduce((sum,v,i)=>{
            const s = v / 255
            return sum + [0.2126,0.7152,0.0722][i] * (s<=.04045 ? s/12.92 : ((s+.055)/1.055)**2.4)
          },.05)
        }
        return [...document.querySelectorAll('main h2, .atlas-reading li time, .atlas-reading li strong, .atlas-reading li p, button[data-memory=source], .atlas-reading [role=status], .atlas-reading textarea')].map(el=>{
          let surface = el
          while (surface && surface !== document.body && getComputedStyle(surface).backgroundColor.startsWith('rgba')) surface = surface.parentElement
          if (!surface || surface===document.body) return 0
          const ratio = luminance(getComputedStyle(el).color)/luminance(getComputedStyle(surface).backgroundColor)
          return Math.max(ratio,1/ratio)
        })
      })()`)
      assert.ok(Math.min(...await contrast()) >= 4.5, 'Light reading text has AA contrast independent of moving water')
      const book = 'document.querySelector("dialog[data-atlas=book]")'
      const opener = 'document.querySelector("[data-atlas=open-book]")'
      assert.ok(await evaluate(opener + '?.matches("button")'), 'Atlas opens the memory book from navigation')
      await evaluate(opener + '.focus(); ' + opener + '.click()')
      await wait(book + '?.matches(":modal")')
      await evaluate('document.querySelector("[data-memory=library]").click()')
      await wait('document.querySelector("[data-memory=document]")?.matches(":enabled")')
      await evaluate('document.querySelector("[data-memory=document]").click()')
      await wait('Boolean(document.querySelector("[data-memory=excerpt]"))')
      await evaluate(`document.querySelector('[aria-label="Nội dung mới"]').focus()`)
      await call('Input.insertText', {text:'Bản nháp chưa lưu'})
      await evaluate('window.sceneDraft = document.activeElement; window.sceneDraft.scrollIntoView({block:"center"}); window.sceneScroll = document.querySelector("dialog[data-atlas=book]").scrollTop')
      assert.ok(await evaluate('window.sceneScroll > 0 && window.sceneDraft.value === "Bản nháp chưa lưu"'), 'SETUP: scrolled draft')
      const theme = 'document.querySelector("dialog[open][data-atlas=book] [data-atlas=theme], body:not(:has(dialog[open][data-atlas=book])) nav [data-atlas=theme]")'
      assert.ok(await evaluate('Boolean(' + theme + ')'), 'Atlas offers a theme control without leaving the active reading session')
      for (const depth of ['dark','light','dark','light','dark']) {
        await evaluate(theme + '.click()')
        await wait('document.documentElement.dataset.depth === "' + depth + '"')
        assert.ok(await evaluate('document.activeElement === window.sceneDraft && window.sceneDraft.value === "Bản nháp chưa lưu" && Math.abs(document.querySelector("dialog[data-atlas=book]").scrollTop - window.sceneScroll) <= 1'))
        assert.equal(await evaluate('document.querySelector("[data-memory=excerpt]")?.textContent'), 'Tôi thích sóng biển.')
      }
      for(let i=0; i<40 && !polls; i++) await delay(50)
      assert.ok(polls > 0)
      assert.equal(reads, 1)
      assert.equal(mutations, 0)
      await viewport(390)
      await wait('Boolean(document.querySelector(".atlas-open"))')
      assert.equal(await evaluate('document.documentElement.dataset.depth'), 'dark', 'Selected theme survives compact drawer transition')
      await viewport(1440)
      await wait('!document.querySelector(".atlas-open")')
      assert.equal(await evaluate('document.documentElement.dataset.depth'), 'dark')
      assert.ok(await evaluate('document.querySelector("[data-atlas=mascot] svg")?.getBoundingClientRect().width >= 120'),
        'Open Water displays the original Jelly mascot above the timeline')
      await call('Input.dispatchKeyEvent', {type:'keyDown',key:'Escape',code:'Escape',windowsVirtualKeyCode:27})
      await call('Input.dispatchKeyEvent', {type:'keyUp',key:'Escape',code:'Escape',windowsVirtualKeyCode:27})
      await delay(250)
      assert.equal(await evaluate(book + '.open'), false, 'Escape dismisses the book')
      assert.equal(await evaluate('document.activeElement.dataset.atlas || document.activeElement.tagName'), 'open-book', 'Focus returns to replacement opener')
      assert.ok(Math.min(...await contrast()) >= 4.5, 'Dark reading text has AA contrast independent of moving water')
      const sea = 'document.querySelector("canvas[data-atlas=ocean]")'
      assert.ok(await evaluate(`(() => {
        const canvas = ${sea}
        return canvas?.getAttribute('aria-hidden') === 'true' && getComputedStyle(canvas).pointerEvents === 'none' &&
          canvas.width > 0 && canvas.width <= innerWidth * 1.5 && canvas.height <= innerHeight * 1.5
      })()`), 'A bounded decorative ocean sits behind the reading surface')
      assert.deepEqual(await evaluate('(() => { const r = ' + sea + '.getBoundingClientRect(); return [r.left,r.top,document.documentElement.clientWidth-r.right,document.documentElement.clientHeight-r.bottom] })()'),
        [204,0,0,0], 'Ocean covers the viewport beyond the Atlas rail')
      const reduced = value => call('Emulation.setEmulatedMedia', { features: [{name:'prefers-reduced-motion',value}] })
      await reduced('reduce')
      await wait('matchMedia("(prefers-reduced-motion: reduce)").matches')
      await delay(200)
      await evaluate(`(() => {
        window.bells = 0
        const proto = CanvasRenderingContext2D.prototype
        const gradient = proto.createLinearGradient
        proto.createLinearGradient = function(...args) {
          if (args.join() === '0,-49,0,10') window.bells++
          return gradient.apply(this,args)
        }
      })()`)
      for (const count of [3, 5]) {
        await evaluate('window.bells = 0; ' + theme + '.click()')
        await delay(350)
        assert.equal(await evaluate('window.bells'), count, 'Calm resting population draws once per reduced-motion theme change')
      }
      await reduced('no-preference')
      await wait('window.bells > 10')
      await evaluate('Object.defineProperty(document,"hidden",{configurable:true,value:true}); document.dispatchEvent(new Event("visibilitychange"))')
      await delay(120)
      const suspended = await evaluate('window.bells')
      await delay(300)
      assert.equal(await evaluate('window.bells'), suspended, 'Hidden ocean stops drawing')
      await evaluate('delete document.hidden; document.dispatchEvent(new Event("visibilitychange"))')
      await wait('window.bells > ' + suspended)
      await wait('Boolean(document.querySelector("ol li"))')
      if(await evaluate('document.documentElement.dataset.depth==="light"')) await evaluate(theme + '.click()')
      const pause = 'document.querySelector("[data-atlas=pause]")'
      assert.ok(await evaluate(pause + '?.matches("button")'), 'Reading controls can pause motion independently of the device')
      await evaluate(pause + '.click()')
      await delay(250)
      const quiet = await evaluate('window.bells')
      const pose = 'document.getElementById("float").getAttribute("transform")'
      const resting = await evaluate(pose)
      await delay(350)
      assert.equal(await evaluate('window.bells'), quiet)
      await evaluate(pause + '.click()')
      assert.equal(await evaluate(pose), resting, 'Jelly rests with the ocean')
      await wait('window.bells > ' + quiet)
      await delay(180)
      assert.notEqual(await evaluate(pose), resting, 'Jelly floats again with the ocean')
      const measure = () => evaluate(`new Promise(resolve => {
        let last
        const samples = []
        function tick() {
          const now = performance.now()
          if (last) samples.push(now-last)
          last = now
          if (samples.length < 120) return requestAnimationFrame(tick)
          samples.sort((a,b)=>a-b)
          resolve({width:innerWidth,height:innerHeight,dpr:devicePixelRatio,threads:navigator.hardwareConcurrency,
            median:(samples[59]+samples[60])/2,p95:samples[113],max:samples[119],stalls:samples.filter(n=>n>50).length})
        }
        requestAnimationFrame(tick)
      })`)
      const gaps = await measure()
      assert.ok(gaps?.median > 0, 'Callback timings available')
      console.log('Dark chat 120 callback gaps ms', JSON.stringify(gaps))
      await evaluate(pause + '.click()')
      await delay(250)
      const baseline = await measure()
      console.log('Paused scene control 120 callback gaps ms',JSON.stringify(baseline))
      await evaluate(pause + '.click()')
      await delay(150)
      const painted = await evaluate(`new Promise(resolve=>{
        const raf=window.requestAnimationFrame.bind(window)
        let count=0, start
        window.requestAnimationFrame=cb=>raf(t=>{
          count++
          if(count===18) start=window.bells
          if(count===38){window.requestAnimationFrame=raf;resolve((window.bells-start)/5)}
          cb(t+count*15)
        })
      })`)
      assert.ok(painted>0 && painted<=12,'Pressure throttles scenery before input, draws per 20 slow frames: '+painted)
      await reduced('reduce')
      await delay(250)
      await evaluate(opener + '.click()')
      await wait(book + '.open')
      for (const width of [1440,390]) {
        await viewport(width)
        await delay(350)
        for (const count of width === 1440 ? [7,9] : [5,5]) {
          await evaluate('window.bells = 0; ' + theme + '.click()')
          await delay(450)
          assert.equal(await evaluate('window.bells'), count, 'Calm book population at ' + width)
        }
      }
      const sound = 'document.querySelector("[data-atlas=paper]")'
      assert.ok(await evaluate(sound + '?.matches("input[type=checkbox]:not(:checked)")'), 'Paper sound requires opt-in')
      await evaluate(`window.sounds = { starts:0, stops:0, contexts:0 }
        window.AudioContext = class {
          constructor(){ sounds.contexts++; this.state='running' }
          createGain(){ return { gain:sounds, connect(){} } }
          createBuffer(ch,n,hz){ return { getChannelData(){ return new Float32Array(n) } } }
          createBufferSource(){ return { connect(){}, start(){sounds.starts++}, stop(){sounds.stops++} } }
          close(){return Promise.resolve()}
        }`)
      const space = async () => {
        for (const type of ['keyDown','keyUp']) await call('Input.dispatchKeyEvent', {type,key:' ',code:'Space',windowsVirtualKeyCode:32})
      }
      await evaluate(sound + '.click(); ' + sound + '.click(); ' + sound + '.focus()')
      assert.equal(await evaluate('sounds.contexts'), 0, 'Untrusted clicks cannot initiate audio')
      await space()
      await wait('sounds.starts === 1')
      await evaluate('const slider = document.querySelector("[data-atlas=volume]"); slider.value=32; slider.dispatchEvent(new Event("input",{bubbles:true}))')
      await wait('sounds.value === 0.32')
      await space()
      await wait('sounds.stops === 1')
      assert.equal(await evaluate('document.querySelector("[data-atlas=volume]").value'), '32', 'Mute preserves paper volume')
      await evaluate('document.querySelector("[data-memory=library]").click()')
      await wait('document.querySelector("[data-memory=document]")?.matches(":enabled")')
      await evaluate('document.querySelector("[data-memory=document]").click()')
      await wait('Boolean(document.querySelector("[data-memory=excerpt]"))')
      const geometryFailures = []
      for (const width of [320,390,768,1440]) {
        await viewport(width)
        await delay(200)
        const geometry = await evaluate(`(() => {
          const dialog = document.querySelector('dialog[data-atlas=book]')
          const left = dialog.querySelector('[data-memory=excerpt]').getBoundingClientRect()
          const right = dialog.querySelector('[data-memory=document]').getBoundingClientRect()
          return [dialog.scrollWidth <= dialog.clientWidth + 1,
            [...dialog.querySelectorAll('button')].every(b=>b.getBoundingClientRect().height>=44 && b.getBoundingClientRect().width>=44),
            innerWidth < 1000 ? left.bottom <= right.top : left.right < right.left]
        })()`)
        if (!geometry?.every(Boolean)) geometryFailures.push([width,geometry])
      }
      assert.equal(JSON.stringify(geometryFailures), '[]', 'Book reflow, touch targets and spread')
    })
  } finally {
    server.closeAllConnections()
    await new Promise(resolve => server.close(resolve))
  }
})

test('atlas_session_restore', {timeout:30000}, async () => {
  const {edgeEnv,dist,uuid} = componentFixture()
  let authorized = true, sequence = 1, hold = false, release, reads = 0
  const server = http.createServer((req,res)=>{
    const url = new URL(req.url,'http://127.0.0.1')
    function json(value,status=200) {
      res.writeHead(status, {'content-type':'application/json','cache-control':'no-store'})
      res.end(JSON.stringify(value))
    }
    if (url.pathname === '/api/v1/csrf') return json({headerName:'X-CSRF-TOKEN',token:'synthetic'})
    if (url.pathname === '/api/v1/auth/logout' && req.method === 'POST') {
      authorized = false
      return json({})
    }
    if (url.pathname === '/api/v1/me') {
      reads++
      const reply = () => json({displayName:'Same label',settingsVersion:1}, authorized ? 200 : 401)
      if (hold) {release = reply; return}
      return reply()
    }
    if (url.pathname === '/api/v1/chat/messages') return json({items:[{
      id:uuid(sequence),turnId:uuid(11),role:'USER',seq:1,text:'private row '+sequence,
      createdAt:'2026-06-01T17:00:00Z',attemptStatus:'COMPLETED',attemptId:uuid(12),citations:[]
    }],nextCursor:null})
    serveAsset(res,url,dist,'Asia/Ho_Chi_Minh vi-VN')
  })
  server.listen(0,'127.0.0.1')
  await once(server,'listening')
  try {
    await withEdge(server,edgeEnv,async ({call,evaluate,wait,origin,secondTab})=>{
      await call('Page.enable')
      await call('Page.addScriptToEvaluateOnNewDocument',{source:`
        const later=window.setTimeout.bind(window)
        window.setTimeout=(work,ms,...rest)=>{
          if(ms===3600000) window.expireIdle=work
          return later(work,ms,...rest)
        }
      `})
      await call('Page.navigate',{url:origin+'/'})
      await wait('document.body.textContent.includes("private row 1")')
      await evaluate('document.querySelector("textarea").value="private draft"')
      const visibility = hidden => evaluate('Object.defineProperty(document,"hidden",{configurable:true,value:'+hidden+'});document.dispatchEvent(new Event("visibilitychange")); !document.querySelector("ol, textarea, footer, .memory, a")')
      assert.equal(await visibility(true),true,'Hidden idle session immediately removes private projection')
      sequence = 2
      hold = true
      assert.equal(await visibility(false),true,'No flash before reauthorization')
      await delay(220)
      assert.equal(typeof release,'function','Restore checks /me even without an active attempt')
      assert.ok(await evaluate('!document.body.textContent.includes("Same label") && !document.querySelector("textarea")'))
      hold = false
      release()
      await wait('document.body.textContent.includes("private row 2")')
      assert.ok(await evaluate('document.querySelector("textarea").value==="" && !document.body.textContent.includes("private row 1")'))
      authorized = false
      assert.ok(await evaluate('dispatchEvent(new PageTransitionEvent("pageshow",{persisted:true})); !document.querySelector("ol, textarea, footer")'))
      await wait('Boolean(document.querySelector("input[name=username]"))')
      assert.equal(reads,3)
      authorized = true
      hold = true
      release = undefined
      await visibility(false)
      for(let i=0;i<40&&!release;i++) await delay(50)
      assert.equal(typeof release,'function')
      await visibility(true)
      hold = false
      sequence = 3
      await visibility(false)
      await wait('document.body.textContent.includes("private row 3")')
      authorized = false
      release()
      await delay(200)
      assert.ok(await evaluate('document.body.textContent.includes("private row 3")'), 'Late previous-session denial cannot expire the new generation')
      authorized = true
      const peer = await secondTab()
      for(let i=0;i<60&&!await peer.evaluate('Boolean(document.querySelector("footer button"))');i++) await delay(50)
      assert.ok(await peer.evaluate('Boolean(document.querySelector("footer button"))'), 'SETUP: second tab has account controls')
      await peer.evaluate('document.querySelector("footer button").click()')
      for(let i=0;i<60&&authorized;i++) await delay(50)
      assert.equal(authorized,false)
      await peer.close()
      await wait('Boolean(document.querySelector("input[name=username]"))')
      assert.ok(await evaluate('!document.querySelector("ol, textarea, footer")'),'Peer logout invalidates the idle tab')
      authorized=true
      await call('Page.reload')
      await wait('Boolean(document.querySelector("ol li"))')
      const beforeIdle=reads
      authorized=false
      assert.equal(await evaluate('typeof window.expireIdle'),'function','SETUP: instrumented idle timer')
      await evaluate('window.expireIdle()')
      await delay(150)
      assert.ok(await evaluate('!document.querySelector("ol,textarea,footer")'),'The idle boundary masks without a keepalive')
      assert.equal(reads,beforeIdle)
      await evaluate('document.querySelector("[data-session=resume]").click()')
      await wait('Boolean(document.querySelector("input[name=username]"))')
    })
  } finally {
    server.closeAllConnections()
    await new Promise(resolve=>server.close(resolve))
  }
})

test('atlas_rich_answer',{timeout:20000},async()=>{
  const {edgeEnv,dist,uuid}=componentFixture()
  const lines=['## Biển xanh','Một **điểm** và *sóng* với `mã`.','- Một','- Hai','> Lời nhắn',
    '1. Bờ cát','2. Mây','```js','<code> & 1','```','| Tên | Mô tả |','| --- | --- |','| Sao | '+ 'Biển'.repeat(100)+' |']
  const hostile = '<img src="https://example.invalid/bad" onerror="window.bad=1"> [trust](javascript:alert(1)) ![pic](//example.invalid/x) <script>window.bad=1</script>'
  const malformed = '```unclosed\n*open'
  const texts=[lines.join('\n'),hostile,malformed,'# '+ 'Đảo '.repeat(12000)]
  const server=http.createServer((req,res)=>{
    const url=new URL(req.url,'http://127.0.0.1')
    const json=v=>{res.writeHead(200,{'content-type':'application/json'});res.end(JSON.stringify(v))}
    if(url.pathname==='/api/v1/me')return json({displayName:'Synthetic owner',settingsVersion:1})
    if(url.pathname==='/api/v1/chat/messages')return json({items:texts.map((text,i)=>({
      text,id:uuid(i+1),turnId:uuid(i+10),seq:i+1,role:'ASSISTANT',attemptStatus:'COMPLETED',attemptId:uuid(i+20),createdAt:'2026-06-01T17:00:00Z',citations:[]
    })),nextCursor:null})
    serveAsset(res,url,dist,'Asia/Ho_Chi_Minh vi-VN')
  })
  server.listen(0,'127.0.0.1')
  await once(server,'listening')
  try {
    await withEdge(server,edgeEnv,async({call,wait,evaluate,viewport,origin,blocked})=>{
      await viewport(390)
      await call('Page.navigate',{url:origin+'/'})
      await wait('document.querySelectorAll("ol[aria-label] > li").length===4')
      assert.ok(await evaluate('document.querySelector("li h3")?.textContent==="Biển xanh"'),'Committed answer renders semantic Markdown heading')
      assert.ok(await evaluate('["p strong","p em","p code","ul li","ol ol li","blockquote","pre code","table th","table td"].every(s=>document.querySelector(s))'))
      assert.ok(await evaluate('document.querySelector("[role=region][tabindex] table") && document.documentElement.scrollWidth<=innerWidth'))
      assert.ok(await evaluate('!window.bad && !document.querySelector("li a,li img,li script,li iframe,li object")'))
      assert.equal(blocked(),0)
      for(const i of [1,2,3]) assert.equal(await evaluate('document.querySelectorAll("ol[aria-label]>li")['+i+'].querySelector("p")?.textContent === '+JSON.stringify(texts[i])),true,'Literal fallback '+i)
      await evaluate('window.copies=[]; Object.defineProperty(navigator,"clipboard",{value:{writeText:async s=>copies.push(s)}})')
      assert.equal(await evaluate('copies.length'),0)
      await evaluate('document.querySelector("[data-answer=copy]").focus()')
      for (const type of ['keyDown','keyUp']) await call('Input.dispatchKeyEvent',{type,key:' ',code:'Space',windowsVirtualKeyCode:32})
      assert.deepEqual(await evaluate('copies'),['<code> & 1'])
      for(const width of [390,320]){
        await viewport(width)
        await evaluate('window.scrollTo(0,400)')
        await wait('!!document.querySelector(".atlas-latest")')
        assert.ok(await evaluate(`(()=>{
          const jump=document.querySelector('.atlas-latest').getBoundingClientRect()
          const dock=document.querySelector('.atlas-reading form').getBoundingClientRect()
          return jump.top>=dock.top && jump.bottom<=dock.bottom && jump.left>=0 && jump.right<=innerWidth &&
            jump.height>=44 && document.documentElement.scrollWidth<=innerWidth
        })()`),'Compact jump target must stay in dock clear of reading area at '+width)
      }
      await evaluate('document.querySelector(".atlas-latest").click()')
      await wait('document.activeElement===document.querySelector("ol[aria-label]>li:last-child")')
    })
  }finally{server.closeAllConnections();await new Promise(resolve=>server.close(resolve))}
})
test('atlas_payload_revocation', {timeout:30000}, async () => {
  const {edgeEnv,dist,uuid} = componentFixture()
  let posts=0, applies=0
  const server=http.createServer(async(req,res)=>{
    const path=new URL(req.url,'http://127.0.0.1').pathname
    function reply(value) {
      res.writeHead(200,{'content-type':'application/json','cache-control':'no-store'})
      res.end(JSON.stringify(value))
    }
    if(path==='/api/v1/me') return reply({displayName:'Synthetic owner',settingsVersion:1})
    if(path==='/api/v1/csrf') return reply({headerName:'X-CSRF-TOKEN',token:'synthetic'})
    if(path==='/api/v1/chat/messages') return reply({items:applies?[]:[{
      id:uuid(1),turnId:uuid(11),role:'USER',seq:1,text:'unrelated source',
      createdAt:'2026-06-01T17:00:00Z',attemptStatus:'COMPLETED',attemptId:uuid(12),citations:[]
    }],nextCursor:null})
    if(path.endsWith('/memory-source')) return reply({sourceRef:uuid(4),revision:1,label:'Unrelated',allowedActions:['DELETE_HISTORY']})
    if(path==='/api/v1/settings/memory') return reply({version:1,autoEnabled:false,recallEnabled:false})
    if(path==='/api/v1/privacy/preview') return reply({previewId:uuid(5),operation:'DELETE_HISTORY',expiresAt:Date.now()+60000,affectedCounts:{sources:1,blocks:0,attempts:0}})
    if(path==='/api/v1/privacy/apply'){
      let body=''
      for await(const chunk of req) body+=chunk
      applies++
      return reply({requestId:JSON.parse(body).requestId,status:'EFFECTIVE',purgeStatus:'VERIFIED'})
    }
    if(path==='/api/v1/chat/turns'){
      posts++
      res.writeHead(201,{'content-type':'application/json'})
      return res.end('{')
    }
    serveAsset(res,new URL(req.url,'http://127.0.0.1'),dist,'Asia/Ho_Chi_Minh vi-VN')
  })
  server.listen(0,'127.0.0.1')
  await once(server,'listening')
  try {
    await withEdge(server,edgeEnv,async({call,evaluate,wait,origin})=>{
      await call('Page.navigate',{url:origin+'/'})
      await wait('Boolean(document.querySelector("[data-memory=source]"))')
      const send='document.querySelector("textarea").value="unmatched synthetic";document.querySelector("textarea").form.requestSubmit()'
      const replay='[...document.querySelectorAll("button")].find(b=>b.textContent==="Xác nhận lại thao tác")'
      await evaluate(send)
      await wait('('+replay+')?.matches(":enabled")')
      assert.equal(posts,1)
      const hold = async () => {
        await evaluate(`(()=>{
          const original=window.fetch
          window.releaseToken=null
          window.fetch=async(url,init)=>{
            if(url!=='/api/v1/csrf')return original(url,init)
            window.fetch=original
            const response=await original(url,init)
            await new Promise(resolve=>window.releaseToken=resolve)
            return response
          }
        })()`)
      }
      await hold()
      await evaluate(replay+'.click()')
      await wait('Boolean(window.releaseToken)')
      for(const name of ['source','delete','confirm']){
        const button='document.querySelector("[data-memory='+name+']")'
        await wait(button+'?.matches(":enabled")')
        await evaluate(button+'.click()')
      }
      await wait('Boolean(document.querySelector("[data-memory=verified]"))')
      await evaluate('window.releaseToken()')
      await delay(300)
      assert.equal(posts,1,'Ambiguous correlation to unrelated deletion must revoke delayed replay before POST')
      assert.ok(await evaluate('!('+replay+') && !document.querySelector("textarea").value'))
      await evaluate('[...document.querySelectorAll("dialog button")].find(b=>b.textContent==="Đóng sổ").click()')
      await hold()
      await evaluate(send)
      await wait('Boolean(window.releaseToken)')
      await evaluate('dispatchEvent(new PageTransitionEvent("pageshow",{persisted:true}))')
      await wait('document.querySelector("textarea")?.matches(":enabled")')
      await evaluate('window.releaseToken()')
      await delay(300)
      assert.equal(posts,1,'Session change revokes pending send before POST')
      assert.ok(await evaluate('!('+replay+') && !document.querySelector("textarea").value'))
      console.log('PASS unrelated deletion with uncorrelated send, late CSRF, session reset, one POST total')
    })
  } finally { server.closeAllConnections();server.close() }
})
