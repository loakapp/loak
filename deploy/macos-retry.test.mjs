import assert from 'node:assert/strict';
import { test } from 'node:test';
import worker from './macos-retry.mjs';

const repo = { full_name: 'loakapp/loak' };
const run = {
	id: 42, run_attempt: 1, path: '.github/workflows/build.yml', head_repository: repo,
	event: 'push', status: 'completed', conclusion: 'failure', head_branch: 'main', head_sha: 'abc',
};
const cancelled = { id: 21, conclusion: 'cancelled', labels: ['macos-26'], runner_id: 0, steps: [] };
const succeeded = { id: 22, conclusion: 'success' };
const annotation = {
	annotation_level: 'failure',
	message: 'The job was not acquired by Runner of type hosted even after multiple attempts',
};

async function deliver(changes = {}, { invalid = false, event = 'workflow_run' } = {}) {
	const body = JSON.stringify({
		action: 'completed', repository: repo, workflow_run: { ...run, ...changes }, installation: { id: 7 },
	});
	const text = new TextEncoder();
	const key = await crypto.subtle.importKey('raw', text.encode('test secret'),
		{ name: 'HMAC', hash: 'SHA-256' }, false, ['sign']);
	const signature = await crypto.subtle.sign('HMAC', key, text.encode(body));
	const request = new Request('https://worker.example/github', {
		method: 'POST', body: invalid ? `${body} ` : body,
		headers: { 'X-GitHub-Event': event, 'X-Hub-Signature-256': `sha256=${Buffer.from(signature).toString('hex')}` },
	});
	const messages = [];
	const response = await worker.fetch(request, {
		GITHUB_WEBHOOK_SECRET: 'test secret', RETRIES: { send: (...args) => messages.push(args) },
	});
	return { status: response.status, messages };
}

test('requires a valid signature; accepts signed pings without queueing work', async () => {
	assert.deepEqual(await deliver({}, { invalid: true }), { status: 401, messages: [] });
	assert.deepEqual(await deliver({}, { event: 'ping' }), { status: 204, messages: [] });
});

test('only queues failed pushes of Build to main or a stable tag, at most three times', async () => {
	for (const [attempt, delaySeconds] of [[1, 60], [2, 120], [3, 240]]) {
		assert.deepEqual(await deliver({ run_attempt: attempt, head_branch: 'v26.12.5' }), {
			status: 204, messages: [[{ id: 42, attempt, installation: 7 }, { delaySeconds }]],
		});
	}
	for (const changes of [{ run_attempt: 4 }, { conclusion: 'cancelled' }, { conclusion: 'success' },
		{ head_branch: 'feature' }, { event: 'pull_request' }, { path: '.github/workflows/web.yml' },
		{ head_repository: { full_name: 'other/loak' } }]) {
		assert.deepEqual(await deliver(changes), { status: 204, messages: [] });
	}
});

const { privateKey, publicKey } = await crypto.subtle.generateKey({
	name: 'RSASSA-PKCS1-v1_5', modulusLength: 2048,
	publicExponent: Uint8Array.of(1, 0, 1), hash: 'SHA-256',
}, true, ['sign', 'verify']);
const env = {
	GITHUB_APP_ID: '19',
	GITHUB_APP_PRIVATE_KEY: `-----BEGIN PRIVATE KEY-----\n${Buffer.from(await crypto.subtle.exportKey('pkcs8', privateKey)).toString('base64')}\n-----END PRIVATE KEY-----`,
};

async function consume(t, {
	current = run, after = current, jobs = [succeeded, cancelled], total = jobs.length,
	notes = [annotation], head = run.head_sha, tags = [],
} = {}) {
	let reads = 0;
	let reruns = 0;
	t.mock.method(globalThis, 'fetch', async (url, options) => {
		if (url === 'https://api.github.com/app/installations/7/access_tokens') {
			const [header, claims, signature] = options.headers.Authorization.slice(7).split('.');
			assert.equal(JSON.parse(Buffer.from(claims, 'base64url')).iss, env.GITHUB_APP_ID);
			assert(await crypto.subtle.verify('RSASSA-PKCS1-v1_5', publicKey,
				Buffer.from(signature, 'base64url'), new TextEncoder().encode(`${header}.${claims}`)));
			assert.deepEqual(JSON.parse(options.body), {
				repositories: ['loak'], permissions: { actions: 'write', checks: 'read' },
			});
			return Response.json({ token: 'installation-token' }, { status: 201 });
		}
		const prefix = 'https://api.github.com/repos/loakapp/loak';
		assert(url.startsWith(`${prefix}/`));
		assert.equal(options.headers.Authorization, 'Bearer installation-token');
		const path = url.slice(prefix.length);
		switch (path) {
			case '/actions/runs/42': return Response.json(reads++ ? after : current);
			case '/actions/runs/42/jobs?filter=latest&per_page=100':
				return Response.json({ total_count: total, jobs });
			case '/check-runs/21/annotations?per_page=100': return Response.json(notes);
			case '/git/ref/heads/main': return Response.json({ object: { sha: head } });
			case '/git/matching-refs/tags/v': return Response.json(tags);
			case '/git/tags/tag-object':
				return Response.json({ object: { type: 'commit', sha: run.head_sha } });
			case '/actions/runs/42/rerun-failed-jobs':
				assert.equal(options.method, 'POST');
				assert.equal(options.body, undefined);
				reruns++;
				return new Response(null, { status: 201 });
			default: assert.fail(`Unexpected request: ${path}`);
		}
	});
	try {
		await worker.queue({ messages: [{ body: { id: 42, attempt: 1, installation: 7 } }] }, env);
		return reruns;
	} finally {
		t.mock.restoreAll();
	}
}

test('reruns only failed jobs after confirmed hosted macOS acquisition failure', async t => {
	assert.equal(await consume(t), 1);
	for (const options of [
		{ notes: [] },
		{ notes: [{ ...annotation, annotation_level: 'warning' }] },
		{ jobs: [cancelled, { ...succeeded, conclusion: 'failure', labels: ['macos-26'], runner_id: 123 }] },
		{ jobs: [{ ...cancelled, steps: [{ name: 'Set up job' }] }] },
		{ jobs: [{ ...cancelled, labels: ['ubuntu-latest'] }] },
		{ jobs: [succeeded] },
		{ total: 101 },
	]) assert.equal(await consume(t, options), 0);
});

test('ignores a newer attempt, an in-flight manual retry and a superseded main SHA', async t => {
	assert.equal(await consume(t, { current: { ...run, run_attempt: 2 } }), 0);
	assert.equal(await consume(t, { after: { ...run, status: 'queued' } }), 0);
	assert.equal(await consume(t, { head: 'newer' }), 0);
});

test('checks annotated release tags and ignores removed, moved or older tags', async t => {
	const current = { ...run, head_branch: 'v26.12.9' };
	const tag = { ref: 'refs/tags/v26.12.9', object: { type: 'tag', sha: 'tag-object' } };
	assert.equal(await consume(t, { current, tags: [tag] }), 1);
	assert.equal(await consume(t, { current }), 0);
	assert.equal(await consume(t, { current, tags: [{ ...tag, object: { type: 'commit', sha: 'moved' } }] }), 0);
	assert.equal(await consume(t, { current, tags: [tag, { ref: 'refs/tags/v26.12.10' }] }), 0);
});
