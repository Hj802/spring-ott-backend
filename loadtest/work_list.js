// Work list under a fixed arrival rate. Adapted from the C video_list.js scenario (see README).
// Usage: k6 run -e RATE=500 -e QUERY=home -e SUMMARY=out.json work_list.js
import http from 'k6/http';
import { check } from 'k6';
import { Counter, Rate, Trend } from 'k6/metrics';
import { BASE, loginUsers, withSession } from './lib/session.js';

const RATE = Number(__ENV.RATE || 500);
const QUERIES = {
  home: '',                 // first page of the home screen, default size 20
  genre: '?genreId=7',      // one genre filter (EXISTS on work_genres)
  search: '?q=%EB%8B%AC',   // title contains "달" (LIKE '%...%')
};
const QUERY = __ENV.QUERY || 'home';
const PATH = `/api/works${QUERIES[QUERY]}`;
const EXPECTED_ITEMS = 20;

const incomplete = new Rate('list_incomplete');
const listOk = new Counter('list_ok');
const errorDuration = new Trend('error_duration', true);

export const options = {
  setupTimeout: '180s',
  scenarios: {
    list: {
      executor: 'constant-arrival-rate',
      rate: RATE,
      timeUnit: '1s',
      duration: __ENV.DURATION || '30s',
      preAllocatedVUs: Math.min(RATE, 2000),
      maxVUs: 4000,
    },
  },
  // Thresholds only make k6 report these sub-metrics; nothing passes or fails on them.
  thresholds: {
    'http_req_duration{scenario:list}': ['max>=0'],
    'http_req_duration{scenario:list,expected_response:true}': ['max>=0'],
    'http_req_failed{scenario:list}': ['rate>=0'],
    'http_reqs{scenario:list}': ['count>=0'],
  },
  summaryTrendStats: ['avg', 'p(50)', 'p(95)', 'p(99)', 'max'],
};

export function setup() {
  return { sessions: loginUsers(Number(__ENV.USERS || 200)) };
}

export default function (data) {
  const sid = data.sessions[Math.floor(Math.random() * data.sessions.length)];
  const res = http.get(`${BASE}${PATH}`, { ...withSession(sid), timeout: '10s' });
  if (res.status !== 200) {
    errorDuration.add(res.timings.duration);
  }
  // The body is kept and parsed so that a fast but wrong or truncated response is not counted.
  let complete = false;
  if (res.status === 200) {
    try {
      const body = JSON.parse(res.body);
      complete = body.items.length === EXPECTED_ITEMS && body.hasNext === true;
    } catch (e) {
      complete = false;
    }
    incomplete.add(!complete);
  }
  if (complete) listOk.add(1);
  check(res, { 'list 200': (r) => r.status === 200 });
}

export function handleSummary({ metrics }) {
  // k6 also returns setup_data with the login cookies. Only persist aggregate metrics.
  const path = __ENV.SUMMARY || 'summary.json';
  return {
    stdout: `summary written to ${path}\n`,
    [path]: JSON.stringify({ metrics }, null, 2),
  };
}
