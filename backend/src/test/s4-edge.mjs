import assert from 'node:assert/strict'
import http from 'node:http'
import fs from 'node:fs'
import path from 'node:path'
import os from 'node:os'
import { spawn } from 'node:child_process'
import { once } from 'node:events'
import { setTimeout as delay } from 'node:timers/promises'
export function takeEdgeEnvironment() {
  const edgeEnv = { PATH: 'C:/Windows/System32;C:/Windows' }
  for (const key of 'SystemRoot,WINDIR,SystemDrive,ProgramData,ALLUSERSPROFILE,ProgramFiles,ProgramFiles(x86),ProgramW6432,CommonProgramFiles,CommonProgramFiles(x86),CommonProgramW6432,USERPROFILE,LOCALAPPDATA,APPDATA,HOMEDRIVE,HOMEPATH,USERNAME,USERDOMAIN,TEMP,TMP,PROCESSOR_ARCHITECTURE,NUMBER_OF_PROCESSORS,COMSPEC'.split(',')) {
    const name = 'S4_EDGE_' + key
    if (process.env[name]) edgeEnv[key] = process.env[name]
    delete process.env[name]
  }
  return edgeEnv
}
export async function withEdge(server, edgeEnv, exercise, ownerPreview = false) {
  const profile = fs.mkdtempSync(path.join(os.tmpdir(), 'jelly-s4-component-'))
  const origin = `http://127.0.0.1:${server.address().port}`
  const deny = http.createServer((_, res) => { res.writeHead(403); res.end() })
  deny.on('connection', stream => stream.on('error', () => stream.destroy()))
  deny.on('connect', (_, stream) => stream.end('HTTP/1.1 403 Forbidden\r\nConnection: close\r\n\r\n'))
  deny.listen(0, '127.0.0.1')
  await once(deny, 'listening')
  const proxy = 'http://127.0.0.1:' + deny.address().port
  assert.equal((await fetch(proxy + '/synthetic-denial')).status, 403)
  const browser = spawn('C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe', [
    ...(ownerPreview ? [] : ['--headless=new', '--disable-gpu']), '--no-first-run', '--disable-background-networking', '--disable-component-update', '--disable-sync', '--disable-extensions', '--no-default-browser-check', '--disable-quic',
    '--proxy-server=' + proxy, '--proxy-bypass-list=<-loopback>;127.0.0.1:' + server.address().port,
    '--host-resolver-rules=MAP * ~NOTFOUND, EXCLUDE 127.0.0.1', '--remote-debugging-port=0', '--remote-debugging-address=127.0.0.1', `--user-data-dir=${profile}`, 'about:blank',
  ], { stdio: ['ignore', 'ignore', 'pipe'], windowsHide: true,
    env: edgeEnv })
  const codes = new Set()
  browser.stderr.on('data', chunk => {
    for (const match of chunk.toString().matchAll(/(?:ERROR|FATAL):([\w./\\-]+)\((\d+)\)/g)) codes.add(path.basename(match[1]) + '#' + match[2])
  })
  let socket
  try {
    const portFile = path.join(profile, 'DevToolsActivePort')
    for (let i = 0; i < 100 && browser.exitCode === null && !fs.existsSync(portFile); i++) await delay(100)
    assert.ok(fs.existsSync(portFile), 'SETUP: no DevToolsActivePort, spawned=' + Boolean(browser.pid) + ', profile populated=' + Boolean(fs.readdirSync(profile).length) + ', exit=' + browser.exitCode)
    const [port, endpoint] = fs.readFileSync(portFile, 'utf8').split(/\r?\n/)
    const debugPort = Number(port)
    assert.ok(Number.isInteger(debugPort) && debugPort > 0 && debugPort <= 65535)
    const base = 'http://127.0.0.1:' + debugPort
    const json = async route => (await fetch(base + route, {redirect:'error'})).json()
    assert.equal(new URL((await json('/json/version')).webSocketDebuggerUrl).pathname, endpoint)
    const target = (await json('/json/list')).find(p => p.type === 'page' && p.url === 'about:blank')
    assert.ok(target, 'SETUP: dedicated browser unavailable, exit=' + browser.exitCode + ', diagnostics=' + [...codes].join(','))
    assert.equal(new URL(target.webSocketDebuggerUrl).origin, 'ws://127.0.0.1:' + debugPort)
    socket = new WebSocket(target.webSocketDebuggerUrl); await once(socket, 'open')
    let id = 0; let externalRequests = 0
    const send = (method, params = {}, sessionId) => { const request = ++id; socket.send(JSON.stringify({ id: request, method, params, sessionId })); return request }
    const call = (method, params = {}, sessionId) => new Promise((resolve, reject) => {
      const request = send(method, params, sessionId)
      const timer = setTimeout(() => reject(Error(`SETUP: CDP timeout ${method}`)), 10000)
      function receive(event) { const result = JSON.parse(event.data); if (result.id !== request) return; clearTimeout(timer); socket.removeEventListener('message', receive); if (result.error) reject(Error(`SETUP: CDP ${method}`)); else resolve(result.result) }
      socket.addEventListener('message', receive)
    })
    socket.addEventListener('message', event => {
      const result = JSON.parse(event.data)
      if (result.method !== 'Fetch.requestPaused') return
      if (result.params.request.url.startsWith(origin + '/')) send('Fetch.continueRequest', { requestId: result.params.requestId }, result.sessionId)
      else { externalRequests++; send('Fetch.failRequest', { requestId: result.params.requestId, errorReason: 'BlockedByClient' }, result.sessionId) }
    })
    await call('Fetch.enable', { patterns: [{ urlPattern: '*' }] })
    await call('Network.setBypassServiceWorker', { bypass: true })
    await call('Emulation.setTimezoneOverride', { timezoneId: 'America/Los_Angeles' })
    const evaluate = async expression => (await call('Runtime.evaluate', { expression, returnByValue: true, awaitPromise: true })).result?.value
    const wait = async expression => { for (let i = 0; i < 100; i++) { if (await evaluate(expression)) return; await delay(100) } assert.fail(`SETUP: expected browser state ${expression}`) }
    const viewport = width => call('Emulation.setDeviceMetricsOverride', { width, height: 844, deviceScaleFactor: 1, mobile: false })
    async function secondTab() {
      const {targetId} = await call('Target.createTarget', {url:'about:blank'})
      const {sessionId} = await call('Target.attachToTarget',{targetId, flatten:true})
      const child = (method,params) => call(method,params,sessionId)
      await child('Fetch.enable',{patterns:[{urlPattern:'*'}]})
      await child('Network.setBypassServiceWorker',{bypass:true})
      await child('Emulation.setDeviceMetricsOverride',{width:1440,height:844,deviceScaleFactor:1,mobile:false})
      await child('Page.navigate',{url:origin+'/'})
      return {
        evaluate: async expression => (await child('Runtime.evaluate',{expression,returnByValue:true})).result?.value,
        close: () => call('Target.closeTarget',{targetId})
      }
    }
    async function handoff() {
      assert.equal(ownerPreview,true)
      await call('Emulation.clearDeviceMetricsOverride')
      console.log('Owner preview ready on synthetic loopback. Use this dedicated Edge window only. Close it to finish. Maximum 15 minutes.')
      for (let i=0;i<900 && browser.exitCode===null && socket.readyState===WebSocket.OPEN;i++) await delay(1000)
    }
    await exercise({ call, evaluate, wait, viewport, origin, secondTab, handoff, blocked: () => externalRequests })
    assert.equal(externalRequests, 0)
  } finally {
    deny.closeAllConnections(); deny.close()
    socket?.close(); if (browser.exitCode === null) browser.kill()
  }
}
