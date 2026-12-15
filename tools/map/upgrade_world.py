"""Upgrade a big Earth map (a split .zip of an older world) to 1.21.1 in batches, several servers side by side.

Each batch of regions is unpacked to a fast scratch drive, upgraded there with NeoForge's own --forceUpgrade, checked
(every chunk still there, readable and at the new data version) and moved to the finished world. Stop it any time and
run it again: regions already finished are skipped. The archive is only read.

usage: python upgrade_world.py <archive glob> <finished world dir> <scratch dir> [--workers 3] [--batch 150] [--limit N]
Needs the launch files of one earlier ./gradlew runServer (build/moddev) and, in the scratch dir, classpath.txt: the
project's runtime class path without the mod itself, one path a line (sourceSets.main.runtimeClasspath).
A file named STOP in the scratch dir makes it finish the batches in hand and quit.
"""
import argparse, bisect, glob, gzip, io, os, queue, random, shutil, struct, subprocess, sys, threading, time, zipfile, zlib
import nbtlib

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
VERSION = 3955                                   # 1.21.1
LOW_PRIORITY = 0x00004000                        # BELOW_NORMAL_PRIORITY_CLASS
lock = threading.Lock()


class Split(io.RawIOBase):
    """the parts of a split archive read as one file"""
    def __init__(self, pattern):
        self.files = sorted(glob.glob(pattern))
        self.off = [0]
        for f in self.files: self.off.append(self.off[-1] + os.path.getsize(f))
        self.h = [open(f, 'rb') for f in self.files]
        self.p = 0
    def seekable(self): return True
    def readable(self): return True
    def tell(self): return self.p
    def seek(self, o, w=0):
        self.p = o if w == 0 else self.p + o if w == 1 else self.off[-1] + o
        return self.p
    def readinto(self, b):
        if self.p >= self.off[-1]: return 0
        i = bisect.bisect_right(self.off, self.p) - 1
        self.h[i].seek(self.p - self.off[i])
        d = self.h[i].read(min(len(b), self.off[i + 1] - self.p))
        b[:len(d)] = d
        self.p += len(d)
        return len(d)


def log(s):
    with lock: print(time.strftime('%H:%M:%S'), s, flush=True)


def chunks(path):
    """{slot: (sector, sectors)} of a region file"""
    with open(path, 'rb') as f: h = f.read(4096)
    out = {}
    for i in range(len(h) // 4):
        v = struct.unpack('>I', h[i * 4:i * 4 + 4])[0]
        if v: out[i] = (v >> 8, v & 255)
    return out


def check(old, new):
    """why the upgraded region is wrong, or None"""
    a, b = chunks(old) if isinstance(old, str) else old, chunks(new)
    if set(a) - set(b): return f'{len(set(a) - set(b))} chunks missing'
    with open(new, 'rb') as f:
        for i, (sec, _) in b.items():
            f.seek(sec * 4096)
            n, kind = struct.unpack('>IB', f.read(5))
            if kind & 128: continue                # kept in its own .mcc file
            raw = f.read(n - 1)
            d = zlib.decompress(raw) if kind == 2 else gzip.decompress(raw) if kind == 1 else raw
            k = d.find(b'\x03\x00\x0bDataVersion')
            if k < 0 or struct.unpack('>i', d[k + 14:k + 18])[0] != VERSION: return f'chunk {i} not upgraded'
    return None


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('archive'); ap.add_argument('out'); ap.add_argument('scratch')
    ap.add_argument('--workers', type=int, default=3); ap.add_argument('--batch', type=int, default=150)
    ap.add_argument('--limit', type=int, default=0); ap.add_argument('--heap', default='3G')
    a = ap.parse_args()
    region = os.path.join(a.out, 'region')
    os.makedirs(region, exist_ok=True); os.makedirs(a.scratch, exist_ok=True)
    z = zipfile.ZipFile(io.BufferedReader(Split(a.archive), 1 << 20))
    zlock = threading.Lock()
    level = next(i for i in z.infolist() if i.filename.endswith('/level.dat'))
    if not os.path.exists(os.path.join(a.out, 'level.dat')):
        open(os.path.join(a.out, 'level.dat'), 'wb').write(z.read(level))
    # the working copies spawn far away, so the land the server makes round its spawn never touches the map
    nbt = nbtlib.File.parse(io.BytesIO(gzip.decompress(z.read(level))))
    nbt['Data']['SpawnX'] = nbt['Data']['SpawnZ'] = nbtlib.Int(2_000_000)
    nbt['Data'].pop('Player', None)
    buf = io.BytesIO(); nbt.write(buf); away = gzip.compress(buf.getvalue())

    todo = [i for i in z.infolist() if i.filename.endswith('.mca')]
    total = len(todo)
    todo = [i for i in todo if not os.path.exists(os.path.join(region, os.path.basename(i.filename)))]
    todo.sort(key=lambda i: i.header_offset)
    if a.limit: todo = todo[:a.limit]
    log(f'{total} regions, {len(todo)} to do, {a.workers} workers')
    q = queue.Queue()
    for k in range(0, len(todo), a.batch): q.put(todo[k:k + a.batch])
    state = {'done': total - len(todo) if not a.limit else 0, 'bytes': 0, 'bad': 0}
    left = sum(i.file_size for i in todo); t0 = time.time()
    moddev = os.path.join(ROOT, 'build', 'moddev')
    cp = os.pathsep.join(open(os.path.join(a.scratch, 'classpath.txt')).read().split('\n')).strip(os.pathsep)

    def work(w):
        d = os.path.join(a.scratch, f'w{w}')
        os.makedirs(d, exist_ok=True)
        vm = open(os.path.join(moddev, 'serverRunVmArgs.txt')).read().replace('-Xmx10G', '-Xmx' + a.heap)
        for f in ('serverLegacyClasspath.txt', 'serverLog4j2.xml'):     # own copies: a Gradle run may rewrite them
            shutil.copy(os.path.join(moddev, f), d)
            vm = vm.replace(os.path.join(moddev, f).replace('\\', '\\\\'), os.path.join(d, f).replace('\\', '\\\\'))
        open(os.path.join(d, 'vm.txt'), 'w').write(vm)
        prog = open(os.path.join(moddev, 'serverRunProgramArgs.txt')).read().split('# User Supplied')[0]
        open(os.path.join(d, 'prog.txt'), 'w').write(prog + '\n--nogui\n--forceUpgrade\n--world\nbatch\n')
        open(os.path.join(d, 'server.properties'), 'w').write(
            f'server-ip=127.0.0.1\nserver-port={25701 + w}\nview-distance=2\nsimulation-distance=2\nmax-tick-time=-1\nlevel-name=batch\n')
        world = os.path.join(d, 'batch')
        while not os.path.exists(os.path.join(a.scratch, 'STOP')):
            try: items = q.get_nowait()
            except queue.Empty: return
            while shutil.disk_usage(a.scratch).free < 20e9 or shutil.disk_usage(a.out).free < 20e9:
                log(f'worker {w}: waiting, less than 20 GB free'); time.sleep(120)
            shutil.rmtree(world, ignore_errors=True)
            os.makedirs(os.path.join(world, 'region'))
            open(os.path.join(world, 'level.dat'), 'wb').write(away)
            before = {}
            for i in items:
                name = os.path.basename(i.filename); p = os.path.join(world, 'region', name)
                with zlock: data = z.read(i)                    # checks the archive's CRC too
                open(p, 'wb').write(data)
                before[name] = chunks(p)
            with open(os.path.join(d, 'run.log'), 'w') as out:
                subprocess.run(['java', '-cp', cp, '@vm.txt'] + args(os.path.join(d, 'prog.txt')),
                               cwd=d, input=b'stop\n', stdout=out, stderr=subprocess.STDOUT, creationflags=LOW_PRIORITY)
            for i in items:
                name = os.path.basename(i.filename); p = os.path.join(world, 'region', name)
                try: why = check(before[name], p)
                except Exception as e: why = repr(e)
                if why:
                    log(f'BAD {name}: {why}')
                    with lock: state['bad'] += 1
                    continue
                dst = os.path.join(region, name)
                shutil.copyfile(p, dst + '.part'); os.replace(dst + '.part', dst)
                for m in glob.glob(os.path.join(world, 'region', '*.mcc')): log('big chunk file ' + m)
                with lock: state['done'] += 1; state['bytes'] += i.file_size
            el = time.time() - t0; b = state['bytes']
            log(f'{state["done"]}/{total} regions, {b / 1e9:.1f} of {left / 1e9:.1f} GB, {b / el / 1e6:.1f} MB/s, '
                f'{(left - b) / max(1, b / el) / 3600:.1f} h left, {state["bad"]} bad')
            shutil.rmtree(world, ignore_errors=True)

    ts = [threading.Thread(target=work, args=(w,)) for w in range(a.workers)]
    for t in ts: t.start()
    for t in ts: t.join()
    log(f'finished: {state["done"]}/{total}, {state["bad"]} bad')


def args(path):
    return [l.strip() for l in open(path) if l.strip() and not l.startswith('#')]


if __name__ == '__main__':
    main()
