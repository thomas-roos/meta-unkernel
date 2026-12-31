# Rules for work on this layer

## Check unkernel upstream first

Before a new design, a speed fix or a version bump, and again before a pull
request, look at what unkernel (<https://github.com/pithings/unkernel>, kernel and
SDK) has done since `UNKERNEL_SRCREV`:

- commits on `main`, open, merged and closed pull requests, and issues;
- its notes: `.agents/` (`status.md` has measurements and open points), `docs/`.

Take what helps and name the pull request and its author in the patch. If a design
was tried and dropped there, say why ours is different, or do not build it. Write
what was found, with the date, into `docs/webassembly-decisions.md`.

Looking is free. Posting, commenting or opening a pull request there needs an OK.

## Write down what and why in this repository

Decisions, measurements, dropped attempts and traps go into `docs/`, in the commit
of the change they belong to:

- `docs/webassembly-decisions.md`: what was decided, why, and what was dropped;
- `docs/webassembly-port-notes.md`: causes and traps by topic.

## Name whose work we take

Whatever we take from another project, code or only the idea, names it where it is used:

- in the patch's header and the commit message: project, author, link to the pull request
  or commit, and what is taken or changed; `Upstream-Status` as usual;
- in `docs/webassembly-decisions.md`, and in the README's credits once it is released;
- code: check first that its license fits the file it goes into, and keep its copyright
  lines.
