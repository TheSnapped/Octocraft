"""Remove items and town buildings from Octocraft everywhere they are declared (1830s conversion).

    python tools/remove_content.py --items fighter bomber ... --buildings airfield aircraft_factory ...

Items: the ModItems field (and its name in List.of lists), item model, texture, prop model (train_models/item_*),
lang keys, tag entries, and every building recipe that takes or makes them (the whole recipe goes).
Buildings: the town_building json, its structure template(s), lang keys, and its id in town_level unlock lists.
Java code that still refers to a removed item or building is reported, not edited: fix it by hand.
"""
import argparse, json, os, re, glob, subprocess

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = os.path.join(ROOT, 'src', 'main', 'resources')
ASSETS = os.path.join(RES, 'assets', 'octocraft')
DATA = os.path.join(RES, 'data', 'octocraft')
JAVA = os.path.join(ROOT, 'src', 'main', 'java')
MODITEMS = os.path.join(JAVA, 'dev', 'octocraft', 'registry', 'ModItems.java')


def rm(path):
    if os.path.exists(path):
        r = subprocess.run(['git', 'rm', '-q', '-f', path], cwd=ROOT, capture_output=True)
        if r.returncode and os.path.exists(path):
            os.remove(path)
        return True
    return False


def load(p):
    with open(p, encoding='utf-8') as f:
        return json.load(f)


def save(p, d):
    with open(p, 'w', encoding='utf-8', newline='\n') as f:
        json.dump(d, f, indent=2, ensure_ascii=False)
        f.write('\n')


def items(names):
    ids = {'octocraft:' + n for n in names}
    # ModItems
    s = open(MODITEMS, encoding='utf-8').read()
    consts = []
    for n in names:
        m = re.search(r'\n[^\n]*public static final [^\n]*? (\w+) = [\w.]+\("' + re.escape(n) + r'"[^\n]*', s)
        if m:
            consts.append(m.group(1))
            s = s.replace(m.group(0), '')
    for c in consts:
        s = re.sub(r'\b' + c + r',\s*', '', s)
        s = re.sub(r',\s*' + c + r'\b', '', s)
    open(MODITEMS, 'w', encoding='utf-8', newline='\n').write(s)
    # assets
    for n in names:
        rm(os.path.join(ASSETS, 'models', 'item', n + '.json'))
        rm(os.path.join(ASSETS, 'textures', 'item', n + '.png'))
        rm(os.path.join(ASSETS, 'train_models', 'item_' + n + '.json'))
    idx = os.path.join(ASSETS, 'train_models', 'index.json')
    d = load(idx)
    if any('item_' + n in d for n in names):
        save(idx, {k: v for k, v in d.items() if k[5:] not in names or not k.startswith('item_')})
    # lang
    for lp in glob.glob(os.path.join(ASSETS, 'lang', '*.json')):
        d = load(lp)
        keep = {k: v for k, v in d.items() if not any(k == 'item.octocraft.' + n or k.startswith('item.octocraft.' + n + '.') for n in names)}
        if len(keep) != len(d):
            save(lp, keep)
    # tags
    for tp in glob.glob(os.path.join(DATA, 'tags', '**', '*.json'), recursive=True):
        d = load(tp)
        v = [x for x in d.get('values', []) if (x if isinstance(x, str) else x.get('id')) not in ids]
        if len(v) != len(d.get('values', [])):
            d['values'] = v
            if v:
                save(tp, d)
            else:                                   # empty: delete it and drop "#octocraft:<path>" from parent tags
                rm(tp)
                ref = '#octocraft:' + os.path.relpath(tp, os.path.join(DATA, 'tags', 'item'))[:-5].replace(os.sep, '/')
                for pp in glob.glob(os.path.join(DATA, 'tags', '**', '*.json'), recursive=True):
                    pd = load(pp)
                    if ref in pd.get('values', []):
                        pd['values'] = [x for x in pd['values'] if x != ref]
                        save(pp, pd)
    # building recipes
    for bp in glob.glob(os.path.join(DATA, 'town_building', '*.json')):
        d = load(bp)
        pr = d.get('production')
        if not isinstance(pr, dict) or 'recipes' not in pr:
            continue
        keep = [r for r in pr['recipes'] if not (set(r.get('inputs', {})) | set(r.get('outputs', {}))) & ids]
        if len(keep) != len(pr['recipes']):
            print('  recipes dropped in', os.path.basename(bp), len(pr['recipes']) - len(keep), '(left', len(keep), ')')
            pr['recipes'] = keep
            save(bp, d)
    return consts


def used_structures():
    out = set()
    for bp in glob.glob(os.path.join(DATA, 'town_building', '*.json')):
        b = load(bp)
        if b.get('structure'):
            out.add(b['structure'])
        for v in (b.get('structures') or {}).values():
            out.update(v if isinstance(v, list) else [v])
    return out


def buildings(names):
    for n in names:
        p = os.path.join(DATA, 'town_building', n + '.json')
        if os.path.exists(p):
            st = load(p).get('structure', '')
            rm(p)
            if st.startswith('octocraft:') and st not in used_structures():      # shared templates stay
                rm(os.path.join(DATA, 'structure', *st[len('octocraft:'):].split('/')) + '.nbt')
        for sp in glob.glob(os.path.join(DATA, 'structure', '**', n + '.nbt'), recursive=True):
            rel = 'octocraft:' + os.path.relpath(sp, os.path.join(DATA, 'structure'))[:-4].replace(os.sep, '/')
            if rel not in used_structures():
                rm(sp)
    for lp in glob.glob(os.path.join(ASSETS, 'lang', '*.json')):
        d = load(lp)
        keep = {k: v for k, v in d.items() if not any(k.endswith('.' + n) and 'building' in k for n in names)}
        if len(keep) != len(d):
            save(lp, keep)
    gp = os.path.join(DATA, 'garrison.json')
    if os.path.exists(gp):
        d = load(gp)
        keep = {k: v for k, v in d.items() if k not in names}
        if len(keep) != len(d):
            save(gp, keep)
    for tp in glob.glob(os.path.join(DATA, 'town_level', '*.json')):
        txt = open(tp, encoding='utf-8').read()
        new = txt
        for n in names:
            new = re.sub(r'\s*"(octocraft:)?' + re.escape(n) + r'"\s*,', '', new)
            new = re.sub(r',\s*"(octocraft:)?' + re.escape(n) + r'"', '', new)
        if new != txt:
            open(tp, 'w', encoding='utf-8', newline='\n').write(new)


def report(words):
    pat = re.compile(r'\b(' + '|'.join(map(re.escape, words)) + r')\b')
    for p in glob.glob(os.path.join(JAVA, '**', '*.java'), recursive=True):
        for i, line in enumerate(open(p, encoding='utf-8'), 1):
            if pat.search(line):
                print('  still referenced:', os.path.relpath(p, ROOT) + ':' + str(i), line.strip()[:110])


if __name__ == '__main__':
    ap = argparse.ArgumentParser()
    ap.add_argument('--items', nargs='*', default=[])
    ap.add_argument('--buildings', nargs='*', default=[])
    a = ap.parse_args()
    consts = items(a.items) if a.items else []
    if a.buildings:
        buildings(a.buildings)
    report(consts + ['"' + n + '"' for n in []])
    print('removed', len(a.items), 'items,', len(a.buildings), 'buildings; constants', consts)
