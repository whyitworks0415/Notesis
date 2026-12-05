package com.notesis

/*
 * How an agent writes on a page so it reads well: a skill, in the sense the
 * agents use (Claude Code reads it from ~/.claude/skills; every agent can ask
 * for it with `help writing` or notesis_help "writing"). The guide stays short
 * and points here; this holds the numbers, layouts and the check at the end.
 * It names only commands that exist (a test checks).
 */

/** The skill's name, and the folder Claude Code keeps it in. */
internal const val WRITING_SKILL_NAME = "notesis-writing"

internal val WRITING_SKILL = """
# Writing neatly on Notesis pages

Use this before you put text or handwriting on a handwritten note's page. The aim: what you add reads at a glance, sits in clear
blocks, and looks like a careful person wrote it - not a wall of text, not words scattered over the page.

## 1. Look before you write
- `note read NOTE --pages N --sizes` gives the page's size (a portrait page is usually 1240 wide, 1754 tall) and its text boxes.
- `page image NOTE N` shows what is already there. Find the free space; never write over ink, a picture or a box.
- `text list NOTE --pages N` gives each box's place and size, so you can line up with them.

## 2. Pick the right way to write
- Short notes, labels, answers beside the owner's ink, a few lines: handwriting - `ink write NOTE N "TEXT"`.
  It is real ink in a handwriting font (pen, round or marker), so it sits with the owner's writing and can be erased.
- Longer explanations, lists, tables: a text box - `text add NOTE N "TEXT" --md`, in a handwriting face if it should
  look written: `--font pen` (or round, marker).
- Formulas: a text box with LaTeX - `${'$'}x^2${'$'}` in a line, `${'$'}${'$'}...${'$'}${'$'}` on a line of its own. Handwriting
  takes plain symbols (x², ∫, √, π, ≤, →), good for short ones.
- Diagrams: boxes and arrows with `ink add` paths, labels with `ink write`. Keep them simple and square to the page.

## 3. Size and spacing (page units)
- Margins: 80 from every edge. Nothing closer than 40.
- Handwriting: 36 for body (the default), 48-56 for a title, 28 for a side note. Never under 24.
- Text boxes: 28-32 for body, 40-48 for a heading.
- Line spacing 1.3-1.5 (`--line 1.35`, `text style ... --line 1.4`). Between blocks leave one line's height (about 40-60).
- Line length: at most about 60 % of the page width for body text (`--width 700` on a 1240-wide page). Long lines are hard to follow.
- `ink write` answers with `nextY`: start the next block there, so blocks never overlap.

## 4. Structure
- One idea per block. Lead with a short heading; bullets ("- " or "• ") under it, one fact per line, at most about 7 per list.
- Keep to one column unless the page already has two; then line up with the owner's columns.
- Align left edges: blocks that belong together share the same x.
- Number steps (1. 2. 3.) and keep each step to a line or two.
- Put an answer or note right beside what it is about, not at the bottom of the page.

## 5. Colour and emphasis
- Ink: dark blue or black for body (the default is #1F2A44). One accent - red (#B4441E) or the owner's own - for what must stand out.
- At most two colours besides the body ink. Highlight with `text add ... --md` and ==marks==, or a pale background (`--bg #FFF59D`)
  on one box, not many.
- Bold or underline a few words, never whole paragraphs.

## 6. Languages and symbols
- Korean, English, digits and symbols all come out of the same fonts; mixing them on one line is fine.
- Answer in the language the owner writes in. Keep their terms and abbreviations.
- Write units and symbols properly: 3 cm, 25 %, x², a ≤ b, →, not "x^2" or "<=" in handwriting.

## 7. Check what you wrote
- After writing, look again: `page image NOTE N`. Fix anything that overlaps, runs off the page, or is too small to read.
- Ink you placed badly: `undo` takes the whole last change back; then write it again in the right place.
- A text box that reads badly: `text style NOTE N BOX --size 32 --line 1.4 --width 700` changes its look without retyping it.

## Example: a neat answer under the owner's question
1. `page image NOTE 3` - the question ends around y 620, the right half of the page is empty.
2. `ink write NOTE 3 "풀이" --size 48 --x 80 --y 680` → nextY 760
3. `ink write NOTE 3 "1. 양변을 x로 미분한다\n2. f'(x) = 2x + 3\n3. x = 1을 넣으면 f'(1) = 5" --x 80 --y 760 --width 700`
4. `text add NOTE 3 "${'$'}${'$'}\int_0^1 (2x+3)\,dx = 4${'$'}${'$'}" --md --x 80 --y 1020 --size 32`
5. `page image NOTE 3` to check, then tell the owner what you added and where.
""".trimIndent()

/** The skill as Claude Code reads it: its name and when to use it, then the text. */
internal fun claudeWritingSkill(): String = "---\nname: $WRITING_SKILL_NAME\n" +
    "description: How to write text or handwriting on a Notesis note's page so it is readable, structured and neat. " +
    "Use before any ink write, text add, text edit or text style on a page.\n---\n\n" + WRITING_SKILL + "\n"
