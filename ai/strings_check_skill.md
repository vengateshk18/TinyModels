---
name: check-strings
description: Check that every text in the app is translated, correct and really used, compared with origin's default branch (main or master). Finds missing, extra, outdated, untranslated and wrong-language strings, broken placeholders and plurals, unused strings and text written straight into the code, and ends with a READY / READY WITH NOTES / NOT READY verdict. Use when asked to "check the strings", "check translations", "strings check", or before a release or pull request that adds or changes text.
---

# Check the strings against origin

**Goal:** answer one question with proof: *will people in all eight languages see correct text everywhere?*

**Read only.** Do not edit strings, commit or push unless the user asks for the fixes. Report problems first.

## The rules in this app

| Rule | Detail |
|---|---|
| **Languages** | English in `values`, plus `de`, `es`, `fr`, `hi`, `ja`, `ru`, `ta`. The script reads the folders, so a new language is found by itself. |
| **Files** | Seven files per language, such as `strings_chats.xml`. A string must be in the file with the **same name** in every language. |
| **Every new string** | Goes into all eight languages in the same commit. A missing one fails CI. |
| **Not translated** | Brand names, font names, language names and format-only strings get `translatable="false"` and stay only in `values`. |
| **Placeholders** | `%1$s`, `%2$d` must be the same in every language. Their order may change. |
| **English only on purpose** | Dev Notes text, sent prompts, log lines, test tags and names of animations. These are not findings. |

## Step 1: Run the script

It compares with the point where the branch left origin, and includes edits that are not committed yet. It changes nothing.

```bash
git fetch -q origin; python3 -I - <<'PY'
import glob, os, re, subprocess, xml.etree.ElementTree as E
from collections import defaultdict
RES = 'app/src/main/res/'
git = lambda *a: subprocess.run(['git', *a], capture_output=True, text=True).stdout
base = git('symbolic-ref', '--short', 'refs/remotes/origin/HEAD').strip()
split = git('merge-base', base, 'HEAD').strip()
print('branch', git('branch', '--show-current').strip(), '| base', base, '| split at', split[:7])

def show(title, rows, limit=40):
    rows = list(rows); print(f'\n== {title}: {len(rows)}')
    for r in rows[:limit]: print('  ', r)
    if len(rows) > limit: print('   ... and', len(rows) - limit, 'more')

def read(text, where, broken, twice=None):
    out = {}
    try: root = E.fromstring(text)
    except E.ParseError as e: broken.append(f'{where}: {e}'); return out
    for n in root:
        if n.tag not in ('string', 'plurals', 'string-array'): continue
        body = lambda x: ''.join(x.itertext())
        val = {'': body(n)} if n.tag == 'string' else {(i.get('quantity') or str(k)): body(i) for k, i in enumerate(n)}
        if n.get('name') in out and twice is not None: twice.append(f"{n.get('name')} in {where}")
        out[n.get('name')] = dict(kind=n.tag, val=val, file=os.path.basename(where), fixed=n.get('translatable') == 'false', raw=E.tostring(n, encoding='unicode'))
    return out

broken, twice = [], []
langs = sorted(os.path.basename(d)[7:] for d in glob.glob(RES + 'values-*') if glob.glob(d + '/strings*.xml'))
now, old = {}, {}
for l in [''] + langs:
    d = RES + ('values-' + l if l else 'values') + '/'; now[l] = {}; old[l] = {}
    for f in sorted(glob.glob(d + 'strings*.xml')):
        for k, v in read(open(f, encoding='utf-8').read(), f, broken, twice).items():
            if k in now[l]: twice.append(f"{k} in {now[l][k]['file']} and {v['file']} ({l or 'en'})")
            now[l][k] = v
    for f in git('ls-tree', '--name-only', split, d).split():
        if '/strings' in f: old[l].update(read(git('show', f'{split}:{f}'), f, []))
en, was = now[''], old['']
need = {k for k, v in en.items() if not v['fixed']}
print(f'{len(en)} English strings, {len(need)} to translate into {len(langs)} languages: {" ".join(langs)}')

show('Files that are not valid XML', broken)
show('Same name twice', twice)
show('MISSING translations', (f'{k}: {" ".join(m)}' for k in sorted(need) if (m := [l for l in langs if k not in now[l]])))
show('Extra translations with no English text', (f'{k} ({l})' for l in langs for k in sorted(now[l]) if k not in en))
needless = {k: [l for l in langs if k in now[l]] for k in sorted(en) if en[k]['fixed'] and any(k in now[l] for l in langs)}
show('Copied into other languages although marked translatable="false", new on this branch', (f'{k}: {" ".join(v)}' for k, v in needless.items() if any(k not in old[l] for l in v)))
print('   already on origin:', len([k for k, v in needless.items() if all(k in old[l] for l in v)]))
show('In a different file than the English text', (f"{k} ({l}): {now[l][k]['file']} instead of {en[k]['file']}" for l in langs for k in sorted(now[l]) if k in en and now[l][k]['file'] != en[k]['file']))

marks = lambda t: sorted(m for m in re.findall(r'%(?:\d+\$)?[-+ 0,#]*\d*(?:\.\d+)?[sdfcx]', t.replace('%%', '')))
bad, empty, quote = [], [], []
for l in [''] + langs:
    for k, v in now[l].items():
        if k not in en: continue
        want = {tuple(marks(t)) for t in en[k]['val'].values()}
        for q, t in v['val'].items():
            if not t.strip(): empty.append(f'{k} ({l or "en"})')
            if re.search(r"(?<!\\)'", t) and not t.strip().startswith('"'): quote.append(f"{k} ({l or 'en'}): {t[:60]}")
            # "1 file" may leave the number out in the singular forms.
            if l and tuple(marks(t)) not in want and not (v['kind'] == 'plurals' and q in ('zero', 'one', 'two')): bad.append(f"{k} ({l}{' ' + q if q else ''}): {marks(t)} but English has {sorted(want)}")
        if any(len(marks(t)) > 1 and re.search(r'%[sd]', t.replace('%%', '')) for t in v['val'].values()): bad.append(f'{k} ({l or "en"}): several placeholders need numbers, such as %1$s')
show('PLACEHOLDERS that differ', bad)
show("Apostrophe without a backslash (write \\' or ’)", quote)
show('Empty text', empty)

forms = {'ru': {'one', 'few', 'many', 'other'}, 'ja': {'other'}}
show('PLURALS without a form the language needs', (f"{k} ({l}): needs {' '.join(sorted(miss))}" for l in langs for k, v in now[l].items() if v['kind'] == 'plurals' and (miss := forms.get(l, {'one', 'other'}) - set(v['val']))))

script = {'ta': r'[\u0B80-\u0BFF]', 'hi': r'[\u0900-\u097F]', 'ru': r'[\u0400-\u04FF]', 'ja': r'[\u3040-\u30FF\u4E00-\u9FFF]'}
plain = lambda t: re.sub(r'%(?:\d+\$)?[-+ 0,#]*\d*(?:\.\d+)?[sdfcx]|\\n|<[^>]+>', ' ', t)
same, wrong = defaultdict(list), []
for l in langs:
    for k in sorted(need & now[l].keys()):
        a, b = ' '.join(en[k]['val'].values()), ' '.join(now[l][k]['val'].values())
        words = re.findall(r'[A-Za-z]{2,}', plain(a))
        if a == b and len(words) > 1 and not a.startswith('http'): same[k].append(l)
        for m, r in script.items():
            if m != l and re.search(r, b) and not re.search(r, a): wrong.append(f'{k} ({l}) has letters of {m}')
        # Short forms such as GPU or MB are the same everywhere, so only real words count.
        if l in script and a != b and re.search(r'\b[A-Za-z]?[a-z]{3,}', plain(b)) and not re.search(script[l], b): wrong.append(f'{k} ({l}) has no {l} letters: {b[:60]}')
show('Same as English in some language (fine for names, else not translated)', (f'{k}: {" ".join(v)} | {" ".join(en[k]["val"].values())[:70]}' for k, v in sorted(same.items())))
show('Letters of the wrong language', wrong)

polite = {'de': r'(?<=[a-zäöüß,] )(?:Sie|Ihnen|Ihr|Ihre[mnrs]?)\b', 'es': r'(?i)\bustedes?\b|\busted\b', 'fr': r'(?i)\b(?:tu|toi|tes)\b|\bton (?:mod|t[ée]l|appar|chat|msg|message)', 'ru': r'(?i)(?<![а-яё])(?:ты|тебя|тебе|тво[йяюеёи]\w*)(?![а-яё])'}
show('Other polite form than the rest of the app (look at each one)', (f"{'NEW ' if k not in old[l] else ''}{k} ({l}): {' '.join(v['val'].values())[:110]}" for l, r in polite.items() if l in now for k, v in sorted(now[l].items()) if re.search(r, ' '.join(v['val'].values()))))

changed = [k for k in sorted(need & was.keys()) if en[k]['val'] != was[k]['val']]
show('OUTDATED: English changed on this branch, translation did not', (f'{k}: {" ".join(m)} | was "{" ".join(was[k]["val"].values())[:60]}" now "{" ".join(en[k]["val"].values())[:60]}"' for k in changed if (m := [l for l in langs if k in now[l] and k in old[l] and now[l][k]['val'] == old[l][k]['val']])))
print(f'\n== On this branch: {len(en.keys() - was.keys())} added, {len(changed)} changed, {len(was.keys() - en.keys())} removed')

long = []
for l in langs:
    for k in need & now[l].keys():
        a, b = en[k]['val'].get(''), now[l][k]['val'].get('')
        if a and b and k not in was and len(a) <= 18 and len(b) > max(22, 2 * len(a)): long.append(f'{k} ({l}): "{a}" -> "{b}"')
show('New short labels that get much longer (may be cut off, look at the screen)', sorted(long), 25)

code = {f: open(f, encoding='utf-8').read() for d in ('app/src', 'llama-engine/src') for f in glob.glob(d + '/**/*', recursive=True) if f.endswith(('.kt', '.java', '.xml')) and '/values' not in f and '/test/' not in f.replace('androidTest', 'test') and '/llama.cpp/' not in f}
used = set(re.findall(r'R\.(?:string|plurals|array)\.(\w+)|@(?:string|plurals)/(\w+)', '\n'.join(code.values()) + '\n'.join(open(f, encoding='utf-8').read() for f in glob.glob('app/src/*/res/values*/*.xml'))))
used = {a or b for a, b in used}
unused = sorted(en.keys() - used)
show('NOT USED, added on this branch', (k for k in unused if k not in was))
print(f'\n== Not used, already on origin: {len([k for k in unused if k in was])} (list them only when asked)')
show('Used in code but not defined', (k for k in sorted(used - en.keys()) if not k.startswith(('abc_', 'mtrl_', 'm3c_', 'm3_')) and k not in read('<r/>', '', []) and not any(f'name="{k}"' in open(f, encoding='utf-8').read() for f in glob.glob('app/src/*/res/values*/*.xml')) and f'"{k}"' not in open('app/build.gradle.kts').read()))

hard = []
seen = re.compile(r'(?:\bText\(\s*(?:text\s*=\s*)?|contentDescription\s*=\s*|stateDescription\s*=\s*|onClickLabel\s*=\s*|makeText\([^,()]+,\s*|showSnackbar\(\s*(?:message\s*=\s*)?|setContent(?:Title|Text)\(\s*|placeholder\s*=\s*\{\s*Text\(\s*)"((?:[^"\\]|\\.)*)"')
new_lines = defaultdict(set)
for f in [x for x in code if x.endswith('.kt') and '/main/' in x]:
    if 'Preview' in os.path.basename(f): continue
    for m in seen.finditer(code[f]):
        words = re.sub(r'\$\{[^}]*\}|\$\w+|\\.', ' ', m.group(1))
        if not re.search(r'[^\W\d_]{2,}', words) or m.group(1).count('{') != m.group(1).count('}'): continue
        before = code[f][:m.start()]; fun = before.rfind('\nprivate fun ') if before.rfind('\nprivate fun ') > before.rfind('\nfun ') else before.rfind('\nfun ')
        if '@Preview' in before[max(0, before.rfind('\n}\n')):]: continue
        line = before.count('\n') + 1 + m.group(0)[:m.group(0).find('"')].count('\n')
        fresh = m.group(1) not in git('show', f'{split}:{f}')
        hard.append((not fresh, f"{'NEW ' if fresh else ''}{f.split('tinymodels/')[-1]}:{line} \"{m.group(1)[:70]}\""))
show('TEXT WRITTEN IN THE CODE that people can see', (t for _, t in sorted(hard)))
PY
```

## Step 2: Run lint and the string tests

```bash
./gradlew --continue :app:lintDebug :app:testDebugUnitTest --tests '*StringResource*' --tests '*Copy*' --tests '*OnboardingContentTest' -Pandroid.experimental.disableJdkImageTransform=true 2>&1 | grep -E 'FAILED|BUILD|^e: '
python3 -I - <<'PY'
import xml.etree.ElementTree as E
from collections import Counter
ids = {'MissingTranslation', 'ExtraTranslation', 'StringFormatInvalid', 'StringFormatMatches', 'StringFormatCount', 'StringEscaping', 'ImpliedQuantity', 'MissingQuantity', 'UnusedQuantity', 'Typos', 'HardcodedText', 'SetTextI18n', 'DuplicateDefinition', 'Untranslatable'}
c = Counter()
for i in E.parse('app/build/reports/lint-results-debug.xml').getroot():
    if i.get('id') not in ids: continue
    c[i.get('id'), i.get('severity')] += 1; l = i.find('location')
    if i.get('severity') in ('Error', 'Fatal') or i.get('id') in ('Typos', 'ImpliedQuantity', 'StringFormatCount'): print(i.get('severity'), i.get('id'), l.get('file').split('/res/')[-1], l.get('line'), i.get('message')[:140])
print(dict(c))
PY
```

- Any lint **error** here also fails CI.
- `MissingQuantity` for Spanish and French asks for a `many` form, used only for numbers like 1,000,000. That is a note, not a failure.
- A `Typos` warning can be a correct word lint does not know. Read it before you report it.

## Step 3: Read the new text

The script cannot judge meaning. For every string this branch added or changed, read the English and each translation:

- **Meaning:** same message, same tone. Warnings and privacy promises must say exactly the same.
- **English:** short and simple, with no spelling mistakes.
- **Same words for the same thing:** compare with the older strings in that language, for example how "model", "chat" or "download" was translated before.
- **Polite form:** German uses *du*, French uses *vous*, Spanish uses *tú*, Russian uses *вы*. Keep it that way. Prompts people send to the model may say *tu*.
- **Names stay as they are:** TinyModels, Tiny, Hugging Face, arXiv, GitHub, GGUF, Wi-Fi.
- **True:** the text must match what the app really does now.

You are not a native speaker of every language. Say which translations you are unsure about.

## How to read the results

| Result | What it means |
|---|---|
| Missing, extra, broken XML, twice, placeholders, used but not defined | **NOT READY.** The build fails, CI fails or the app can crash. |
| Plurals without a needed form, wrong letters, outdated, empty, apostrophes | **NOT READY** when this branch added it: people see wrong text. |
| Text written in the code | **NOT READY** when marked `NEW`. Older ones are notes. |
| Same as English, other polite form | Look at each one. Fine for names and words that are the same in both languages. |
| Not used | A note. Before suggesting to delete one, search for its name in the whole project. |
| Much longer | A note: say which screen to look at. |

## The report

Use simple English and exactly these parts. Write "None" instead of leaving a part out. Link each claim to its file and line.

1. **Verdict** in one line, first: **READY**, **READY WITH NOTES** or **NOT READY**, and why.
2. **Numbers:** strings, languages, added, changed and removed on this branch.
3. **Must fix:** one row per problem, with the string, the language, what is wrong and the exact text to use.
4. **Notes:** everything else worth knowing, most important first.
5. **Already on origin:** older problems, kept apart from the new ones.
6. **Not checked:** what was not run, and translations you are unsure about.
7. **What to do next:** only real actions.

If the user asks for the fixes: change all eight languages together, keep the file and order, use `\'` for apostrophes and `&amp;` for `&`, then run steps 1 and 2 again.
