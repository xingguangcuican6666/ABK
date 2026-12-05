# abk/buildui.yml — a repository's own build form

When the selected build repository has a file at **`abk/buildui.yml`** on the build branch,
the app's build page is drawn from that file instead of the built-in wizard. Without the file
the wizard stays, exactly as before.

The build page reads the file from the repository **and branch** chosen in
Settings → Build automation → Build target; changing either re-reads it.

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

- **Missing (404)** — the wizard is used, no message.
- **Unreadable or unparsable** — the wizard is used and the build page shows the reason plus
  a "Read again" button; submitting is refused until the form and the saved answers agree.

The reader accepts block maps, block lists, `[inline, lists]`, `{inline: maps}`, quoted
strings, `|` / `>` block scalars and `#` comments. Anchors, aliases, tags and multi-document
files are refused with a line number.
