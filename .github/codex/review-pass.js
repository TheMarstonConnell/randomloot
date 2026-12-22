const { spawnSync } = require('child_process');
const fs = require('fs');
const {
  MARKERS, findSummary, parseSummary, requirementsFingerprint,
} = require('./summaries.js');

const isAncestor = (ancestor, head) =>
  spawnSync('git', ['merge-base', '--is-ancestor', ancestor, head]).status === 0;

// Each review tracks its own last reviewed commit, so one that was cancelled
// or failed still gets its first pass.
module.exports = async ({ github, context, core }) => {
  const dir = process.env.CTX_DIR;
  const head = context.payload.pull_request.head.sha;
  const requirements = requirementsFingerprint(dir);

  for (const kind of Object.keys(MARKERS)) {
    const summary = await findSummary({ github, context, kind });
    const last = summary && parseSummary(summary.body);
    const changed = last && last.requirements !== requirements;
    let pass = 'first';
    // Nothing new since the last review means someone re-ran the workflow to
    // get a full one.
    if (last && isAncestor(last.head, head) && (last.head !== head || changed)) {
      const file = `${dir}/last-${kind}-summary.md`;
      fs.writeFileSync(file, summary.body);
      pass = `later; last reviewed commit ${last.head}; ` +
        `requirements changed since then: ${changed ? 'yes' : 'no'}; ` +
        `last summary: ${file}`;
    }
    core.info(`${kind} pass: ${pass}`);
    core.setOutput(kind, pass);
  }
};
