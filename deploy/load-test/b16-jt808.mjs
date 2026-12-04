import { createConnection } from 'node:net';
import { setTimeout as sleep } from 'node:timers/promises';
import { parseArgs } from 'node:util';

const { values } = parseArgs({ options: {
  devices: { type: 'string', default: '200' },
  seconds: { type: 'string', default: '120' },
  interval: { type: 'string', default: '5000' },
  group: { type: 'string', default: '1' },
  'gps-port': { type: 'string', default: '17160' },
  'monitor-port': { type: 'string', default: '18116' },
  'plots-url': { type: 'string' }
} });

function integer(name, min, max) {
  const value = Number(values[name]);
  if (!Number.isInteger(value) || value < min || value > max) {
    throw new Error(name + ' must be between ' + min + ' and ' + max);
  }
  return value;
}

const devices = integer('devices', 1, 200);
const seconds = integer('seconds', 10, 1800);
const interval = integer('interval', 1000, 60000);
const group = integer('group', 0, 9);
const gpsPort = integer('gps-port', 1, 65535);
const monitorPort = integer('monitor-port', 1, 65535);
const plotsUrl = values['plots-url'] ? new URL(values['plots-url']) : null;
if (plotsUrl && (!['127.0.0.1', 'localhost'].includes(plotsUrl.hostname)
    || plotsUrl.protocol !== 'http:' || plotsUrl.username || plotsUrl.password)) {
  throw new Error('plots-url must be a local HTTP endpoint');
}
if (plotsUrl && !process.env.B16_CMS_TOKEN) throw new Error('B16_CMS_TOKEN is required');
const rounds = Math.floor(seconds * 1000 / interval);
if (!rounds) throw new Error('Duration must allow at least one report per device');
const testIds = Array.from({ length: devices }, (_, i) =>
  '990016' + group + String(i + 1).padStart(4, '0'));
const testIdSet = new Set(testIds);
const gpsHost = '127.0.0.1';
const ackTimeout = 2000;

function encode(id, message, serial, body) {
  const raw = Buffer.alloc(17 + body.length + 1);
  raw.writeUInt16BE(message, 0);
  raw.writeUInt16BE(0x4000 | body.length, 2);
  raw[4] = 1;
  raw.set(Buffer.from(id.padStart(20, '0'), 'hex'), 5);
  raw.writeUInt16BE(serial, 15);
  raw.set(body, 17);
  raw[raw.length - 1] = raw.reduce((total, b) => total ^ b, 0);
  const framed = [0x7e];
  for (const b of raw) {
    if (b === 0x7e) framed.push(0x7d, 2);
    else if (b === 0x7d) framed.push(0x7d, 1);
    else framed.push(b);
  }
  framed.push(0x7e);
  return Buffer.from(framed);
}

function decode(frame) {
  const data = [];
  for (let i = 0; i < frame.length; i++) {
    const byte = frame[i];
    if (byte !== 0x7d) data.push(byte);
    else {
      const escape = frame[++i];
      if (escape !== 1 && escape !== 2) throw new Error('Invalid JT808 escape');
      data.push(0x7c + escape);
    }
  }
  const raw = Buffer.from(data);
  if (raw.length < 18 || raw.reduce((total, b) => total ^ b, 0) !== 0
      || !(raw.readUInt16BE(2) & 0x4000)
      || (raw.readUInt16BE(2) & 0x03ff) !== raw.length - 18) {
    throw new Error('Invalid JT808 reply checksum, version or length');
  }
  return {
    id: raw.subarray(5, 15).toString('hex').replace(/^0+/, ''),
    message: raw.readUInt16BE(0),
    body: raw.subarray(17, -1)
  };
}

function registration(id) {
  const body = Buffer.alloc(76 + id.length);
  body.writeUInt16BE(13, 0);
  body.write('B16', 4);
  body.write('AgriNav load test', 15);
  body.write(id, 45);
  body.write(id, 76);
  return body;
}

function location(wall, index, round) {
  const body = Buffer.alloc(35);
  body.writeUInt32BE(3, 4);
  body.writeUInt32BE(38022000 + (index % 20) * 10, 8);
  body.writeUInt32BE(114822000 + (round % 20) * 50, 12);
  body.writeUInt16BE(60, 16);
  body.writeUInt16BE(55, 18);
  body.writeUInt16BE(90, 20);
  const time = new Date(wall + 8 * 3600000).toISOString();
  body.set(Buffer.from(time.slice(2, 19).replace(/[^0-9]/g, ''), 'hex'), 22);
  // AgriNav's work type (WORD) and width (BYTE) JT808 extension.
  body.set([0xee, 2, 0, 1, 0xff, 1, 200], 28);
  return body;
}

class Device {
  constructor(id) {
    this.id = id;
    this.buffer = Buffer.alloc(0);
    this.pending = new Map();
    this.serial = 0;
    this.closed = false;
    this.socket = createConnection({ host: gpsHost, port: gpsPort });
    this.socket.setNoDelay(true);
    this.connected = new Promise((resolve, reject) => {
      const timer = setTimeout(() => this.socket.destroy(new Error('connect timeout')), ackTimeout);
      this.socket.once('connect', () => { clearTimeout(timer); resolve(); });
      this.socket.once('close', () => clearTimeout(timer));
      this.socket.once('error', reject);
    });
    this.socket.on('data', chunk => {
      try { this.receive(chunk); }
      catch (error) { this.socket.destroy(error); }
    });
    this.socket.on('error', () => {});
    this.socket.once('close', () => {
      this.closed = true;
      for (const request of this.pending.values()) request.finish(new Error('socket closed'));
    });
  }

  receive(chunk) {
    this.buffer = Buffer.concat([this.buffer, chunk]);
    while (true) {
      const start = this.buffer.indexOf(0x7e);
      if (start < 0) { this.buffer = Buffer.alloc(0); return; }
      const end = this.buffer.indexOf(0x7e, start + 1);
      if (end < 0) {
        if (this.buffer.length - start > 4096) throw new Error('oversize reply');
        this.buffer = this.buffer.subarray(start);
        return;
      }
      const frame = this.buffer.subarray(start + 1, end);
      this.buffer = this.buffer.subarray(end);
      if (frame.length === 0) continue;
      const reply = decode(frame);
      if (reply.id !== this.id) throw new Error('reply terminal ID mismatch');
      if (reply.body.length < 2) continue;
      const serial = reply.body.readUInt16BE(0);
      const request = this.pending.get(serial);
      if (!request) continue;
      if (reply.message === 0x8100 && request.message === 0x0100 && reply.body.length >= 3) {
        request.finish(reply.body[2] === 0 ? null : new Error('registration rejected: ' + reply.body[2]));
      } else if (reply.message === 0x8001 && reply.body.length === 5
          && reply.body.readUInt16BE(2) === request.message) {
        request.finish(reply.body[4] === 0 ? null : new Error('location rejected: ' + reply.body[4]));
      }
    }
  }

  send(message, body) {
    if (this.closed || this.socket.destroyed) return Promise.reject(new Error('socket closed'));
    const serial = ++this.serial;
    const start = performance.now();
    return new Promise((resolve, reject) => {
      const timer = setTimeout(() => finish(new Error('ack timeout')), ackTimeout);
      const finish = error => {
        clearTimeout(timer);
        this.pending.delete(serial);
        if (error) reject(error);
        else resolve(performance.now() - start);
      };
      this.pending.set(serial, { message, finish });
      this.socket.write(encode(this.id, message, serial, body), error => {
        if (error && this.pending.has(serial)) finish(error);
      });
    });
  }
}

async function json(url, headers) {
  const response = await fetch(url, { headers, signal: AbortSignal.timeout(3000), redirect: 'error' });
  if (!response.ok) throw new Error('HTTP ' + response.status);
  return response.json();
}

function stats(samples) {
  const sorted = [...samples].sort((a, b) => a - b);
  const pct = p => sorted.length ? +sorted[Math.ceil(p * sorted.length) - 1].toFixed(1) : null;
  return { count: sorted.length, p50: pct(.5), p95: pct(.95), p99: pct(.99), max: pct(1) };
}

const clients = [];
const errors = {};
const registrationTimes = [];
const ackTimes = [];
const scheduleLag = [];
const perDevice = {};
const snapshots = [];
const plotsTimes = [];
let plotsFailures = 0;
let planned = 0;
let startWall;
let endWall;
let ready = 0;
let fatal = false;

function errorCount(error) {
  errors[error.message] = (errors[error.message] ?? 0) + 1;
}

async function sampleOnline() {
  try {
    const result = await json('http://127.0.0.1:' + monitorPort + '/device/option');
    if (!Array.isArray(result.data)) throw new Error('device/option returned no device list');
    const online = new Set(result.data.map(device => device.mobileNo).filter(id => testIdSet.has(id))).size;
    snapshots.push({ elapsedSeconds: +(Math.max(0, Date.now() - startWall) / 1000).toFixed(2), online });
  } catch (error) {
    snapshots.push({ online: null, error: error.message });
    errorCount(error);
  }
}

async function samplePlots() {
  if (!plotsUrl) return;
  const started = performance.now();
  try {
    const data = await json(plotsUrl, { Authorization: 'Bearer ' + process.env.B16_CMS_TOKEN });
    if (data.code !== 200 || !Array.isArray(data.data) || data.data.length < 1 || Number(data.total) !== 50000) {
      throw new Error('plot query did not return a valid 50,000-plot page');
    }
    plotsTimes.push(performance.now() - started);
  } catch (error) { plotsFailures++; errorCount(error); }
}

try {
  // Register in groups of 20 to measure sustained online load independently of a reconnect storm.
  for (let offset = 0; offset < devices; offset += 20) {
    await Promise.all(testIds.slice(offset, offset + 20).map(async id => {
      const client = new Device(id);
      clients.push(client);
      perDevice[id] = { sent: 0, ack: 0 };
      try {
        await client.connected;
        registrationTimes.push(await client.send(0x0100, registration(id)));
        ready++;
      } catch (error) { errorCount(error); client.socket.destroy(); }
    }));
  }
  startWall = Date.now();
  await sampleOnline();
  if (ready !== devices || snapshots[0]?.online !== devices) {
    throw new Error('Expected ' + devices + ' registered devices before sending tracks');
  }
  startWall = Date.now() + 200;
  const start = performance.now() + 200;
  const elapsed = now => Math.max(0, now - performance.now());
  const tracks = clients.map(async (client, index) => {
    const counts = perDevice[client.id];
    const phase = Math.floor(index * interval / devices);
    for (let round = 0; round < rounds; round++) {
      const due = start + round * interval + phase;
      await sleep(elapsed(due));
      if (client.closed || client.socket.destroyed) break;
      const late = Math.max(0, performance.now() - due);
      scheduleLag.push(late);
      counts.sent++;
      try {
        const ms = await client.send(0x0200, location(startWall + round * interval + phase, index, round));
        counts.ack++;
        ackTimes.push(ms);
      } catch (error) { errorCount(error); }
    }
  });
  planned = rounds * devices;
  const observe = async () => {
    for (let tick = 0; tick < rounds; tick++) {
      await sleep(elapsed(start + tick * interval + interval / 2));
      await Promise.all([sampleOnline(), samplePlots()]);
    }
    await sleep(elapsed(start + seconds * 1000));
    await sampleOnline();
  };
  await Promise.all([...tracks, observe()]);
  endWall = Date.now();
} catch (error) {
  fatal = true;
  errorCount(error);
} finally {
  for (const client of clients) client.socket.destroy();
}

const sent = Object.values(perDevice).reduce((sum, x) => sum + x.sent, 0);
const acknowledged = ackTimes.length;
const onlineComplete = snapshots.length > 1 && snapshots.every(x => x.online === devices);
const passed = !fatal && onlineComplete && sent === planned && acknowledged === planned && plotsFailures === 0;
console.log(JSON.stringify({
  passed, devices, group, plannedSeconds: seconds, intervalMilliseconds: interval, rounds,
  startedAt: startWall ? new Date(startWall).toISOString() : null,
  endedAt: endWall ? new Date(endWall).toISOString() : null,
  planned, sent, acknowledged, registered: ready, onlineComplete,
  registrationMs: stats(registrationTimes), ackMs: stats(ackTimes), scheduleLagMs: stats(scheduleLag),
  plotsMs: stats(plotsTimes), plotsFailures, snapshots, errors, perDevice
}, null, 2));
process.exitCode = passed ? 0 : 1;
