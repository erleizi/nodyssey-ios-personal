import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { runInNewContext } from 'node:vm';

// Execute the production inline loader, not a rewritten copy of its behavior.
const source = readFileSync(new URL('../../ui/src/commonMain/kotlin/io/github/nodyssey/ui/login/TurnstileWidget.kt', import.meta.url), 'utf8');
const template = source.match(/return """([\s\S]*?)"""\.trimIndent\(\)/)?.[1];
assert.ok(template, 'Production widget template must exist');
const inline = template.match(/<script>([\s\S]*?)<\/script>/)?.[1];
assert.ok(inline, 'Production inline loader must exist');
assert.ok(template.indexOf('<div id="w">') < template.indexOf('<script src='), 'Mount node must precede the async script');
assert.ok(template.includes('onerror="nsTurnstileError(\'loader-error\')"'), 'External script failures must be reported');

function host({ renderFails = false, resetFails = false } = {}) {
  const messages = [];
  const timers = [];
  let callbacks;
  const context = {
    __nsBridge: { post: (kind, value) => messages.push([kind, value]) },
    setTimeout: (callback, millis) => {
      const timer = { callback, millis, active: true };
      timers.push(timer);
      return timer;
    },
    clearTimeout: timer => { if (timer) timer.active = false; },
    turnstile: {
      render: (selector, options) => {
        assert.equal(selector, '#w');
        if (renderFails) throw Error('synthetic-render-failure');
        callbacks = options;
      },
      reset: () => { if (resetFails) throw Error('synthetic-reset-failure'); },
    },
  };
  runInNewContext(inline, context);
  return { context, messages, timers, callbacks: () => callbacks };
}

{
  const h = host();
  assert.equal(h.timers[0].millis, 30000);
  h.timers[0].callback();
  assert.deepEqual(h.messages, [['error', 'loader-timeout']]);
  assert.equal(h.timers[0].active, false);
}
{
  const h = host();
  h.context.nsTurnstileError('loader-error');
  assert.deepEqual(h.messages, [['error', 'loader-error']]);
  assert.equal(h.timers[0].active, false);
}
{
  const h = host();
  h.context.nsTurnstileReady();
  assert.equal(h.timers[0].active, false, 'Do not time out a loaded widget while a human solves it');
  assert.deepEqual(h.messages, [], 'Loading alone must never verify the user');
  h.callbacks().callback('synthetic-token');
  h.callbacks()['expired-callback']();
  h.callbacks()['timeout-callback']();
  h.callbacks()['error-callback']('synthetic-error');
  assert.deepEqual(h.messages, [['token', 'synthetic-token'], ['expired', ''], ['expired', ''], ['error', 'synthetic-error']]);
}
{
  const h = host();
  const api = h.context.turnstile;
  delete h.context.turnstile;
  h.context.nsTurnstileReset();
  assert.deepEqual(h.messages, [], 'A reset before api.js loads must not invalidate a fresh widget');
  h.context.turnstile = api;
  h.context.nsTurnstileReady();
  h.callbacks().callback('synthetic-token');
  assert.deepEqual(h.messages, [['token', 'synthetic-token']]);
}
for (const failures of [{ renderFails: true }, { resetFails: true }]) {
  const h = host(failures);
  h.context.nsTurnstileReady();
  if (failures.resetFails) h.context.nsTurnstileReset();
  assert.equal(h.messages.length, 1);
  assert.equal(h.messages[0][0], 'error');
}
console.log('PASS: production Turnstile loader timeout, error, ready, token, expiry, and reset behavior');
