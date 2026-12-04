import { execFileSync } from 'node:child_process';
import { readFileSync } from 'node:fs';

const reportPath = process.argv[2];
if (!reportPath) throw new Error('Usage: node b16-verify.mjs <load-report.json>');
const report = JSON.parse(readFileSync(reportPath, 'utf8').replace(/^\uFEFF/, ''));
if (!Number.isInteger(report.group) || report.group < 0 || report.group > 9 || !report.passed) {
  throw new Error('A passing B-16 run with a valid group is required');
}
const prefix = '990016' + report.group;
const rows = execFileSync('docker', [
  'exec', 'agrinav-b16-postgres-1', 'psql', '-X', '-U', 'postgres', '-d', 'AgriNav',
  '-At', '-F', ',', '-c',
  `SELECT phone_number, (extract(epoch FROM device_time AT TIME ZONE 'Asia/Shanghai') * 1000)::bigint
     FROM effective_point_buffer WHERE phone_number LIKE '${prefix}%'`
], { encoding: 'utf8', maxBuffer: 32 * 1024 * 1024 });

const pg = new Map();
const es = new Map();
function record(store, phone, timestamp, count) {
  if (!store.has(phone)) store.set(phone, new Map());
  const points = store.get(phone);
  points.set(timestamp, (points.get(timestamp) ?? 0) + count);
}
for (const row of rows.trim().split(/\r?\n/).filter(Boolean)) {
  const [phone, timestamp] = row.split(',');
  record(pg, phone, Number(timestamp), 1);
}

let after;
do {
  const composite = { size: 1000, sources: [
    { terminal: { terms: { field: 'phoneNumber.keyword' } } },
    { timestamp: { terms: { field: 'deviceTime', missing_bucket: true } } }
  ] };
  if (after) composite.after = after;
  const response = await fetch('http://127.0.0.1:19216/original_point/_search', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    signal: AbortSignal.timeout(10000),
    redirect: 'error',
    body: JSON.stringify({
      size: 0,
      query: { prefix: { 'phoneNumber.keyword': prefix } },
      aggs: { points: { composite } }
    })
  });
  if (!response.ok) throw new Error('Elasticsearch verification HTTP ' + response.status);
  const { timed_out, _shards, aggregations } = await response.json();
  if (timed_out || _shards.failed) throw new Error('Incomplete Elasticsearch verification response');
  for (const { key, doc_count } of aggregations.points.buckets) {
    record(es, key.terminal, key.timestamp, doc_count);
  }
  after = aggregations.points.after_key;
} while (after);

function total(points) {
  return [...points.values()].reduce((count, value) => count + value, 0);
}
const perDevice = {};
const mismatches = [];
let postgres = 0;
let elasticsearch = 0;
const allIds = new Set([...Object.keys(report.perDevice), ...pg.keys(), ...es.keys()]);
for (const id of allIds) {
  const expected = report.perDevice[id]?.ack ?? 0;
  const pgPoints = pg.get(id) ?? new Map();
  const esPoints = es.get(id) ?? new Map();
  const pgTotal = total(pgPoints);
  const esTotal = total(esPoints);
  const timestampMatches = [...pgPoints.keys()].every(time => time > 0 && esPoints.get(time) === 1);
  perDevice[id] = { expected, postgres: pgTotal, elasticsearch: esTotal, timestampMatches };
  postgres += pgTotal;
  elasticsearch += esTotal;
  if (pgTotal !== expected || esTotal !== expected || pgPoints.size !== expected || !timestampMatches) {
    mismatches.push(id);
  }
}
const passed = mismatches.length === 0 && postgres === report.planned && elasticsearch === report.planned;
console.log(JSON.stringify({
  passed, group: report.group, expected: report.planned, postgres, elasticsearch, devices: allIds.size,
  mismatches, perDevice
}, null, 2));
process.exitCode = passed ? 0 : 1;
