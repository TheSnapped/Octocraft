"""The music of the period: fetches free recordings from Wikimedia Commons, converts them to Minecraft's Ogg Vorbis, and
writes the music part of sounds.json, the names in en_us.json and docs/MUSIC_CREDITS.md.

Only recordings anyone may share are listed: public domain or CC0 (US government bands, Musopen, the players' own
releases, discs out before 1925) and CC BY with the credit it asks for. No share-alike ones, and no discs of 1926 or later
(still protected in the United States, whatever the page says).

    python tools/music.py <folder for the originals>
"""
import json, os, re, subprocess, sys, time, urllib.parse, urllib.request
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ASSETS = os.path.join(ROOT, 'src/main/resources/assets/octocraft')
UA = {'User-Agent': 'octocraft-reference-fetch/1.0'}
# id, name, composer and year, sets, (from, to) seconds or None, performer as credited, file on Commons
P = [
 ('clair_de_lune', 'Clair de lune', 'Claude Debussy, 1890', 'menu peace', None, 'Laurens Goedhart, piano', 'Clair de lune (Claude Debussy) Suite bergamasque.ogg'),
 ('moldau', 'The Moldau', 'Bedřich Smetana, 1874', 'menu peace', (0, 400), 'Musopen Symphony Orchestra', 'Smetana, Má vlast - Vltava - The Moldau.ogg'),
 ('romeo_and_juliet', 'Romeo and Juliet', 'Pyotr Ilyich Tchaikovsky, 1870', 'menu war', (0, 480), 'Musopen', 'Pyotr Ilyich Tchaikovsky - romeo and juliet- overture-fantasy.ogg'),
 ('liebestraum', 'Liebestraum No. 3', 'Franz Liszt, 1850', 'menu peace', None, 'Wilhelm Backhaus, piano (London, 1923)', 'PDP-CH - Wilhelm Backhaus - Liebestraum No. 3 in A-flat major, S.541-3 (Liszt) - Hmv-d788-05754.flac'),
 ('sugar_plum_fairy', 'Dance of the Sugar Plum Fairy', 'Pyotr Ilyich Tchaikovsky, 1892', 'peace', None, None, '?Tchaikovsky Sugar Plum Fairy'),
 ('nocturne', 'Nocturne in E-flat, Op. 9 No. 2', 'Frédéric Chopin, 1832', 'peace', None, 'Frank Lévy, piano', 'Chopin - Nocturne No. 2 in E-flat major, Op. 9 No. 2 (Frank Levy).flac'),
 ('raindrop', 'Raindrop Prelude', 'Frédéric Chopin, 1839', 'peace', None, 'Giorgi Latsabidze, piano', 'Chopin Prelude Op 28 N 15 Giorgi Latsabidze performs.ogg'),
 ('traumerei', 'Träumerei', 'Robert Schumann, 1838', 'peace', None, 'Musopen', 'Robert Schumann - scenes from childhood, op. 15 - vii. dreaming.ogg'),
 ('gymnopedie', 'Gymnopédie No. 1', 'Erik Satie, 1888', 'peace', None, 'Robin Alciatore, piano', 'Erik Satie - gymnopedies - la 1 ere. lent et douloureux.ogg'),
 ('gnossienne', 'Gnossienne No. 1', 'Erik Satie, 1890', 'peace', None, 'La Pianista', 'Satie - Gnossienne 1.ogg'),
 ('morning_mood', 'Morning Mood', 'Edvard Grieg, 1875', 'peace', None, 'Czech National Symphony Orchestra for Musopen', 'Musopen - Morning.ogg'),
 ('new_world_largo', 'Largo from the New World Symphony', 'Antonín Dvořák, 1893', 'peace', (0, 420), 'Musopen', "Antonin Dvorak - symphony no. 9 in e minor 'from the new world', op. 95 - ii. largo.ogg"),
 ('the_swan', 'The Swan', 'Camille Saint-Saëns, 1886', 'peace', None, 'Alisa Weilerstein, cello, and Jason Yoder (the White House, 2009)', "20091104 Alisa Weilerstein and Jason Yoder - Saint Saëns' The Swan.ogg"),
 ('blue_danube', 'The Blue Danube', 'Johann Strauss II, 1866', 'peace', (0, 420), 'United States Marine Band', '"An der schönen, blauen Donau", performed by the US Marine Band.mp3'),
 ('hebrides', 'The Hebrides', 'Felix Mendelssohn, 1830', 'peace', (0, 420), 'Czech National Symphony Orchestra for Musopen', 'Mendelssohn - Hebrides Overture, Op. 26 (Musopen Symphony).flac'),
 ('overture_1812', '1812 Overture', 'Pyotr Ilyich Tchaikovsky, 1880', 'war', (-400, 0), 'United States Marine Band', '1812 Overture - United States Marine Band.opus'),
 ('mountain_king', 'In the Hall of the Mountain King', 'Edvard Grieg, 1875', 'war', None, 'Czech National Symphony Orchestra for Musopen', 'Musopen - In the Hall Of The Mountain King.ogg'),
 ('mars', 'Mars, the Bringer of War', 'Gustav Holst, 1914', 'war', None, 'United States Air Force Heritage of America Band', 'Holst- mars.ogg'),
 # songs of the Great War, from the discs of the time
 ('abide_with_me', 'Abide with Me', 'W. H. Monk and H. F. Lyte, 1861', 'peace war', None, 'Alma Gluck and Louise Homer (1913)', 'ia:78_abide-with-me_alma-gluck-louise-homer-h.-f.-lyte-wm.-h.-monk_gbia0012688a'),
 ('home_fires', 'Keep the Home Fires Burning', 'Ivor Novello, 1914', 'peace war', None, 'John McCormack (1917)', 'ia:78_keep-the-home-fires-burning-til-the-boys-come-home_john-mccormack-lena-guilbert_gbia0010539a'),
 ('tipperary', "It's a Long Way to Tipperary", 'Jack Judge, 1912', 'war', None, 'John McCormack (1914)', "John McCormack - It's A Long Way To Tipperary.opus"),
 ('pack_up_your_troubles', 'Pack Up Your Troubles', 'Felix Powell, 1915', 'war', None, 'Edward Hamilton and chorus (1916)', 'ia:loc-jukebox-21028-pack-up-your-troubles-in-your-old-kit-bag-and-smile-smile-sm'),
 ('roses_of_picardy', 'Roses of Picardy', 'Haydn Wood, 1916', 'peace war', None, 'John McCormack (1919)', 'ia:78_roses-of-picardy_john-mccormack-fred-e.-weatherly-haydn-wood_gbia0010959a'),
]
OLD_DISC = 5                                                        # the last five: shellac, its hiss and rumble taken down a little


def get(url):
    for t in range(12):
        try:
            return urllib.request.urlopen(urllib.request.Request(url, headers=UA), timeout=180).read()
        except Exception as e:
            print('   again:', e, flush=True); time.sleep(150)
    raise SystemExit('no answer: ' + url)


def api(**k):
    for t in range(10):
        d = json.loads(get('https://commons.wikimedia.org/w/api.php?' + urllib.parse.urlencode(dict(k, format='json'))))
        if 'error' not in d: return d
        time.sleep(15)
    raise SystemExit(str(d))


def seconds(path):
    return float(subprocess.run(['ffprobe', '-v', 'error', '-show_entries', 'format=duration', '-of', 'csv=p=0', path], capture_output=True, text=True, check=True).stdout)


def main(raw):
    os.makedirs(raw, exist_ok=True)
    out = os.path.join(ASSETS, 'sounds/music'); os.makedirs(out, exist_ok=True)
    rows, sets, names = [], {'menu': [], 'peace': [], 'war': []}, {}
    for id, name, by, where, cut, who, title in P:
        if title[0] == '?':
            hits = [x['title'][5:] for x in api(action='query', list='search', srsearch=title[1:] + ' filetype:audio', srnamespace=6, srlimit=10)['query']['search']]
            hits = [h for h in hits if 'ISRC' in h]
            print('  found', hits, flush=True)
            if not hits: continue
            title = hits[0]
        if title.startswith('ia:'):
            item = title[3:]
            files = [f for f in json.loads(get('https://archive.org/metadata/' + item))['files'] if f['name'].lower().endswith(('.flac', '.mp3'))]
            f = min(files, key=lambda f: not f['name'].lower().endswith('.flac'))
            title = f['name']
            info = {'url': 'https://archive.org/download/' + item + '/' + urllib.parse.quote(f['name']), 'descriptionurl': 'https://archive.org/details/' + item,
                    'extmetadata': {'LicenseShortName': {'value': 'Public domain'}}}                    # a disc out before 1925
            page = {'imageinfo': [info]}
        else: page = next(iter(api(action='query', titles='File:' + title, prop='imageinfo', iiprop='url|extmetadata', iiextmetadatafilter='LicenseShortName|Artist')['query']['pages'].values()))
        if 'imageinfo' not in page: raise SystemExit('not there: ' + title)
        info = page['imageinfo'][0]
        lic = info['extmetadata']['LicenseShortName']['value']
        if 'SA' in lic or 'NC' in lic: raise SystemExit(title + ': ' + lic)
        who = who or re.sub('<[^>]+>', '', info['extmetadata']['Artist']['value']).strip()
        src = os.path.join(raw, id + os.path.splitext(title)[1])
        if not os.path.exists(src):
            data = get(info['url'])
            with open(src, 'wb') as f: f.write(data)
            time.sleep(25)
        n = seconds(src); a, b = (0, n) if cut is None else (max(0, n + cut[0]) if cut[0] < 0 else cut[0], n if cut[1] <= 0 else min(n, cut[1]))
        dst = os.path.join(out, id + '.ogg')
        fl = ['highpass=f=90,lowpass=f=6500,afftdn=nr=10:nf=-32'] if id in [x[0] for x in P[-OLD_DISC:]] else []
        fl += ['loudnorm=I=-21:TP=-2:LRA=14']
        if a > 0: fl.append('afade=t=in:d=3')
        if b < n - 1: fl.append('afade=t=out:st=%.1f:d=8' % (b - a - 8))
        subprocess.run(['ffmpeg', '-v', 'error', '-y', '-ss', str(a), '-t', str(b - a), '-i', src, '-vn', '-map_metadata', '-1', '-af', ','.join(fl), '-ar', '44100', '-ac', '2', '-c:a', 'libvorbis', '-q:a', '2', dst], check=True)
        print('%-18s %4d s %5.1f MB  %s' % (id, seconds(dst), os.path.getsize(dst) / 1e6, lic), flush=True)
        for w in where.split(): sets[w].append(id)
        names['music.octocraft.' + id] = name; names['music.octocraft.' + id + '.by'] = by
        rows.append((name, by, who, lic, info['descriptionurl'], cut is not None))
    p = os.path.join(ASSETS, 'sounds.json')
    s = json.load(open(p, encoding='utf8'))
    for w, ids in sets.items(): s['music.' + w] = {'sounds': [{'name': 'octocraft:music/' + i, 'stream': True} for i in ids]}
    json.dump(s, open(p, 'w', encoding='utf8', newline='\n'), indent=2, ensure_ascii=False)
    p = os.path.join(ASSETS, 'lang/en_us.json')
    s = json.load(open(p, encoding='utf8')); s.update(names)
    json.dump(s, open(p, 'w', encoding='utf8', newline='\n'), indent=2, ensure_ascii=False)
    with open(os.path.join(ROOT, 'docs/MUSIC_CREDITS.md'), 'w', encoding='utf8', newline='\n') as f:
        f.write('# Music credits\n\nEvery recording is free to share: in the public domain, or under the licence named. The pieces are out of copyright in the United States;\nRoses of Picardy stays protected in Britain and the European Union until the end of 2029 (Haydn Wood died in 1959). All were evened out in loudness and converted\n'
                'to Ogg Vorbis for the game; those marked "shortened" were also cut and faded. Made by `tools/music.py`.\n\n| Piece | Composer | Played by | Licence | Source |\n|---|---|---|---|---|\n')
        for name, by, who, lic, url, cut in rows:
            f.write('| %s%s | %s | %s | %s | [%s](%s) |\n' % (name, ' (shortened)' if cut else '', by, who.replace('\n', ' '), lic, 'Internet Archive' if 'archive.org' in url else 'Wikimedia Commons', url))
    print('done', {k: len(v) for k, v in sets.items()})


main(sys.argv[1])
