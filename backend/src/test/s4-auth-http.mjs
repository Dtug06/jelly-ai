import { execFileSync, spawn } from 'node:child_process'
import { once } from 'node:events'
import { randomUUID } from 'node:crypto'
import { mkdtempSync, cpSync, readFileSync, writeFileSync } from 'node:fs'
import { takeEdgeEnvironment, withEdge } from './s4-edge.mjs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { setTimeout as delay } from 'node:timers/promises'
import { applicationEnvironment } from './s1-03-fixture-safety.mjs'

let stage = 'fixture'
let child
function check(ok) { if (!ok) throw Error(stage) }
try {
  const id = process.argv[2]
  const ownerPreview = process.argv[3] === '--owner-preview'
  check(/^[a-f0-9]{64}$/.test(id))
  execFileSync('node', ['src/test/s1-03-fixture-check.mjs'], { stdio: 'ignore' })
  const env = process.env
  const edgeEnv = takeEdgeEnvironment()
  const inspect = JSON.parse(execFileSync('docker', ['inspect', id]))[0]
  check(inspect.Config.Labels['com.jellyai.fixture-id'] === env.JELLY_TEST_FIXTURE_ID)
  const database = env.JELLY_TEST_DB_URL.split('/').at(-1)
  const dir = mkdtempSync(join(tmpdir(), 's4-http-'))
  const password = randomUUID()
  const config = { ...applicationEnvironment(env), DB_URL: env.JELLY_TEST_DB_URL,
    DB_USER: env.JELLY_TEST_DB_USER, DB_PASSWORD: env.JELLY_TEST_DB_PASSWORD,
    SERVER_ADDRESS: '127.0.0.1', SERVER_PORT: '0', SPRING_PROFILES_ACTIVE: 'local,synthetic-memory',
    JELLY_S3_OFFLINE: 'true', JELLY_MOCK_SCENARIO: 'success', JELLY_MOCK_DELAY_MS: '550',
    JELLY_MEMORY_MOCK_SCENARIO: 'success', JELLY_PRIVACY_JOURNAL: join(dir,'journal'),
    JELLY_PRIVACY_WATERMARK: join(dir,'head'), JELLY_OWNER_USERNAME: 'synthetic-owner',
    JELLY_OWNER_DISPLAY_NAME: 'Synthetic owner', JELLY_OWNER_PASSWORD: password }
  let port
  function launch(...args) {
    child = spawn(join(env.JAVA_HOME,'bin/java.exe'), ['-jar','target/jelly-ai-backend-0.0.1-SNAPSHOT.jar', ...args],
      { env: config, windowsHide: true, stdio: ['ignore','pipe','ignore'] })
    child.stdout.on('data', data => {
      const match = /Tomcat started on port (\d+)/.exec(data.toString())
      if (match && !args.length) port = Number(match[1])
    })
  }
  stage = 'provision'
  launch('provision-owner')
  check((await once(child,'exit'))[0] === 0)
  stage = 'profile'
  const sql = "SELECT timezone || '/' || locale FROM settings JOIN account ON account.id=settings.owner WHERE username='synthetic-owner'"
  check(execFileSync('docker',['exec',id,'psql','-XAt','-U','postgres','-d',database,'-c',sql]).toString().trim() === 'Asia/Ho_Chi_Minh/vi-VN')
  console.log('PASS dedicated synthetic profile Asia/Ho_Chi_Minh vi-VN')
  async function startServer() {
    port = undefined
    launch()
    for (let i=0; !port && child.exitCode === null && i<400; i++) await delay(100)
    check(port > 0 && port <= 65535 && child.exitCode === null)
  }
  stage = 'server startup'
  await startServer()
  let cookie = '', token = ''
  async function request(route, status, method='GET', body) {
    stage = route + ' expected ' + status
    const response = await fetch('http://127.0.0.1:' + port + '/api/v1/' + route, {
      method, redirect: 'error', signal: AbortSignal.timeout(5000),
      headers: { Cookie: cookie, 'X-CSRF-TOKEN': token, 'Content-Type':'application/json' },
      body: body && JSON.stringify(body) })
    if(response.status!==status)stage+=' actual '+response.status
    check(response.status === status)
    return response
  }
  const first = await request('csrf',200)
  const previous = first.headers.get('set-cookie').split(';')[0]
  cookie = previous
  token = (await first.json()).token
  const login = await request('auth/login',204,'POST',{username:'synthetic-owner',password})
  const rotated = login.headers.get('set-cookie')
  check(/HttpOnly/i.test(rotated) && /SameSite=Lax/i.test(rotated) && rotated.split(';')[0] !== previous)
  await request('me',401)
  if(!ownerPreview){
    await request('settings',401)
    await request('chat/attempts/'+randomUUID()+'/events',401)
    await request('settings',401,'PATCH',{})
  }
  cookie = rotated.split(';')[0]
  await request('auth/logout',403,'POST')
  if(!ownerPreview)await request('settings',403,'PATCH',{})
  token = (await (await request('csrf',200)).json()).token
  check((await (await request('me',200)).json()).displayName === 'Synthetic owner')
  const history = await request('chat/messages?limit=20',200)
  check(/no-store/.test(history.headers.get('cache-control')) && (await history.json()).items.length === 0)
  async function atlas_settings_conflict(){
    const profile=async()=>{const r=await request('settings',200);check(/no-store/.test(r.headers.get('cache-control')));return r.json()}
    const initial=await profile()
    check(initial.timezone==='Asia/Ho_Chi_Minh' && initial.locale==='vi-VN' && initial.defaultArea===null &&
      !initial.autoMemoryEnabled && !initial.recallEnabled)
    const patch=(obj,status=200)=>request('settings',status,'PATCH',obj).then(r=>r.json())
    const edit=(expectedVersion,fields)=>({requestId:randomUUID(),expectedVersion,...fields})
    const stale=edit(initial.version,{timezone:'America/New_York'})
    await request('settings/memory',200,'PATCH',edit(initial.version,{autoEnabled:false,recallEnabled:true}))
    check((await patch(stale,409)).code==='VERSION_CONFLICT')
    const fresh=await profile()
    check(fresh.version===initial.version+1 && fresh.timezone===initial.timezone && fresh.recallEnabled)
    console.log('PASS atlas_settings_conflict shared version prevents stale profile overwrite')
    const journal=()=>readFileSync(config.JELLY_PRIVACY_JOURNAL,'utf8')
    const before=journal()
    check((await patch(edit(fresh.version,{recallEnabled:false,locale:'en-US'}),422)).code==='MIXED_RESTRICTIVE_PATCH')
    for(const fields of [{timezone:'Invalid/Zone'},{locale:'en-GB'},{defaultArea:'Unknown'}])
      check((await patch(edit(fresh.version,fields),422)).code==='INVALID_INPUT')
    for(const fields of [{autoMemoryEnabled:'true'},{timezone:null},{owner:randomUUID()},{}])
      await patch(edit(fresh.version,fields),400)
    const noop=await patch(edit(fresh.version,{locale:'vi-VN'}))
    check(!noop.changed && noop.version===fresh.version)
    const ordinary=edit(fresh.version,{timezone:'America/New_York',locale:'en-US',defaultArea:'Hanoi'})
    const ok=await patch(ordinary)
    check(ok.changed && ok.version===fresh.version+1 && Object.keys(ok).sort().join()==='changed,requestId,version')
    check(journal()===before)
    const swap=edit(ok.version,{defaultArea:'Da Nang'})
    const replaced=await patch(swap)
    check((await profile()).defaultArea==='Da Nang' && (await patch(swap)).version===replaced.version)
    check((await patch(ordinary)).version===ok.version)
    check((await patch({...ordinary,locale:'vi-VN'},409)).code==='IDEMPOTENCY_CONFLICT')
    const removed=await patch(edit(replaced.version,{defaultArea:null,recallEnabled:false}))
    check(removed.version===replaced.version+1 && !/Hanoi|Da Nang/.test(journal()) && journal()!==before)
    await patch(edit(removed.version,{timezone:initial.timezone,locale:initial.locale}))
    const end=await profile()
    check(end.defaultArea===null && !end.recallEnabled && end.version===removed.version+1)
    console.log('PASS profile validation, mixed rejection, no-op, replay, replacement and combined clear')
  }
  if(!ownerPreview)await atlas_settings_conflict()
  await request('auth/logout',204,'POST')
  await request('me',401)
  console.log('PASS session rotation, old session denial, CSRF rejection, owner, no-store history and logout')
  stage = 'preview'
  const { preview } = await import('../../../frontend/node_modules/vite/dist/node/index.js')
  const dist = join(dir, 'dist')
  cpSync('../frontend/dist', dist, { recursive: true })
  const index = join(dist, 'index.html')
  writeFileSync(index, readFileSync(index,'utf8').replace('</head>', '<meta name="jelly-u3-profile" content="Asia/Ho_Chi_Minh vi-VN"><meta name="jelly-s4-account" content="server"></head>'))
  let apiCount = 0, detailReads = 0, leaked = false
  function startPreview() {
    const base = 'http://127.0.0.1:' + port
    return preview({ root: dir, configFile: false, envDir: false, preview: {
      host: '127.0.0.1', port: 18123, strictPort: true, proxy: { '/api': {
        target: base,
        configure(proxy) {
          proxy.on('proxyReq', (_, request) => {
            const url = new URL(request.url, base)
            apiCount++
            if (/^\/api\/v1\/memories\/[^/]+$/.test(url.pathname) && request.method === 'GET') detailReads++
            if (url.searchParams.has('query') || url.searchParams.has('q') || url.href.includes('synthetic-sentinel')) leaked = true
          })
        },
      }, '/actuator': base },
    } })
  }
  let ui = await startPreview()
  try {
    stage = 'browser sign-in'
    let attempt
    if (ownerPreview) {
      stage = 'manual synthetic preview after independent clearance'
      await withEdge(ui.httpServer,edgeEnv,async ({call,wait,evaluate,origin,handoff})=>{
        await call('Page.navigate',{url:origin+'/'})
        await wait('Boolean(document.querySelector("input[name=username]"))')
        await evaluate(`document.querySelector("input[name=username]").value="synthetic-owner";
          document.querySelector("input[name=password]").value=${JSON.stringify(password)};
          document.querySelector("input[name=username]").form.requestSubmit()`)
        await wait('Boolean(document.querySelector("textarea:enabled"))')
        await handoff()
      }, true)
    } else {
    await withEdge(ui.httpServer, edgeEnv, async ({ call, evaluate, wait, viewport, origin }) => {
      await viewport(1440)
      await call('Page.navigate', { url: origin + '/' })
      await wait('Boolean(document.querySelector("input[name=username]"))')
      const signIn = () => evaluate(`document.querySelector("input[name=username]").value="synthetic-owner";
        document.querySelector("input[name=password]").value=${JSON.stringify(password)};
        document.querySelector("input[name=username]").form.requestSubmit()`)
      await signIn()
      await wait('Boolean(document.querySelector("textarea:not(:disabled)"))')
      stage = 'empty desktop account'
      await wait('document.body.textContent.includes("Chưa có tin nhắn.")')
      const accountVisible = `document.querySelector('nav footer p')?.textContent === 'Synthetic owner' &&
        document.querySelector('nav footer button')?.textContent === 'Đăng xuất' &&
        document.querySelector('nav footer button').getBoundingClientRect().height >= 44`
      check(await evaluate(accountVisible))
      stage='authenticated profile editor'
      for(const zone of ['UTC','Asia/Ho_Chi_Minh']){
        await evaluate('document.querySelector("[data-profile=open]").click()')
        await wait('Boolean(document.querySelector("[data-profile=dialog][open] [name=timezone]"))')
        await evaluate('document.querySelector("[name=timezone]").value='+JSON.stringify(zone)+';document.querySelector("[data-profile=save]").click()')
        await wait('!document.querySelector("[data-profile=dialog][open]") && document.querySelector("nav small").textContent.includes('+JSON.stringify(zone)+')')
        check(execFileSync('docker',['exec',id,'psql','-XAt','-U','postgres','-d',database,'-c',sql]).toString().trim()===zone+'/vi-VN')
      }
      console.log('PASS Edge profile editor authorized GET/PATCH, SQL timezone roundtrip, anonymous and CSRF denial')
      check(await evaluate('document.querySelectorAll("nav button[data-day]").length === 0'))
      const memory = key => 'document.querySelector("[data-memory=' + key + ']")'
      async function clickMemory(key) {
        await wait(memory(key) + '?.matches(":enabled")')
        await evaluate(memory(key) + '.click()')
      }
      stage = 'lost acknowledgement after real acceptance'
      const dropFirst = () => evaluate(`(() => {
        const transport = window.fetch.bind(window)
        window.turnStatuses = []
        window.fetch = async (url, init) => {
          if (window.deletedHits != null && (url + JSON.stringify(init?.body)).includes("I prefer diagrams before code.")) window.deletedHits++
          const response = await transport(url, init)
          if (url === '/api/v1/chat/turns' && init?.method === 'POST') {
            window.turnStatuses.push(response.status)
            if (window.turnStatuses.length === 1) throw new TypeError('Synthetic lost response')
          }
          return response
        }
      })()`)
      await dropFirst()
      await evaluate('document.querySelector("textarea").value="Synthetic bulletin"; document.querySelector("textarea").form.requestSubmit()')
      await wait('document.querySelectorAll("ol li").length === 2')
      check(await evaluate('window.turnStatuses.join() === "201"'))
      check(await evaluate(`(() => {
        const link = document.querySelector('ol li:last-child a')
        return link?.href === 'https://news.example.test/' && link.relList.contains('noreferrer') &&
          link.relList.contains('noopener') && link.textContent.includes('Bulletin')
      })()`))
      stage = 'explicit replay after completion'
      const replay = '[...document.querySelectorAll("button")].find(b => b.textContent === "Xác nhận lại thao tác")'
      stage = 'unconfirmed send across settings and privacy projection resets'
      await evaluate('document.querySelector("[data-memory=source]").click()')
      for (const value of ['true','false']) {
        await clickMemory('recall')
        await wait('document.querySelector("[data-memory=recall]:enabled")?.getAttribute("aria-pressed")==="' + value + '"')
      }
      await wait('document.querySelectorAll("ol li").length === 2')
      await evaluate('[...document.querySelectorAll("dialog button")].find(b=>b.textContent==="Đóng sổ").click()')
      check(await evaluate('window.turnStatuses.join()==="201" && document.querySelector("textarea").value==="" && ('+replay+')?.matches(":enabled")'))
      console.log('PASS settings changes keep explicit confirmation without auto-send or draft projection')
      await evaluate(replay + '.click()')
      await wait('!(' + replay + ') && window.turnStatuses.join() === "201,200"')
      const messages = await evaluate('[...document.querySelectorAll("ol li p")].map(p=>p.textContent)')
      check(messages[0] === 'Synthetic bulletin' && messages[1] === 'The exhibit opens at 09:00.')
      stage = 'authenticated reload'
      await call('Page.navigate', { url: 'about:blank' })
      await wait('location.href === "about:blank"')
      await call('Page.navigate', { url: origin + '/' })
      await wait('document.querySelectorAll("ol li").length === 2')
      check(await evaluate('document.querySelector("nav")?.textContent.includes("Asia/Ho_Chi_Minh")'))
      check(await evaluate('document.querySelector("ol li:last-child p").textContent') === messages[1])
      attempt = await evaluate(`fetch('/api/v1/chat/messages?limit=20').then(r=>r.json()).then(page=>page.items[0].attemptId)`)
      check(/^[a-f0-9-]{36}$/.test(attempt))
      stage = 'restart isolated backend after committed replay'
      await ui.close()
      const stopped = once(child, 'exit')
      child.kill()
      await stopped
      await startServer()
      ui = await startPreview()
      stage = 'expired session after restart'
      await call('Page.reload')
      await wait('Boolean(document.querySelector("input[name=username]"))')
      check(await evaluate('!document.querySelector("ol,textarea,nav") && !document.body.textContent.includes("Synthetic bulletin")'))
      stage = 'reauthenticated committed source after restart'
      await signIn()
      await wait('document.querySelectorAll("ol li").length === 2')
      check(await evaluate('document.querySelector("ol li:last-child p").textContent') === messages[1])
      check(await evaluate('!document.querySelector("ol li:last-child a")'))
      console.log('PASS backend restart, expired session, sign-in, persisted reply, stale source withheld after policy epoch change')
      stage = 'single attempt and settled usage after replay and reload'
      const settlement = execFileSync('docker', ['exec', id, 'psql', '-XAt', '-U', 'postgres', '-d', database, '-c', `
        SELECT a.id FROM attempt a JOIN usage_day u ON u.owner=a.owner AND u.day_utc=a.reservation_day
        JOIN offline_chat_hold h ON h.reservation_id=a.reservation_id AND h.attempt_id=a.id AND h.owner=a.owner
        JOIN offline_call first_call ON first_call.reservation_id=h.reservation_id AND first_call.ordinal=1
        WHERE (SELECT count(*) FROM attempt)=1 AND (SELECT count(*) FROM turn)=1
          AND (SELECT count(*) FROM evidence e JOIN message m ON m.id=e.message_id AND m.owner=e.owner WHERE m.role='USER')=1
          AND (SELECT count(*) FROM message)=2 AND a.status='COMPLETED'
          AND a.reservation_state='SETTLED_KNOWN' AND a.charged_units > 0
          AND (SELECT count(*) FROM offline_chat_hold)=1 AND (SELECT count(*) FROM offline_call)=2
          AND u.used_units=h.settled_units AND u.reserved_units=0
          AND h.settled_units=(SELECT sum(input_bytes+output_bytes) FROM offline_call
            WHERE reservation_id=h.reservation_id AND proof_id IS NOT NULL AND NOT review_required
            HAVING count(DISTINCT proof_id)=2 AND min(ordinal)=1 AND max(ordinal)=2)
          AND a.usage_input=first_call.input_bytes AND a.usage_output=first_call.output_bytes
          AND a.charged_units=a.usage_input+a.usage_output
      `], { stdio: ['ignore','pipe','ignore'] }).toString().trim()
      check(settlement === attempt)
      console.log('PASS dropped 201, deliberate 200 replay, one persisted turn and attempt, two messages, one known usage settlement')
      stage = 'synthetic preference source'
      await dropFirst()
      await evaluate('document.querySelector("textarea").value="I prefer diagrams before code."; document.querySelector("textarea").form.requestSubmit()')
      await wait('document.querySelectorAll("[data-memory=source]").length === 2 && !document.querySelector(".atlas-reading > [role=status]") && document.querySelector("textarea").disabled && window.turnStatuses.join()==="201"')
      await evaluate('document.querySelectorAll("[data-memory=source]")[1].click()')
      stage = 'available actions on selected second USER'
      await wait('Boolean(' + memory('remember') + ')')
      stage = 'recall off before saving'
      await wait('document.querySelector("[data-memory=recall]")?.matches(":enabled")')
      check(await evaluate(memory('recall') + '.getAttribute("aria-pressed")==="false"'))
      stage = 'explicit remember pending then saved'
      await clickMemory('remember')
      await wait('Boolean(' + memory('pending') + ')')
      stage = 'scheduled memory settlement'
      // The synthetic worker ticks every 30 seconds. Do not replace it with a test-side write.
      for (let tick = 0; tick < 120 && await evaluate('Boolean(' + memory('pending') + ')'); tick++) await delay(500)
      check(await evaluate('Boolean(' + memory('saved') + ')'))
      await wait('!document.querySelector(".memory fieldset").disabled')
      stage = 'no automatic document reads after save'
      check(detailReads === 0)
      await clickMemory('library')
      await wait(memory('document') + '?.matches(":enabled")')
      stage = 'local search proxy sentinel'
      const requestsBeforeSearch = apiCount
      await evaluate(`document.querySelector('[aria-label="Tìm bộ nhớ"]').focus()`)
      await call('Input.insertText', { text: 'synthetic-sentinel-038' })
      await evaluate('document.querySelector(".memory [role=search]").requestSubmit()')
      await wait('!document.querySelector("[data-memory=document]")')
      await delay(200)
      check(apiCount === requestsBeforeSearch && !leaked && detailReads === 0)
      await clickMemory('library')
      await clickMemory('document')
      stage = 'saved preference without recall'
      await wait('Boolean(' + memory('allow') + ')')
      check(await evaluate(memory('recall') + '.getAttribute("aria-pressed")==="false"'))
      check(await evaluate('document.querySelector(".memory article p").textContent==="The user reports preferring diagrams before code."'))
      console.log('PASS pending to saved, no implicit detail reads, local search silent at proxy, saved preference with recall off')
      stage = 'synthetic Atlas comparison captures'
      await clickMemory('read')
      await wait('Boolean(document.querySelector("[data-leaf=current]"))')

      await evaluate('[...document.querySelectorAll("dialog button")].find(b=>b.textContent==="Đóng sổ").click()')
      await evaluate('document.querySelector("[data-atlas=open-book]").click()')
      await wait('document.querySelector("[data-leaf=current]")?.checkVisibility()')
      await evaluate('document.querySelector("[data-leaf=index]").click()')
      console.log('PASS authenticated reading return')
      stage = 'real source-backed overview'
      check(await evaluate(memory('excerpt') + '?.textContent === document.querySelector(".memory article p").textContent'))
      await clickMemory('excerpt')
      await wait('document.activeElement?.matches("[data-memory=trace]")')
      check(await evaluate('document.activeElement.textContent.includes("User message")'))
      await clickMemory('back')
      await wait('document.activeElement === ' + memory('excerpt'))
      console.log('PASS verbatim recall-off excerpt, fresh trace and focus return')
      for (const [action, expected] of [['allow', 'withdraw'], ['withdraw', 'allow']]) {
        stage = 'explicit ' + action + ' preview and application'
        await clickMemory(action)

        await clickMemory('confirm')
        await wait('Boolean(' + memory('effective') + ')')
        check(await evaluate('!document.querySelector(".memory mark, [data-memory=trace], [data-memory=document]")'))
        stage = 'fresh authorization after ' + action
        await clickMemory('library')
        await clickMemory('document')
        await wait('Boolean(' + memory(expected) + ')')
        check(await evaluate(memory('recall') + '.getAttribute("aria-pressed")==="false"'))
        console.log('PASS explicit ' + action + ', effective receipt, fresh block authorization with global recall still off')
      }
      stage = 'remove selected memory after fresh preview'
      await evaluate(`document.querySelector('[aria-label="Tìm bộ nhớ"]').focus()`)
      await call('Input.insertText', { text: 'diagrams' })
      await evaluate('document.querySelector(".memory [role=search]").requestSubmit()')
      await wait('Boolean(document.querySelector(".memory mark"))')
      await clickMemory('remove')

        await clickMemory('confirm')
      await wait('Boolean(' + memory('effective') + ')')
      check(await evaluate('!document.querySelector(".memory mark, [data-memory=excerpt], [data-memory=document], [data-memory=trace], [data-memory=back]")'))
      await clickMemory('library')
      await wait('document.querySelector(".memory [role=search] input")?.matches(":enabled")')
      check(await evaluate('!document.querySelector("[data-memory=document]") && document.querySelector("ol").textContent.includes("I prefer diagrams before code.")'))
      check(!leaked)
      console.log('PASS confirmed remove clears selected result and fresh listing, keeps source history')
      const preference = `[...document.querySelectorAll('ol li')].find(row =>
        row.querySelector('p')?.textContent === 'I prefer diagrams before code.')`
      const targetId = await evaluate(preference + '.id.slice("message-".length)')
      check(/^[0-9a-f-]{36}$/.test(targetId))
      for (const operation of ['forget', 'delete']) {
        stage = operation + ' current synthetic preference'
        await evaluate('[...document.querySelectorAll("dialog[open] button")].find(b => b.textContent === "Đóng sổ").click()')
        await wait('!document.querySelector("dialog[open]")')
        await evaluate(preference + '.querySelector("[data-memory=source]").click()')
        await clickMemory(operation)
        await wait('Boolean(' + memory('confirm') + ')')
        check(await evaluate('Boolean(' + preference + ')'))
        if (operation === 'delete') await evaluate('window.deletedHits=0')
        await clickMemory('confirm')
        await wait('Boolean(' + memory('effective') + ') && !document.querySelector(".memory fieldset").disabled')
        if (operation === 'forget') {
          check(await evaluate('Boolean(' + preference + ') && !document.querySelector("[data-memory=verified]")'))
          console.log('PASS Forget effective with source retained and no purge claim')
        }
      }
      stage = 'verify synthetic history purge'
      await wait('Boolean(' + memory('verified') + ')')
      check(await evaluate('!(' + preference + ')'))
      const purged = execFileSync('docker', ['exec', id, 'psql', '-XAt', '-U', 'postgres', '-d', database, '-c', `
        SELECT m.id FROM evidence e JOIN message m ON m.owner=e.owner AND m.id=e.message_id
        JOIN account a ON a.id=e.owner WHERE a.username='synthetic-owner'
          AND e.state='PURGED' AND NOT e.metadata_visible AND e.text IS NULL AND m.content=''
          AND EXISTS (SELECT 1 FROM privacy_receipt r WHERE r.owner=e.owner
            AND r.status='EFFECTIVE' AND r.purge='VERIFIED')
      `], { stdio: ['ignore','pipe','ignore'] }).toString().trim()
      check(purged === targetId)
      stage = 'purged operation cannot resurrect content'
      await evaluate('[...document.querySelectorAll("dialog button")].find(b=>b.textContent==="Đóng sổ").click()')
      await evaluate(replay + '?.click()')
      await wait('!('+replay+') && !document.querySelector("textarea").disabled')
      console.log('Post-purge requests containing deleted sentinel:', await evaluate('window.deletedHits'))
      check(await evaluate('window.deletedHits===0 && window.turnStatuses.join()==="201" && !('+preference+') && document.querySelector("textarea").value===""'))
      const counts = execFileSync('docker',['exec',id,'psql','-XAt','-U','postgres','-d',database,'-c',`
        SELECT (SELECT count(*) FROM turn),(SELECT count(*) FROM attempt),
          (SELECT count(*) FROM evidence WHERE message_id IS NOT NULL),
          (SELECT count(*) FROM attempt a JOIN offline_chat_hold h ON h.attempt_id=a.id AND h.owner=a.owner AND h.reservation_id=a.reservation_id
           WHERE a.reservation_state IN ('SETTLED_KNOWN','SETTLED_CONSERVATIVE','RELEASED')
           AND h.settled_units IS NOT NULL AND a.status NOT IN ('QUEUED','RUNNING')),
          (SELECT count(*) FROM offline_chat_hold),
          (SELECT count(*) FROM usage_day u WHERE u.reserved_units=0 AND u.used_units =
             (SELECT sum(h.settled_units) FROM offline_chat_hold h WHERE h.owner=u.owner AND h.day_utc=u.day_utc)),
          (SELECT count(*) FROM attempt WHERE reservation_state='SETTLED_KNOWN'),
          (SELECT count(*) FROM attempt WHERE reservation_state='SETTLED_CONSERVATIVE'),
          (SELECT count(*) FROM attempt WHERE reservation_state='RELEASED')`],{stdio:['ignore','pipe','ignore']}).toString().trim()
      if (/^[0-9|]+$/.test(counts)) console.log('PASS count query returned turn|attempt|user evidence|settled|hold|balanced day|known|conservative|released '+counts)
      check(/^2\|2\|2\|2\|2\|1\|(2\|0\|0|1\|1\|0|1\|0\|1)$/.test(counts))
      console.log('PASS lost second 201 across privacy actions, zero deleted payload retransmissions, one turn, attempt, USER evidence and balanced terminal accounting outcome per send')
      await call('Page.reload')
      await wait('document.querySelector("ol")?.textContent.includes("Synthetic bulletin")')
      check(await evaluate('!(' + preference + ') && document.querySelectorAll("ol li").length === 2'))
      console.log('PASS Delete History verified by receipt, purged evidence, empty source content and reload retaining the sibling turn')
      stage = 'compact account logout'
      await viewport(390)
      await wait(`Boolean(document.querySelector('[aria-label="Mở Atlas"]'))`)
      await evaluate(`document.querySelector('[aria-label="Mở Atlas"]').click()`)
      await wait('Boolean(document.querySelector("dialog[open] nav button[data-day]"))')
      check(await evaluate(accountVisible))
      await evaluate('document.querySelector("dialog[open] nav footer button").click()')
      await wait('Boolean(document.querySelector("input[name=username]"))')
      check(!await evaluate('document.body.textContent.includes("Synthetic bulletin")'))
      check(await evaluate('!document.querySelector("dialog, nav, textarea") && !document.body.textContent.includes("Synthetic owner")'))
    })
    console.log('PASS Edge login, empty desktop account, persisted turn, authenticated return, verified profile navigation and compact logout')
    stage = 'second synthetic account'
    // Test-only second principal, sharing the ephemeral fixture password entirely within this disposable DB.
    execFileSync('docker', ['exec', id, 'psql', '-Xq', '-v', 'ON_ERROR_STOP=1', '-U', 'postgres', '-d', database, '-c', `
      INSERT INTO account SELECT gen_random_uuid(), 'synthetic-other', 'Synthetic other', credential_hash, 'ACTIVE'
        FROM account WHERE username='synthetic-owner';
      INSERT INTO settings(owner) SELECT id FROM account WHERE username='synthetic-other';
      INSERT INTO timeline(id,owner) SELECT gen_random_uuid(),id FROM account WHERE username='synthetic-other';
    `], { stdio: 'ignore' })
    cookie = token = ''
    const other = await request('csrf',200)
    cookie = other.headers.get('set-cookie').split(';')[0]
    token = (await other.json()).token
    const session = await request('auth/login',204,'POST',{username:'synthetic-other',password})
    cookie = session.headers.get('set-cookie').split(';')[0]
    token = (await (await request('csrf',200)).json()).token
    check((await (await request('me',200)).json()).displayName === 'Synthetic other')
    check((await (await request('chat/messages?limit=20',200)).json()).items.length === 0)
    const foreignReceipt=execFileSync('docker',['exec',id,'psql','-XAt','-U','postgres','-d',database,'-c',
      "SELECT request_id FROM privacy_receipt r JOIN account a ON a.id=r.owner WHERE a.username='synthetic-owner' AND r.purge='VERIFIED'"],
      {stdio:['ignore','pipe','ignore']}).toString().trim()
    check(/^[0-9a-f-]{36}$/.test(foreignReceipt))
    for(const key of [foreignReceipt,randomUUID()]){
      const denial=await request('privacy/operations/'+key,404)
      check(/no-store/.test(denial.headers.get('cache-control'))&&(await denial.json()).code==='NOT_FOUND')
    }
    console.log('PASS authenticated missing and foreign purge receipts denied uniformly')
    const denied = await request('chat/attempts/' + attempt,404)
    const missing = await request('chat/attempts/' + randomUUID(),404)
    stage = 'indistinguishable attempt denial'
    const ids = new Set()
    for (const response of [denied, missing]) {
      check(/no-store/.test(response.headers.get('cache-control')))
      const error = await response.json()
      check(Object.keys(error).sort().join() === 'code,message,requestId,retryable')
      check(error.code === 'NOT_FOUND' && error.message === 'Resource not found' && error.retryable === false)
      check(/^[a-f0-9]{8}-[a-f0-9]{4}-4[a-f0-9]{3}-[89ab][a-f0-9]{3}-[a-f0-9]{12}$/.test(error.requestId))
      ids.add(error.requestId)
    }
    check(ids.size === 2)
    const events=(id,last)=>fetch('http://127.0.0.1:'+port+'/api/v1/chat/attempts/'+id+'/events',{
      headers:{Cookie:cookie,Accept:'text/event-stream',...(last===undefined?{}:{'Last-Event-ID':last})},
      signal:AbortSignal.timeout(12000),redirect:'error'})
    stage='observer owner and cursor checks'
    const statuses=[(await events(attempt)).status,(await events(randomUUID())).status,(await events(randomUUID(),'-1')).status]
    stage+=' '+statuses.join('/')
    check(statuses.join('/')==='404/404/400')
    stage='BUFFERED_VALIDATED observer'
    const receipt=await (await request('chat/turns',201,'POST',{clientMessageId:randomUUID(),text:'Synthetic bulletin'})).json()
    const stream=await events(receipt.attemptId)
    stage='stream response '+stream.status
    check(stream.ok && stream.headers.get('content-type').startsWith('text/event-stream') && /no-store/.test(stream.headers.get('cache-control')))
    const wire=await stream.text()
    const frames=wire.split('\n\n').filter(line=>line.startsWith('id:'))
    stage='observer frame count '+frames.length
    check(frames.length>=3 && frames[0].includes('BUFFERED_VALIDATED') && frames.at(-1).includes('event: done'))
    check(!wire.includes('news.example') && !wire.includes('Synthetic bulletin') && wire.includes('The exhibit opens at 09:00.'))
    for(const [i,frame] of frames.entries())check(frame.startsWith('id: '+(i+1)+'\n'))
    check((await (await request(receipt.statusUrl.slice(8),200)).json()).status==='COMPLETED')
    const gap=await (await events(receipt.attemptId,'9999')).text()
    check(gap.includes('resync_required')&&!gap.includes('exhibit'))
    const balance=execFileSync('docker',['exec',id,'psql','-XAt','-U','postgres','-d',database,'-c',
      "SELECT count(*) FROM attempt t JOIN account a ON a.id=t.owner JOIN offline_chat_hold h ON h.attempt_id=t.id WHERE a.username='synthetic-other' AND h.settled_units IS NOT NULL"]).toString().trim()
    check(balance==='1')
    console.log('PASS ordered buffered events, no private source, owner and cursor denial, terminal gap resync, single settlement')
    async function otherLogin(){
      cookie=token=''
      const csrf=await request('csrf',200)
      cookie=csrf.headers.get('set-cookie').split(';')[0]
      token=(await csrf.json()).token
      const login=await request('auth/login',204,'POST',{username:'synthetic-other',password})
      cookie=login.headers.get('set-cookie').split(';')[0]
      token=(await (await request('csrf',200)).json()).token
    }
    const send=async body=>(await request('chat/turns',201,'POST',body)).json()
    const bulletin=()=>({clientMessageId:randomUUID(),text:'Synthetic bulletin'})
    const revoked=await send(bulletin())
    const open=await events(revoked.attemptId)
    check(open.ok)
    await request('auth/logout',204,'POST')
    stage='session loss before public answer'
    const received=await open.text()
    check(received.includes('event: start')&&!received.includes('event: delta')&&!received.includes('event: done'))
    await otherLogin()
    await delay(2000)
    check((await (await request(revoked.statusUrl.slice(8),200)).json()).status==='COMPLETED')
    console.log('PASS observer logout suppresses queued answer without cancelling generation')
    const cancelled=await send(bulletin())
    const cancelEvents=await events(cancelled.attemptId)
    await request(cancelled.statusUrl.slice(8)+'/cancel',200,'POST',{})
    const cancellation=await cancelEvents.text()
    check(cancellation.includes('event: cancelled')&&!cancellation.includes('event: delta'))
    console.log('PASS explicit cancellation suppresses delayed publication')
    const operation=bulletin(), interrupted=await send(operation)
    const activeStream=await events(interrupted.attemptId)
    const interruptedWire=activeStream.text().catch(()=>null)
    stage='durable handoff before owned JVM stop'
    const scalar=query=>execFileSync('docker',['exec',id,'psql','-XAt','-U','postgres','-d',database,'-c',query],
        {stdio:['ignore','pipe','ignore']}).toString().trim()
    check(/^[0-9a-f-]{36}$/.test(interrupted.attemptId))
    const from=" FROM attempt a JOIN offline_call c USING(reservation_id) WHERE a.id='"+interrupted.attemptId+"'"
    let crossed=false
    for(let i=0;i<18&&!crossed;i++){
      crossed=scalar("SELECT count(*)"+from+" AND c.crossing_at IS NOT NULL AND c.proof_id IS NULL")==='1'
      if(!crossed)await delay(35)
    }
    check(crossed)
    const exit=once(child,'exit')
    child.kill()
    await exit
    check(!(await interruptedWire)?.includes('event: delta'))
    await startServer()
    await request('me',401)
    await otherLogin()
    const reset=await (await events(interrupted.attemptId,'1')).text()
    check(reset.includes('resync_required')&&!reset.includes('delta'))
    let state
    for(let i=0;i<80;i++){
      state=await (await request(interrupted.statusUrl.slice(8),200)).json()
      if(state.status==='FAILED')break
      await delay(500)
    }
    stage='lease expiry after JVM loss '+state.status
    check(state.status==='FAILED'&&state.error.code==='LEASE_EXPIRED')
    check((await (await request('chat/turns',200,'POST',operation)).json()).attemptId===interrupted.attemptId)
    stage='single conservative settlement and no redispatch'
    check(scalar("SELECT count(*)"+from)==='1')
    check(scalar("SELECT count(*) FROM attempt a JOIN offline_chat_hold h ON h.attempt_id=a.id JOIN usage_day u ON u.owner=a.owner AND u.day_utc=a.reservation_day WHERE a.id='"+interrupted.attemptId+"' AND a.reservation_state='SETTLED_CONSERVATIVE' AND h.settled_units=14000 AND u.reserved_units=0 AND u.used_units=(SELECT sum(settled_units) FROM offline_chat_hold WHERE owner=a.owner AND day_utc=u.day_utc)")==='1')
    console.log('PASS actual JVM loss after durable crossing, expired session, cursor reset, lease expiry, same operation, one call, 14000 conservative units, balanced day')
    await request('auth/logout',204,'POST')
    console.log('PASS separate owner identity, empty history, foreign and unknown attempt 404 with matching no-store errors and distinct request IDs')
    }
  } finally { await ui.close() }
} catch {
  console.error('S4 HTTP failed at ' + stage)
  process.exitCode = 1
} finally {
  if (child?.pid && child.exitCode === null) {
    const stopped = once(child,'exit')
    child.kill()
    await stopped
  }
}
