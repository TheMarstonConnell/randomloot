const { spawnSync } = require('child_process');
const fs = require('fs');
const { fetchSummaries, parseSummary, requirementsFingerprint } = require('./summaries.js');

const isAncestor = (ancestor, head) =>
  spawnSync('git', ['merge-base', '--is-ancestor', ancestor, head]).status === 0;

// Each review tracks its own last reviewed commit, so one that was cancelled
// or failed still gets its first pass.
module.exports = async ({ github, context, core }) => {
  const dir = process.env.CTX_DIR;
  const head = context.payload.pull_request.head.sha;
  const requirements = requirementsFingerprint(dir);

  const summaries = await fetchSummaries({ github, context });
  for (const [kind, summary] of Object.entries(summaries)) {
    const last = summary && parseSummary(summary.body);
    let pass = 'first';
    // The same head again means someone re-ran the workflow to get a full
    // review.
    if (last && last.head !== head && isAncestor(last.head, head)) {
      const file = `${dir}/last-${kind}-summary.md`;
      fs.writeFileSync(file, summary.body);
      pass = `later; last reviewed commit ${last.head}; ` +
        `requirements changed since then: ${last.requirements === requirements ? 'no' : 'yes'}; ` +
        `last summary: ${file}`;
    }
    core.info(`${kind} pass: ${pass}`);
    core.setOutput(kind, pass);
  }
};
