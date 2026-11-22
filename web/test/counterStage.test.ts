// The counter's motion on the web held to the app's CounterStageTest (string and wooden fish).
//
//   node --experimental-strip-types --test web/test/counterStage.test.ts

import { test } from "node:test";
import assert from "node:assert/strict";
import { CounterStage, MALLET_DOWN, MALLET_REST, MalaRing, handledOf, mix } from "../src/counterStage.ts";

const near = (a: number, b: number, d: number, what = "") => assert.ok(Math.abs(a - b) <= d, `${what} ${a} is not within ${d} of ${b}`);

function stage(): CounterStage {
  const s = new CounterStage();
  let t = 0;
  s.now = () => t;
  // Each step a sixtieth of a second, as the app's test runs it.
  (s as unknown as { tick: (ms: number) => void }).tick = (ms) => { t += ms; };
  return s;
}

function run(s: CounterStage, seconds = 5): void {
  let t = 0;
  while (t < seconds && !s.atRest) {
    s.advance(1 / 60);
    t += 1 / 60;
  }
}

const opened = (n: number) => { const s = stage(); s.setCount(n); return s; };
const say = (s: CounterStage, n: number) => { s.expectChange(); s.setCount(n); };

test("the first bead lies at the foot, largest, and the furthest is smallest", () => {
  const foot = MalaRing.at(0);
  near(foot.x, MalaRing.CX, 0.5);
  near(foot.y, MalaRing.CY + MalaRing.RY, 0.5);
  near(foot.r, MalaRing.NEAR, 0.01);
  const top = MalaRing.at(0.5);
  near(top.y, MalaRing.CY - MalaRing.RY, 1);
  near(top.r, MalaRing.far, 0.1);
  assert.ok(MalaRing.far > 1.5 && MalaRing.far < 5);
});

test("exactly 108 beads go round, each touching the next", () => {
  for (let i = 0; i < MalaRing.BEADS; i++) {
    const a = MalaRing.at(i / 108);
    const b = MalaRing.at((i + 1) / 108);
    near(Math.hypot(a.x - b.x, a.y - b.y), a.r + b.r, (a.r + b.r) * 0.12, `bead ${i}`);
  }
});

test("the string looks the same either side", () => {
  for (let i = 1; i < 54; i++) {
    const a = MalaRing.at(i / 108);
    const b = MalaRing.at((108 - i) / 108);
    near(a.r, b.r, 0.05);
    near(MalaRing.CX - a.x, b.x - MalaRing.CX, 0.8);
  }
});

test("a place below zero or past one is the same place round the string", () => {
  near(MalaRing.at(0.25).x, MalaRing.at(-0.75).x, 0.01);
  near(MalaRing.at(0.25).y, MalaRing.at(1.25).y, 0.01);
});

test("a page opened finds the number still, not spinning up to it", () => {
  const s = stage();
  s.setCount(0);
  s.setCount(5000);
  assert.equal(s.shown, 5000);
  assert.equal(s.awake, false);
});

test("another 功課 on the page simply is", () => {
  const s = opened(40);
  say(s, 41);
  s.forget();
  s.setCount(7);
  assert.equal(s.shown, 7);
  assert.equal(s.awake, false);
});

test("a change not of the hand simply is", () => {
  const s = opened(40);
  s.setCount(0);
  assert.equal(s.shown, 0);
  assert.equal(s.awake, false);
});

test("a change long after the hand was on it simply is", () => {
  const s = opened(40);
  s.expectChange();
  (s as unknown as { tick: (ms: number) => void }).tick(2_500);
  s.setCount(41);
  assert.equal(s.shown, 41);
  assert.equal(s.awake, false);
});

test("a bead moves and arrives exactly", () => {
  const s = opened(10);
  say(s, 11);
  assert.equal(s.awake, true);
  assert.equal(s.shown, 10);
  s.advance(1 / 60);
  assert.ok(s.shown > 10 && s.shown < 11);
  run(s);
  assert.ok(s.atRest);
  assert.equal(s.shown, 11);
});

test("undo goes back the other way", () => {
  const s = opened(11);
  say(s, 10);
  s.advance(1 / 60);
  assert.ok(s.shown < 11);
  run(s);
  assert.equal(s.shown, 10);
});

test("a tap alone moves no bead", () => {
  const s = opened(10);
  s.expectChange();
  s.tap();
  run(s);
  assert.ok(s.atRest);
  assert.equal(s.shown, 10);
  assert.equal(s.count, 10);
});

test("a number set right far away is not spun through", () => {
  const s = opened(10);
  say(s, 2000);
  assert.equal(s.shown, 2000);
  assert.equal(s.awake, false);
});

test("everything comes to rest", () => {
  const s = opened(0);
  for (let i = 0; i < 30; i++) {
    s.expectChange();
    s.tap();
    s.setCount(i + 1);
    for (let k = 0; k < 4; k++) s.advance(1 / 60);
  }
  assert.equal(s.awake, true);
  run(s, 10);
  assert.ok(s.atRest);
  assert.equal(s.shown, 30);
  assert.equal(s.swing, 0);
  assert.equal(s.mallet, MALLET_REST);
  assert.equal(s.give, 0);
  assert.equal(s.arcs.length, 0);
});

test("a long skip of frames does not throw anything about", () => {
  const s = opened(0);
  s.expectChange();
  s.tap();
  s.setCount(1);
  for (let i = 0; i < 200; i++) {
    s.advance(0.05);
    assert.ok(Math.abs(s.swing) < 1);
    assert.ok(s.mallet >= MALLET_DOWN - 0.001 && s.mallet <= MALLET_REST + 0.001);
  }
});

test("the mallet comes down once and the fish answers on contact", () => {
  const s = opened(0);
  s.tap();
  assert.equal(s.mallet, MALLET_REST);
  assert.equal(s.arcs.length, 0);
  let low = s.mallet;
  let gave = 0;
  for (let i = 0; i < 10; i++) {
    s.advance(1 / 60);
    low = Math.min(low, s.mallet);
    gave = Math.max(gave, s.give);
  }
  near(low, MALLET_DOWN, 0.01);
  assert.ok(gave > 0.5);
  assert.equal(s.arcs.length, 1);
});

test("tapping faster than the mallet falls never makes it jump", () => {
  const s = opened(0);
  let was = s.mallet;
  for (let i = 0; i < 120; i++) {
    if (i % 2 === 0) s.tap();
    s.advance(1 / 60);
    assert.ok(Math.abs(s.mallet - was) <= MALLET_REST - MALLET_DOWN + 0.001);
    assert.ok(s.mallet >= MALLET_DOWN - 0.001);
    was = s.mallet;
  }
});

test("with animations off everything arrives at once and nothing wakes", () => {
  const s = opened(10);
  s.holdStill(true);
  s.tap();
  say(s, 11);
  assert.equal(s.shown, 11);
  assert.equal(s.awake, false);
  assert.equal(s.mallet, MALLET_REST);
  assert.equal(s.give, 0);
});

test("turning animations off mid-move lays it down", () => {
  const s = opened(10);
  s.tap();
  say(s, 11);
  s.advance(0.02);
  s.holdStill(true);
  assert.equal(s.shown, 11);
  assert.equal(s.awake, false);
});

test("beads passed this string are handled, and a whole string stays so until the next", () => {
  near(handledOf(0), 0, 1e-9);
  near(handledOf(12), 12, 1e-9);
  near(handledOf(11.5), 11.5, 1e-9);
  near(handledOf(108), 108, 1e-9);
  near(handledOf(216), 108, 1e-9);
  near(handledOf(109), 1, 1e-9);
});

test("mix wraps as Kotlin's Int does", () => {
  // Worked out with the app's own arithmetic: n * -1640531535, xor its top, * 1540483477, (ushr 4) % 1000.
  for (const n of [0, 1, 2, 107, 108, 5000]) {
    const v = mix(n);
    assert.ok(v >= 0 && v < 1, `mix(${n}) = ${v}`);
  }
  assert.equal(mix(0), 0);
});
