/**
 * 实时语音识别（ASR）WebSocket 客户端。
 *
 * 对接后端 Agri-CMS 的 /llm/asr/ws 端点（阿里云 NLS 流式识别）：
 *   - 鉴权：JWT 通过 URL 查询参数 token 传递（?token=<JWT>），兼容 Bearer 前缀
 *   - 上行：二进制帧 = PCM 16000Hz 16bit mono 音频块；文本帧 = {"type":"end"} 结束
 *   - 下行：JSON 帧
 *       {"type":"partial","text":"...","sentenceIndex":N}   中间结果
 *       {"type":"final",  "text":"...","sentenceIndex":N,"confidence":X}  最终句子
 *       {"type":"error",  "message":"..."}
 *
 * 平台适配（重要）：
 *   - MP（小程序）：uni.getRecorderManager() + onFrameRecorded，format=pcm，实时推流
 *   - H5：Web Audio API（getUserMedia + ScriptProcessor）采集并降采样到 16k PCM，实时推流
 *   - APP-PLUS：onFrameRecorded 官方不支持，改为录到临时文件，停止后读出并转 16k PCM 分块推流
 */
import { getApiBaseUrl } from '@/api/request'
import { getToken } from '@/utils/storage'

export type AsrState = 'idle' | 'connecting' | 'listening' | 'stopping' | 'error'

export interface AsrCallbacks {
  /** 中间识别结果（实时刷新用） */
  onPartial?: (text: string, sentenceIndex: number) => void
  /** 最终句子（静音断句后触发，可用作发送） */
  onFinal?: (text: string, sentenceIndex: number, confidence: number) => void
  /** 错误 */
  onError?: (message: string) => void
  /** 状态变化 */
  onStateChange?: (state: AsrState) => void
}

export interface AsrSession {
  /** 建立 ws 连接并开始录音推流 */
  start(): Promise<void>
  /** 主动结束：发送 end 控制帧，等待最后一帧 final 后关闭 */
  stop(): void
}

/** 构造 ws 地址：http→ws / https→wss，拼接 /llm/asr/ws 与 token */
function buildWsUrl(): string {
  const base = getApiBaseUrl().replace(/^http/, 'ws')
  const token = getToken()
  return `${base}/llm/asr/ws?token=${encodeURIComponent(token)}`
}

// ===== 共享音频工具 =====

/** 线性重采样（支持升/降采样），输入输出均为归一化 [-1,1] 的单声道 Float32 */
function linearResample(input: Float32Array, fromRate: number, toRate = 16000): Float32Array {
  if (fromRate === toRate || fromRate <= 0) return input
  const ratio = fromRate / toRate
  const newLen = Math.max(1, Math.round(input.length / ratio))
  const out = new Float32Array(newLen)
  for (let i = 0; i < newLen; i++) {
    const pos = i * ratio
    const idx = Math.floor(pos)
    const frac = pos - idx
    const a = input[idx] ?? 0
    const b = input[idx + 1] ?? a
    out[i] = a + (b - a) * frac
  }
  return out
}

/** Float32[-1,1] → Int16 小端 PCM ArrayBuffer */
function floatTo16BitPcm(input: Float32Array): ArrayBuffer {
  const buf = new ArrayBuffer(input.length * 2)
  const view = new DataView(buf)
  for (let i = 0; i < input.length; i++) {
    const s = Math.max(-1, Math.min(1, input[i]))
    view.setInt16(i * 2, s < 0 ? s * 0x8000 : s * 0x7fff, true)
  }
  return buf
}

// #ifdef APP-PLUS
/** 解析 WAV，提取单声道归一化 PCM 样本与原始采样率；非 WAV/非 PCM 返回 null */
function readWavPcm(buf: ArrayBuffer): { samples: Float32Array; sampleRate: number } | null {
  if (buf.byteLength < 44) return null
  const view = new DataView(buf)
  const s4 = (o: number) => String.fromCharCode(view.getUint8(o), view.getUint8(o + 1), view.getUint8(o + 2), view.getUint8(o + 3))
  if (s4(0) !== 'RIFF' || s4(8) !== 'WAVE') return null
  let off = 12
  let channels = 1, rate = 16000, bits = 16, format = 1
  let dataOff = -1, dataSize = 0
  while (off + 8 <= buf.byteLength) {
    const id = s4(off)
    const size = view.getUint32(off + 4, true)
    if (id === 'fmt ') {
      format = view.getUint16(off + 8, true)
      channels = view.getUint16(off + 10, true) || 1
      rate = view.getUint32(off + 12, true) || 16000
      bits = view.getUint16(off + 22, true) || 16
    } else if (id === 'data') {
      dataOff = off + 8
      dataSize = size
      break
    }
    off += 8 + size + (size % 2)
  }
  if (dataOff < 0 || format !== 1) return null
  const bytesPerSample = bits / 8
  const total = Math.floor(dataSize / (bytesPerSample * channels))
  const samples = new Float32Array(total)
  let p = dataOff
  for (let i = 0; i < total; i++) {
    let sum = 0
    for (let c = 0; c < channels; c++) {
      if (bits === 16) { sum += view.getInt16(p, true) / 0x8000; p += 2 }
      else if (bits === 8) { sum += (view.getUint8(p) - 128) / 128; p += 1 }
      else if (bits === 24) {
        const v = view.getUint8(p) | (view.getUint8(p + 1) << 8) | (view.getUint8(p + 2) << 16)
        sum += ((v << 8) >> 8) / 0x800000; p += 3
      } else { p += bytesPerSample }
    }
    samples[i] = sum / channels
  }
  return { samples, sampleRate: rate }
}

/** 方案 A：HTTP 上传音频文件给后端一句话识别接口（multipart） */
function httpRecognizeFile(filePath: string, onFinalCb?: (text: string, idx: number, conf: number) => void): Promise<void> {
  return new Promise((resolve, reject) => {
    // #ifdef APP-PLUS
    const base = getApiBaseUrl()
    const url = base.replace(/^ws/, 'http').replace(/\/$/, '') + '/llm/asr/recognize'
    const token = getToken()
    console.log('[ASR-APP] 📤 HTTP 上传 →', url, 'file:', filePath)
    uni.uploadFile({
      url,
      filePath,
      name: 'audio',
      header: token ? { Authorization: token.startsWith('Bearer ') ? token : 'Bearer ' + token } : {},
      success: (res) => {
        console.log('[ASR-APP] 📥 HTTP 响应:', res.statusCode, res.data?.slice?.(0, 200))
        if (res.statusCode === 200) {
          try {
            const data = typeof res.data === 'string' ? JSON.parse(res.data) : res.data
            const text = data?.text || data?.data?.text || data?.final || data?.result || data?.content
            if (text) {
              onFinalCb?.(text, 0, Number(data?.confidence) || 0.85)
              resolve()
            } else {
              reject(new Error('响应里没识别结果字段'))
            }
          } catch (e) { reject(new Error('解析 JSON 失败')) }
        } else {
          reject(new Error('HTTP ' + res.statusCode))
        }
      },
      fail: (err) => { console.error('[ASR-APP] ❌ HTTP upload fail:', JSON.stringify(err)); reject(err) }
    })
    // #endif
    // #ifndef APP-PLUS
    resolve()
    // #endif
  })
}

/** 方案 B：WebSocket + plus.io 读文件兜底 */
function wsRecognizeFile(filePath: string) {
  // @ts-ignore
  const plusGlobal: any = (typeof plus !== 'undefined') ? plus : null
  const plusIO = plusGlobal?.io
  if (!plusIO) { fail('plus.io 不可用'); return }
  plusIO.resolveLocalFileSystemURL(filePath,
    (entry: any) => entry.file((file: any) => {
      const r = new plusIO.FileReader()
      r.onload = (e: any) => {
        const url = e?.target?.result || ''
        const comma = url.indexOf(',')
        if (comma < 0) { fail('FileReader 无数据'); return }
        const bin = atob(url.slice(comma + 1))
        const buf = new Uint8Array(bin.length)
        for (let i = 0; i < bin.length; i++) buf[i] = bin.charCodeAt(i)
        const ab = buf.buffer.slice(buf.byteOffset, buf.byteOffset + buf.byteLength) as ArrayBuffer
        // 如果是 mp3/aac 文件头，NlsStreamer 需要 PCM；但 NLS 流式识别要求 PCM，所以这里如果不是 WAV/PCM 头就放弃
        const first = new Uint8Array(ab, 0, 4)
        const head = Array.from(first).map(b => b.toString(16)).join('')
        console.log('[ASR-APP] WS 方案：文件头:', head)
        // RIFF (52494646) = WAV, fffb = mp3, ID3 = mp3
        if (head === '52494646' || head.startsWith('fffb') || head.startsWith('494433')) {
          // 不是 PCM，NlsStreamer 吃不了。给后端发个 error 提示
          console.warn('[ASR-APP] 音频文件头不是 PCM，WebSocket 流式识别要求 PCM 16k')
          fail('录音格式不兼容后端流式识别，请改用 HTTP 上传方式')
          return
        }
        // 是 PCM 就直接发
        sendPcmChunks(ab, sendEndFrame)
      }
      r.onerror = () => fail('FileReader 读取失败')
      r.readAsDataURL(file)
    }, () => fail('获取文件对象失败')),
    () => fail('resolveLocalFileSystemURL 失败')
  )
}

/** 任意 WAV → 16000Hz/16bit/单声道 PCM ArrayBuffer；解析失败时原样返回（兜底） */
function wavTo16kPcm(buf: ArrayBuffer): ArrayBuffer {
  const parsed = readWavPcm(buf)
  if (!parsed) {
    console.log('[ASR-APP] 非标准 WAV，按原始字节发送（字节数', buf.byteLength, '）')
    return buf
  }
  const mono16k = linearResample(parsed.samples, parsed.sampleRate, 16000)
  console.log('[ASR-APP] WAV 解析成功', { fromRate: parsed.sampleRate, samples: parsed.samples.length, outBytes: mono16k.length * 2 })
  return floatTo16BitPcm(mono16k)
}
// #endif

export function createAsrSession(cb: AsrCallbacks): AsrSession {
  let socket: UniApp.SocketTask | null = null
  let state: AsrState = 'idle'
  let stopped = false

  const setState = (s: AsrState) => {
    state = s
    cb.onStateChange?.(s)
  }

  const fail = (msg: string) => {
    setState('error')
    cb.onError?.(msg)
    cleanup()
  }

  // ===== 平台相关：录音器句柄 =====
  // #ifdef APP-PLUS
  let plusRecorder: any = null  // plus.audio.AudioRecorder
  // #endif
  // #ifdef MP
  let recorder: UniApp.RecorderManager | null = null
  // #endif
  // #ifdef H5
  let audioCtx: AudioContext | null = null
  let mediaStream: MediaStream | null = null
  let processor: ScriptProcessorNode | null = null
  let sourceNode: MediaStreamAudioSourceNode | null = null
  // #endif

  const cleanup = () => {
    // #ifdef APP-PLUS
    try { plusRecorder?.stop() } catch { /* noop */ }
    try { plusRecorder = null } catch { /* noop */ }
    // #endif
    // #ifdef MP
    try { recorder?.stop() } catch { /* noop */ }
    // #endif
    // #ifdef H5
    try { processor?.disconnect() } catch { /* noop */ }
    try { sourceNode?.disconnect() } catch { /* noop */ }
    try { mediaStream?.getTracks().forEach((t) => t.stop()) } catch { /* noop */ }
    try { audioCtx?.close() } catch { /* noop */ }
    processor = null; sourceNode = null; mediaStream = null; audioCtx = null
    // #endif
    try { socket?.close({}) } catch { /* noop */ }
    socket = null
  }

  /** 发送结束控制帧 */
  const sendEndFrame = () => {
    try { socket?.send({ data: JSON.stringify({ type: 'end' }) }) } catch { /* noop */ }
  }

  /** 把 PCM 切成小块连续发出（单帧需 < 8KB，后端 WS 缓冲上限 8192） */
  const sendPcmChunks = (pcm: ArrayBuffer, done: () => void) => {
    const chunk = 4096
    let off = 0
    let count = 0
    const tick = () => {
      if (!socket || off >= pcm.byteLength) {
        console.log('[ASR-APP] 音频帧发送完成', count)
        done()
        return
      }
      const slice = pcm.slice(off, Math.min(off + chunk, pcm.byteLength))
      try { socket.send({ data: slice }) } catch { /* noop */ }
      count++
      off += slice.byteLength
      // 每发若干块让出一次事件循环，避免长录音阻塞主线程
      if (count % 16 === 0) setTimeout(tick, 0)
      else tick()
    }
    tick()
  }

  /** 把后端下行 JSON 分发给回调 */
  const dispatch = (data: unknown) => {
    try {
      const msg = typeof data === 'string' ? JSON.parse(data) : (data as any)
      if (!msg || typeof msg !== 'object') return
      if (msg.type === 'partial') {
        cb.onPartial?.(msg.text || '', Number(msg.sentenceIndex) || 0)
      } else if (msg.type === 'final') {
        cb.onFinal?.(msg.text || '', Number(msg.sentenceIndex) || 0, Number(msg.confidence) || 0)
      } else if (msg.type === 'error') {
        fail(msg.message || '识别失败')
      }
    } catch {
      /* 忽略非 JSON 帧 */
    }
  }

  /** 开启平台录音，把 PCM 通过 ws 推给后端 */
  function startCapture(): Promise<void> {
    // #ifdef APP-PLUS
    return new Promise<void>((resolve, reject) => {
      // ====== uni.getRecorderManager 默认参数（mp3）→ 录完 HTTP 上传给后端 ======
      // 之前强行传 format:'wav' + sampleRate:16000 触发了 uni bug，写出 UTS 源码
      const mgr = uni.getRecorderManager()
      // @ts-ignore
      const plusGlobal: any = (typeof plus !== 'undefined') ? plus : null
      const plusIO = plusGlobal?.io

      mgr.onStop(async (res: any) => {
        const path = res?.tempFilePath
        console.log('[ASR-APP] ✅ uni 录音停止，文件:', path, 'size:', res?.fileSize)
        if (!path) { fail('录音文件不存在'); return }

        // 先看一眼文件头，确认是不是真正的音频
        const peek = () => new Promise<void>((ok) => {
          if (!plusIO) { ok(); return }
          plusIO.resolveLocalFileSystemURL(path,
            (entry: any) => entry.file((file: any) => {
              const r = new plusIO.FileReader()
              r.onload = (e: any) => {
                const url = e?.target?.result || ''
                const b64 = url.split(',')[1] || ''
                const bin = atob(b64.slice(0, Math.min(200, b64.length)))
                const hex = Array.from(bin).slice(0, 16).map((c: any) => c.charCodeAt(0).toString(16).padStart(2, '0')).join(' ')
                console.log('[ASR-APP] 📦 文件前 16 字节 HEX:', hex)
                console.log('[ASR-APP] 📦 文件 MIME 头:', url.slice(0, 80))
                ok()
              }
              r.onerror = () => ok()
              r.readAsDataURL(file)
            }, () => ok()),
            () => ok()
          )
        })
        await peek()

        // ===== 方案 A：如果文件是真正的音频 → HTTP 上传给后端一句话识别接口 =====
        // 后端新加：POST /llm/asr/recognize（multipart 文件上传）
        // 如果后端还没加这个接口，就走方案 B（WebSocket + plus.io 读文件）
        httpRecognizeFile(path, cb.onFinal).catch((e) => {
          console.warn('[ASR-APP] HTTP 上传失败，走 WebSocket 方案:', e?.message)
          wsRecognizeFile(path)
        })
      })
      mgr.onError((e: any) => { console.error('[ASR-APP] ❌ uni 录音错误:', JSON.stringify(e)); fail('录音失败'); reject(e) })

      // mp3 格式 + 16000Hz（NLS REST 一句话识别只接受 8000/16000，默认 44100 会被拒）
      // 之前 wav+16000 是 bug 组合会写出 UTS 源码，但 mp3+16000 是 uni App 端官方支持的组合
      mgr.start({ duration: 60000, format: 'mp3', sampleRate: 16000 })
      console.log('[ASR-APP] 🎙️ uni.getRecorderManager.start(mp3/16000Hz)')
      resolve()

      // ===== 停止 hook =====
      ;(globalThis as any).__asrNativeStop = () => {
        console.log('[ASR-APP] 🛑 stop() → mgr.stop()')
        try { mgr.stop() } catch {}
      }
    })
    // #endif

    // #ifdef MP
    return new Promise<void>((resolve, reject) => {
      recorder = uni.getRecorderManager()
      recorder.onFrameRecorded((res: any) => {
        if (res && res.frameBuffer && socket && state === 'listening') {
          try { socket.send({ data: res.frameBuffer as ArrayBuffer }) } catch { /* noop */ }
        }
      })
      recorder.onError((e: any) => reject(e))
      recorder.start({
        duration: 60000,
        sampleRate: 16000,
        numberOfChannels: 1,
        encodeBitRate: 96000,
        format: 'pcm',
        frameSize: 1
      })
      resolve()
    })
    // #endif

    // #ifdef H5
    return new Promise<void>(async (resolve, reject) => {
      try {
        if (!navigator.mediaDevices || !navigator.mediaDevices.getUserMedia) {
          reject(new Error('当前浏览器不支持麦克风采集'))
          return
        }
        mediaStream = await navigator.mediaDevices.getUserMedia({
          audio: { channelCount: 1, echoCancellation: true, noiseSuppression: true }
        })
        const Ctx = window.AudioContext || (window as any).webkitAudioContext
        audioCtx = new Ctx()
        if (audioCtx.state === 'suspended') {
          try { await audioCtx.resume() } catch { /* 忽略 */ }
        }
        sourceNode = audioCtx.createMediaStreamSource(mediaStream)
        processor = audioCtx.createScriptProcessor(2048, 1, 1)
        processor.onaudioprocess = (e) => {
          if (!socket || state !== 'listening') return
          const raw = e.inputBuffer.getChannelData(0)
          const pcm = floatTo16BitPcm(linearResample(raw, audioCtx!.sampleRate, 16000))
          try { socket.send({ data: pcm }) } catch { /* noop */ }
        }
        sourceNode.connect(processor)
        processor.connect(audioCtx.destination)
        resolve()
      } catch (e) {
        reject(e)
      }
    })
    // #endif

    // #ifndef APP-PLUS || MP || H5
    return Promise.reject(new Error('当前平台暂不支持实时语音识别'))
    // #endif
  }

  function start(): Promise<void> {
    if (state === 'connecting' || state === 'listening') return Promise.resolve()
    stopped = false
    setState('connecting')

    // #ifdef APP-PLUS
    // App 端走 HTTP 上传识别（uni.getRecorderManager + HTTP POST），**不开 WebSocket**
    // 避免 WS 服务端 NLS 流式识别等不到音频字节触发 IDLE_TIMEOUT / 空 final
    return (async () => {
      try {
        await startCapture()
        setState('listening')
      } catch (e: any) {
        fail(e?.message || '录音启动失败')
        throw e
      }
    })()
    // #endif

    // #ifndef APP-PLUS
    return new Promise<void>((resolve, reject) => {
      socket = uni.connectSocket({ url: buildWsUrl(), complete: () => {} })

      socket.onOpen(() => {
        setState('listening')
        startCapture()
          .then(() => resolve())
          .catch((e) => {
            fail(e?.message || '录音启动失败')
            reject(e)
          })
      })
      socket.onMessage((res) => dispatch(res.data))
      socket.onClose(() => {
        if (state !== 'error') setState('idle')
      })
      socket.onError(() => {
        fail('语音识别连接失败，请检查网络或重新登录')
        reject(new Error('ws error'))
      })
    })
    // #endif
  }

  function stop() {
    if (stopped) { console.log('[ASR] stop() 已调用过，跳过'); return }
    stopped = true
    setState('stopping')
    console.log('[ASR] stop() 被调用, state 切换到 stopping')
    // #ifdef APP-PLUS
    console.log('[ASR-APP] 调原生 AudioRecord 停止')
    try {
      // 优先调原生 hook（startCapture 里注册的）
      const hook = (globalThis as any).__asrNativeStop
      if (typeof hook === 'function') {
        hook()
        console.log('[ASR-APP] ✅ __asrNativeStop 已调用')
      } else {
        // 兜底：plus.audio 旧路径
        try { plusRecorder?.stop() } catch {}
        console.log('[ASR-APP] plusRecorder.stop() 兜底')
      }
    } catch (e) {
      console.error('[ASR-APP] stop 异常:', e)
    }
    setTimeout(() => { cleanup(); setState('idle') }, 15000)
    // #endif
    // #ifndef APP-PLUS
    // H5 / 小程序：实时流已在推送，直接发 end 结束
    sendEndFrame()
    setTimeout(() => { cleanup(); setState('idle') }, 700)
    // #endif
  }

  return { start, stop }
}
