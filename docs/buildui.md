# abk/buildui.yml — a repository's own build form

The app's build page is drawn entirely from **`abk/buildui.yml`** in the selected build
repository. This repository ships one at the root, so a fork inherits the official form without
doing anything. There is no built-in fallback: a repository without the file (or with one that
does not parse) gets an error on the build page instead of a form, and nothing can be
submitted from there.

The build page reads the file from the repository **and branch** chosen in
Settings → Build automation → Build target; changing either re-reads it. To make your own
fork or another repository the build target, keep — or replace — `abk/buildui.yml` there.

## Shape

```yaml
workflow: kernel-custom.yml     # required: the workflow file to dispatch
workflow_id: 1234567            # optional: dispatch by id when listing workflows is not allowed
title: Custom kernel            # optional: card heading (defaults to the workflow name)
description: Build with NyaSU   # optional: one line under the heading
fields:                         # ordered; each one becomes a workflow_dispatch input
  - id: android_version         # required: the input name
    label: Android version      # shown above the control (defaults to id)
    type: select                # text | select | multi | bool  (default text)
    options: [android12, android13, android14]
    default: android12
    required: true
    description: Pick the tree the kernel targets.   # optional hint
  - id: sub_level
    label: Sub level
    type: text
    default: "66"
  - id: clean_build
    label: Clean build
    type: bool
    default: true
  - id: extra_modules
    label: Extra modules
    type: multi
```

## Types

| `type` | Control | Value sent |
|---|---|---|
| `text` | single-line field | the text as typed |
| `multi` | multi-line field | the text, newlines kept |
| `select` | segmented pair/triple, list beyond that | the chosen option's `value` |
| `bool` | switch | `true` / `false` |

Options may be plain (`- android12`) or carry a label:

```yaml
    options:
      - value: sm8650
        label: OnePlus 12 (SM8650)
```

## What dispatch sends

Exactly the declared `id`s — nothing else is added, and `workflow_id` is not sent. Values are
strings, as `workflow_dispatch.inputs` expect. Missing ids use `default`; a `select` without a
default starts on its first option and a `bool` starts on `false`.

## When the file is wrong

The build page shows the reason with **Read again** and **Change build repository** buttons,
and the submit button stays disabled — there is no fallback form.

- **Missing (404)** — "this repository has no abk/buildui.yml"; the page suggests syncing the
  official repository, which carries the file.
- **Unreadable or unparsable** — the page shows the read error or the parser's message (with
  the line number).
- **No repository yet** — before a fork is confirmed the page says a build repository is
  needed.

## Keeping a fork current

Builds dispatch to the repository and branch picked in Settings. After signing in the app
compares the fork with the official repository and offers a sync when upstream has new
commits; the sync prompt lists which of `.github/workflows/kernel-custom.yml`,
`.github/workflows/kernel-source.yml`, `.github/workflows/oneplus-custom.yml` and
`abk/buildui.yml` upstream changed. Syncing is optional: a fork that trails upstream keeps
building with the workflow and form it has.

The reader accepts block maps, block lists, `[inline, lists]`, `{inline: maps}`, quoted
strings, `|` / `>` block scalars and `#` comments. Anchors, aliases, tags and multi-document
files are refused with a line number.
