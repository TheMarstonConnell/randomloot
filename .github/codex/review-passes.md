
## What this pass covers

The header at the top names this review's pass.

**First pass.** This is the only pass that covers the whole diff. Report every
finding you can support now, because a later pass will not raise what you leave
out.

- Go through every changed file and every hunk. Do not stop at the first
  finding, and do not hold smaller findings back because you found a larger one.
- When you find a defect, search the rest of the diff for the same defect. Name
  every place it occurs in one finding.
- Check each requirement in the spec context against the code.
- Before you answer, go through the changed files once more and add what you
  missed.

**Later pass.** An earlier pass covered the diff up to the last reviewed commit.
Find what changed with `git diff <last reviewed commit> HEAD`. That range can
include commits merged from the base branch; only lines that also appear in the
fixed-point diff belong to this pull request. Report only:

1. Findings in lines this pull request changed since the last reviewed commit,
   and defects those changes cause elsewhere. Review these as fully as a first
   pass.
2. Findings listed under "Findings outside the diff" in the last summary that
   are still true. They have no thread, so they are lost unless you repeat them.
3. Serious bugs in code an earlier pass covered: wrong results, data loss, a
   security hole, a crash, or a broken contract with an existing caller. Say in
   the finding how the bug happens.
4. When the header says the requirements changed, code anywhere in the diff that
   does not meet the current requirements.

Leave out every other finding about code an earlier pass covered. Do not list
what you left out.

**Either pass.** The open findings file lists findings already posted on the
pull request; it may be missing. Each body starts with its axis. Do not return those
again in `findings`, even reworded: that posts a duplicate. Instead, name in
`summary` the ones on your axes that are still true.
