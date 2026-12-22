const crypto = require('crypto');
const fs = require('fs');

const REVIEWERS = {
  codex: {
    marker: '<!-- codex-two-axis-review -->',
    axes: ['standards', 'spec'],
  },
  minimalism: {
    marker: '<!-- codex-minimalism-review -->',
    axes: ['minimalism'],
  },
};

// Everything below the header line is model output and is never parsed.
const HEADER_LINE = 3;
const REVIEWED = /^Reviewed ([0-9a-f]{40}) for requirements ([0-9a-f]{16}): /;

function summaryHeader({ kind, head, requirements }) {
  return `${REVIEWERS[kind].marker}\n## ${kind} review\n\n` +
    `Reviewed ${head} for requirements ${requirements}: `;
}

function parseSummary(body) {
  const match = REVIEWED.exec(body.split('\n')[HEADER_LINE] || '');
  return match && { head: match[1], requirements: match[2] };
}

// Hashes the spec exactly as the reviewers were given it.
function requirementsFingerprint(dir) {
  const hash = crypto.createHash('sha256');
  for (const file of ['pr.md', 'issues.md']) hash.update(fs.readFileSync(`${dir}/${file}`));
  return hash.digest('hex').slice(0, 16);
}

async function fetchSummaries({ github, context }) {
  const comments = await github.paginate(github.rest.issues.listComments, {
    ...context.repo, issue_number: context.payload.pull_request.number, per_page: 100,
  });
  return Object.fromEntries(Object.entries(REVIEWERS).map(([kind, { marker }]) =>
    [kind, comments.find((c) =>
      c.user?.type === 'Bot' &&
      c.user.login === 'github-actions[bot]' &&
      c.body?.includes(marker)
    )]));
}

module.exports = {
  REVIEWERS, summaryHeader, parseSummary, requirementsFingerprint, fetchSummaries,
};
