const REPO = 'loakapp/loak';
const WORKFLOW = '.github/workflows/build.yml';
// GitHub counts the original run as attempt 1. Manual retries also count toward this cap.
const RETRY_DELAY = [60, 120, 240];
const NO_RUNNER = 'The job was not acquired by Runner of type hosted even after multiple attempts';
const RELEASE_TAG = /^v\d{2}\.([1-9]|1[0-2])\.(0|[1-9]\d?)$/;
const text = new TextEncoder();

function eligible(run) {
	return run.path === WORKFLOW && run.head_repository?.full_name === REPO
		&& run.event === 'push' && run.status === 'completed' && run.conclusion === 'failure'
		&& (run.head_branch === 'main' || RELEASE_TAG.test(run.head_branch))
		&& run.run_attempt >= 1 && run.run_attempt <= RETRY_DELAY.length;
}

async function signed(body, header, secret) {
	if (!secret || !/^sha256=[a-f0-9]{64}$/.test(header)) return false;
	const signature = Uint8Array.from(header.slice(7).match(/../g), hex => parseInt(hex, 16));
	const key = await crypto.subtle.importKey('raw', text.encode(secret),
		{ name: 'HMAC', hash: 'SHA-256' }, false, ['verify']);
	return crypto.subtle.verify('HMAC', key, signature, body);
}

async function github(path, token, body) {
	const response = await fetch(`https://api.github.com${path}`, {
		method: body === undefined ? 'GET' : 'POST',
		headers: {
			Authorization: `Bearer ${token}`,
			Accept: 'application/vnd.github+json',
			'Content-Type': 'application/json',
			'User-Agent': 'loak-macos-retry',
			'X-GitHub-Api-Version': '2022-11-28',
		},
		body: body == null ? undefined : JSON.stringify(body),
	});
	if (!response.ok) throw new Error(`GitHub ${path}: HTTP ${response.status}`);
	if (body !== null) return response.json();
}

function base64url(bytes) {
	return btoa(String.fromCharCode(...bytes)).replaceAll('+', '-').replaceAll('/', '_').replace(/=+$/, '');
}

async function installationToken(env, installation) {
	const pem = env.GITHUB_APP_PRIVATE_KEY.replace(/-----[^-]+-----|\s/g, '');
	const key = await crypto.subtle.importKey('pkcs8', Uint8Array.from(atob(pem), c => c.charCodeAt(0)),
		{ name: 'RSASSA-PKCS1-v1_5', hash: 'SHA-256' }, false, ['sign']);
	const now = Math.floor(Date.now() / 1000);
	const claims = base64url(text.encode(JSON.stringify({ iss: env.GITHUB_APP_ID, iat: now - 60, exp: now + 300 })));
	const header = base64url(text.encode('{"alg":"RS256","typ":"JWT"}'));
	const unsigned = `${header}.${claims}`;
	const signature = await crypto.subtle.sign('RSASSA-PKCS1-v1_5', key, text.encode(unsigned));
	const { token } = await github(`/app/installations/${installation}/access_tokens`,
		`${unsigned}.${base64url(new Uint8Array(signature))}`, {
			repositories: ['loak'], permissions: { actions: 'write', checks: 'read' },
		});
	return token;
}

function tagVersion(tag) {
	const [year, month, release] = tag.slice(1).split('.').map(Number);
	return year * 10000 + month * 100 + release;
}

async function isCurrent(run, api) {
	if (run.head_branch === 'main') {
		const head = await api('/git/ref/heads/main');
		return head.object.sha === run.head_sha;
	}
	const tags = await api('/git/matching-refs/tags/v');
	const tag = tags.find(({ ref }) => ref === `refs/tags/${run.head_branch}`);
	if (!tag || tags.some(({ ref }) => {
		const name = ref.slice('refs/tags/'.length);
		return RELEASE_TAG.test(name) && tagVersion(name) > tagVersion(run.head_branch);
	})) return false;
	const object = tag.object.type === 'tag'
		? (await api(`/git/tags/${tag.object.sha}`)).object : tag.object;
	return object.type === 'commit' && object.sha === run.head_sha;
}

async function rerun({ id, attempt, installation }, env) {
	const token = await installationToken(env, installation);
	const api = (path, body) => github(`/repos/${REPO}${path}`, token, body);
	const path = `/actions/runs/${id}`;
	const run = await api(path);
	if (!eligible(run) || run.run_attempt !== attempt) return;

	const { jobs, total_count } = await api(`${path}/jobs?filter=latest&per_page=100`);
	// Never retry a partial job list or a run that also has a real failure.
	if (jobs.length !== total_count) return;
	const failed = jobs.filter(job => !['success', 'skipped', 'neutral'].includes(job.conclusion));
	if (!failed.length || failed.some(job => !['cancelled', 'failure'].includes(job.conclusion)
		|| job.runner_id !== 0 || job.steps.length !== 0
		|| !job.labels.some(label => /^macos-(latest|\d+(-intel)?)$/.test(label)))) return;

	for (const job of failed) {
		const annotations = await api(`/check-runs/${job.id}/annotations?per_page=100`);
		if (!annotations.some(note => note.annotation_level === 'failure' && note.message === NO_RUNNER)) return;
	}
	if (!(await isCurrent(run, api))) return;
	// Queue redelivery or a manual retry may have advanced the attempt while we inspected it.
	const latest = await api(path);
	if (!eligible(latest) || latest.run_attempt !== attempt) return;
	await api(`${path}/rerun-failed-jobs`, null);
	console.log(`Requeued Build ${id} attempt ${attempt + 1} after macOS runner acquisition failure`);
}

export default {
	async fetch(request, env) {
		if (new URL(request.url).pathname !== '/github') return new Response(null, { status: 404 });
		if (request.method !== 'POST') return new Response(null, { status: 405 });
		const body = await request.arrayBuffer();
		if (!(await signed(body, request.headers.get('X-Hub-Signature-256'), env.GITHUB_WEBHOOK_SECRET))) {
			return new Response(null, { status: 401 });
		}
		if (request.headers.get('X-GitHub-Event') !== 'workflow_run') return new Response(null, { status: 204 });
		const event = JSON.parse(new TextDecoder().decode(body));
		const run = event.workflow_run;
		if (event.action === 'completed' && event.repository?.full_name === REPO
			&& run && eligible(run) && Number.isSafeInteger(run.id) && Number.isSafeInteger(event.installation?.id)) {
			await env.RETRIES.send({ id: run.id, attempt: run.run_attempt, installation: event.installation.id },
				{ delaySeconds: RETRY_DELAY[run.run_attempt - 1] });
		}
		return new Response(null, { status: 204 });
	},

	async queue(batch, env) {
		for (const message of batch.messages) await rerun(message.body, env);
	},
};
