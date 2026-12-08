"""Animated sample clips of the vehicles (the exported models, animated the way the game does it: wheels turn by
distance / radius, horses' legs swing in a trot with a 2.6 m stride).

    python tools/render_anim.py <out dir>

Writes train_arrival.mp4 (a goods train braking to a stop at a station), horse_wagon.mp4 (a wagon pulls up at a
depot, is unloaded, turns round and drives off) and truck_convoy.mp4 (a convoy of trucks driving past).
Needs ffmpeg on the PATH.
"""
import json
import math
import os
import shutil
import subprocess
import sys
from multiprocessing import Pool

import numpy as np

import render_trains as R
import trains

FPS = 20
STRIDE = 2.6


def load(name):
    with open(os.path.join(R.MODELS, name + ".json")) as f:
        d = json.load(f)
    return d, [(q["m"], np.array(q["v"], float).reshape(4, 3), np.array(q["uv"], float).reshape(4, 2), q.get("g")) for q in d["quads"]]


def animate(quads, travel):
    out = []
    for m, v, uv, g in quads:
        if g:
            kind, px, py, val = g
            v = v.copy()
            if kind == "p":                                # a ship's screw turns about the shaft
                a = travel * val
                c, s = math.cos(a), math.sin(a)
                y, z = v[:, 1] - py, v[:, 2].copy()
                v[:, 1] = py + y * c - z * s
                v[:, 2] = y * s + z * c
            else:
                a = -travel / max(0.05, val) if kind == "w" else math.sin(travel * 2 * math.pi / STRIDE + val) * 0.45
                c, s = math.cos(a), math.sin(a)
                x, y = v[:, 0] - px, v[:, 1] - py
                v[:, 0] = px + x * c - y * s
                v[:, 1] = py + x * s + y * c
        out.append((m, v, uv))
    return out


def box(x0, y0, z0, x1, y1, z1, mat):
    return R.box_quads(None, x0, y0, z0, x1, y1, z1, mat)


def smoke_puffs(puffs):
    q = []
    for x, y, z, r, dark in puffs:
        q += box(x - r, y - r, z - r, x + r, y + r, z + r, "smoke_dark" if dark else "smoke")
    return q


def ease_stop(t, T, v0):
    """distance after t seconds braking evenly from v0 to rest in T seconds"""
    t = min(t, T)
    return v0 * t - v0 * t * t / (2 * T)


# ---------------------------------------------------------------- clips

def train_frame(i):
    t = i / FPS
    names = ["loco_central_european", "loco_central_european_tender", "wagon_covered", "wagon_open_coal", "wagon_tank", "brake_van"]
    models = [load(n) for n in names]
    v0, T = 9.0, 6.0                                  # braking from 9 m/s (~32 km/h) to a stand in 6 s
    head = 14 - ease_stop(6.0, T, v0) + ease_stop(t, T, v0)   # the engine stops with its front at x = 14
    quads, x, travel = [], head, ease_stop(t, T, v0)
    for d, q in models:
        L = d["length"]
        quads += R.placed(animate(q, travel), x - L / 2)
        x -= L
    # smoke: puffs leave the chimney while moving and drift up and back
    idx = json.load(open(os.path.join(R.MODELS, "index.json")))
    cx, cy = idx[names[0]]["chimney"]
    puffs = []
    for k in range(0, i + 1, 2):
        tk = k / FPS
        speed = max(0.0, v0 * (1 - tk / T))
        age = t - tk
        if age > 3.0:
            continue
        hk = 14 - ease_stop(6.0, T, v0) + ease_stop(tk, T, v0)
        ox = hk - idx[names[0]]["length"] / 2 + cx
        r = 0.25 + age * 0.35 * (0.4 + speed / v0)
        puffs.append((ox - age * 0.8, cy + 0.3 + age * (1.2 + speed * 0.1), 0.3 * math.sin(k), r, age < 0.6))
    quads += smoke_puffs(puffs)
    quads += R.track_quads(150, 0)
    quads += R.ballast(150, 0)
    quads += box(-75, -1.31, 2.5, 75, -0.31, 14, "grass")
    quads += box(-75, -1.31, -14, 75, -0.31, -2.5, "grass")
    # the station: a platform and a goods shed beside the line
    quads += box(-10, -0.31, 2.8, 22, 0.6, 6.5, "bed_wood")
    quads += box(-6, 0.6, 6.5, 18, 5.2, 12.5, "depot_wall")
    quads += box(-6.6, 5.2, 4.6, 18.6, 5.6, 13.0, "depot_roof")
    frame = [(-62, -1.3, -14), (34, -1.3, 14), (-62, 9, -14), (34, 9, 14)]
    return R.render(quads, yaw=-1.25, pitch=0.32, ppb=11, ss=2, frame=frame)


def wagon_frame(i):
    t = i / FPS
    # phases: arrive braking (0-3 s), stand and unload (3-4.6), turn round (4.6-6.4), drive off (6.4-9)
    d_empty, q_empty = load("horse_wagon")
    d_load, q_load = load("horse_wagon_loaded")
    L = d_empty["length"]
    v0, T = 2.6, 3.0
    stop_x = 6.0 - L / 2                              # centre where the horses' noses reach x = 6
    if t < T:
        cx = stop_x - ease_stop(T, T, v0) + ease_stop(t, T, v0)
        yaw, travel = 0.0, ease_stop(t, T, v0)
    elif t < 4.6:
        cx, yaw, travel = stop_x, 0.0, ease_stop(T, T, v0)
    elif t < 6.4:
        u = (t - 4.6) / 1.8
        s = u * u * (3 - 2 * u)
        cx, yaw = stop_x, math.pi * s
        travel = ease_stop(T, T, v0) + s * 3.2        # the horses step round
    else:
        a = 0.9
        dt = t - 6.4
        d = min(0.5 * a * dt * dt, 2.6 * dt)
        cx, yaw = stop_x - d, math.pi
        travel = ease_stop(T, T, v0) + 3.2 + d
    q = q_load if t < 3.8 else q_empty                # the load is taken in at the depot
    quads = R.placed(animate(q, travel), cx, 0.0, yaw)
    seat = d_empty["seat"]
    _, dq = R.load("driver_central_european")
    sx, sz = seat[0] * math.cos(yaw) - seat[2] * math.sin(yaw), seat[0] * math.sin(yaw) + seat[2] * math.cos(yaw)
    quads += R.placed(dq, cx + sx, sz, yaw, seat[1])
    # depot: building at the end of the road, door facing the wagon
    quads += box(9, 0, -5, 16, 4.2, 5, "depot_wall")
    quads += box(8.6, 4.2, -5.5, 16.4, 4.6, 5.5, "depot_roof")
    quads += box(8.95, 0, -1.0, 9.0, 2.4, 1.0, "wagon_door")
    quads += box(-22, -0.3, -2.0, 9, 0.0, 2.0, "road_dirt")
    quads += box(-22, -0.3, -9, 17, 0.0, -2.0, "grass")
    quads += box(-22, -0.3, 2.0, 17, 0.0, 9, "grass")
    quads += box(1.0, -0.3, -4.5, 9, 0.0, 4.5, "road_dirt")   # turning space in front of the depot
    frame = [(-16, -0.3, -7), (17, -0.3, 7), (-16, 5, -7), (17, 5, 7)]
    return R.render(quads, yaw=-2.05, pitch=0.4, ppb=28, ss=2, frame=frame)


def truck_frame(i):
    t = i / FPS
    d, q = load("truck_central_european")
    _, dq = R.load("driver_central_european")
    L = d["length"]
    seat = d["seat"]
    speed = 7.0
    quads = []
    for k in range(3):
        cx = -24 + speed * t - k * (L + 5)
        travel = speed * t
        quads += R.placed(animate(q, travel), cx)
        quads += R.placed(dq, cx + seat[0], seat[2], 0.0, seat[1])
    quads += box(-40, -0.3, -2.4, 40, 0.0, 2.4, "road_dirt")
    quads += box(-40, -0.3, -10, 40, 0.0, -2.4, "grass")
    quads += box(-40, -0.3, 2.4, 40, 0.0, 10, "grass")
    frame = [(-22, -0.3, -6), (22, -0.3, 6), (-22, 4.5, -6), (22, 4.5, 6)]
    return R.render(quads, yaw=-1.25, pitch=0.3, ppb=22, ss=2, frame=frame)


# ---------------------------------------------------------------- the run round (same moves as vehicle/RunAround.java)

RA_NAMES = ["loco_central_european", "loco_central_european_tender", "wagon_covered", "wagon_open_coal", "brake_van"]
RA_IDX = json.load(open(os.path.join(R.MODELS, "index.json")))
RA_LEN = [RA_IDX[n]["length"] for n in RA_NAMES]
RA_T, RA_G, RA_LOCO = sum(RA_LEN), RA_LEN[0] + RA_LEN[1], RA_LEN[0]
RA_STOP = 20.0                    # where the engine's front stops
RA_Q = 4.5                        # the loop, beside the line
TPM, CROSS, STAND, PAUSE, AFTER = 8, 10, 30, 30, 60
ARRIVE_T, ARRIVE_V = 5.0, 7.0     # braking in: seconds, m/s


def _route():
    L = RA_STOP
    A, B, C = L - RA_G + CROSS, L - RA_G, L - RA_T
    D = C - CROSS
    return [(L + 40, 0), (A, 0), (B, RA_Q), (C, RA_Q), (D, 0), (D - 80, 0)]


def _on(r, u):
    for i in range(1, len(r)):
        l = math.hypot(r[i][0] - r[i - 1][0], r[i][1] - r[i - 1][1])
        if u <= l or i == len(r) - 1:
            t = 0 if l == 0 else u / l
            return (r[i - 1][0] + (r[i][0] - r[i - 1][0]) * t, r[i - 1][1] + (r[i][1] - r[i - 1][1]) * t)
        u -= l
    return r[-1]


def _moves():
    r = _route()
    u0, u1 = 40.0, 30.0
    u2 = sum(math.hypot(r[i][0] - r[i - 1][0], r[i][1] - r[i - 1][1]) for i in range(1, 5)) + 2
    D = RA_STOP - RA_T - CROSS
    t = STAND
    m1 = (t, t + max(60, (u0 - u1) * TPM), u0, u1); t = m1[1] + PAUSE
    m2 = (t, t + max(60, (u2 - u1) * TPM), u1, u2); t = m2[1] + PAUSE
    m3 = (t, t + max(80, 12 * TPM), D - 2, RA_STOP - RA_T); t = m3[1]
    return r, m1, m2, m3, t + AFTER


def _ease(x):
    x = max(0.0, min(1.0, x))
    return x * x * (3 - 2 * x)


def ra_poses(sec):
    """(nose, tail) points (x, z) of each unit at clip time sec; and the phase"""
    r, m1, m2, m3, end = _moves()
    arrive = ARRIVE_T
    ticks = (sec - arrive) * 20
    poses = []
    if sec < arrive:                                   # braking in, engine first
        F = RA_STOP - ease_stop(ARRIVE_T, ARRIVE_T, ARRIVE_V) + ease_stop(sec, ARRIVE_T, ARRIVE_V)
        c = F
        for l in RA_LEN:
            poses.append(((c, 0), (c - l, 0)))
            c -= l
        return poses
    # wagons stand
    c = RA_STOP - RA_G
    rest = []
    for l in RA_LEN[2:]:
        rest.append(((c, 0), (c - l, 0)))
        c -= l
    if ticks < end:
        parts = [(0, RA_LOCO), (RA_LOCO, RA_G - RA_LOCO)]
        if ticks < m2[1]:
            u = (m1[2] + (m1[3] - m1[2]) * _ease((ticks - m1[0]) / (m1[1] - m1[0]))) if ticks < m2[0] else \
                (m2[2] + (m2[3] - m2[2]) * _ease((ticks - m2[0]) / (m2[1] - m2[0])))
            eng = [(_on(r, u + a), _on(r, u + a + l)) for a, l in parts]
        else:
            d = m3[2] + (m3[3] - m3[2]) * _ease((ticks - m3[0]) / (m3[1] - m3[0]))
            eng = [((d - a, 0), (d - a - l, 0)) for a, l in parts]
        return eng + rest
    # away tender first: everything moves to -x together, the engine still facing +x
    dep = (ticks - end) / 20
    s = 0.5 * 0.35 * dep * dep
    eng = [((RA_STOP - RA_T - s, 0), (RA_STOP - RA_T - RA_LOCO - s, 0)),
           ((RA_STOP - RA_T - RA_LOCO - s, 0), (RA_STOP - RA_T - RA_G - s, 0))]
    return eng + [((a[0] - s, 0), (b[0] - s, 0)) for a, b in rest]


RA_SECONDS = ARRIVE_T + _moves()[4] / 20 + 7.0


def _ra_track():
    q = []
    q += R.track_quads(200, -40, 0) + R.ballast(200, -40, 0)
    r = _route()
    pts = [r[1], r[2], r[3], r[4]]
    for (x1, z1), (x2, z2) in zip(pts, pts[1:]):
        L = math.hypot(x2 - x1, z2 - z1)
        yaw = math.atan2(z2 - z1, x2 - x1)
        q += R.track_quads(L + 1.2, (x1 + x2) / 2, (z1 + z2) / 2, yaw) + R.ballast(L + 1.2, (x1 + x2) / 2, (z1 + z2) / 2, yaw)
    return q


RA_STATIC = None
RA_TRAVEL = None


def _ra_static():
    """the scene and every unit's distance run (for the wheels) for all frames, computed once per process"""
    global RA_STATIC, RA_TRAVEL
    if RA_STATIC is not None:
        return
    q = _ra_track()
    q += box(-140, -1.31, -16, 60, -0.31, -2.5, "grass")
    q += box(-140, -1.31, 2.5, 60, -0.31, 20, "grass")
    q += box(-60, -0.31, 7.3, 25, 0.6, 10.5, "bed_wood")                   # platform beyond the loop
    q += box(-48, 0.6, 10.5, 8, 5.2, 17, "depot_wall")                     # goods shed
    q += box(-48.6, 5.2, 9.6, 8.6, 5.6, 18, "depot_roof")
    RA_STATIC = q
    n = int(RA_SECONDS * FPS) + 1
    RA_TRAVEL = []
    prev, tr = None, [0.0] * len(RA_LEN)
    for i in range(n):
        p = ra_poses(i / FPS)
        if prev is not None:
            for k in range(len(RA_LEN)):
                (ax, az), _ = p[k]
                (bx, bz), _ = prev[k]
                (nx, nz), (tx, tz) = p[k]
                fx, fz = nx - tx, nz - tz
                fl = math.hypot(fx, fz) or 1
                tr[k] += ((ax - bx) * fx + (az - bz) * fz) / fl
        RA_TRAVEL.append(list(tr))
        prev = p


def runaround_frame(i):
    _ra_static()
    t = i / FPS
    poses = ra_poses(t)
    models = [load(n) for n in RA_NAMES]
    quads = list(RA_STATIC)
    for k, ((nose, tail), (d, q)) in enumerate(zip(poses, models)):
        cx, cz = (nose[0] + tail[0]) / 2, (nose[1] + tail[1]) / 2
        yaw = math.atan2(nose[1] - tail[1], nose[0] - tail[0])
        quads += R.placed(animate(q, RA_TRAVEL[i][k]), cx, cz, yaw)
    # smoke: puffs from the chimney for the last 3 s, faster when working
    ch = RA_IDX[RA_NAMES[0]]["chimney"]
    puffs = []
    for k in range(max(0, i - 3 * FPS), i + 1, 2):
        (nose, tail) = ra_poses(k / FPS)[0]
        yaw = math.atan2(nose[1] - tail[1], nose[0] - tail[0])
        cx = (nose[0] + tail[0]) / 2 + math.cos(yaw) * ch[0]
        cz = (nose[1] + tail[1]) / 2 + math.sin(yaw) * ch[0]
        age = (i - k) / FPS
        work = abs(RA_TRAVEL[min(k + 1, len(RA_TRAVEL) - 1)][0] - RA_TRAVEL[k][0]) * FPS
        r = 0.25 + age * 0.3 * (0.5 + min(1.0, work / 3))
        puffs.append((cx - age * 0.6, ch[1] + 0.3 + age * (0.9 + work * 0.15), cz + 0.3 * math.sin(k), r, age < 0.5))
    quads += smoke_puffs(puffs)
    frame = [(-75, -1.3, -6), (38, -1.3, 16), (-75, 8, -6), (38, 8, 16)]
    return R.render(quads, yaw=-1.3, pitch=0.5, ppb=8, ss=2, frame=frame)


# ---------------------------------------------------------------- a ship comes in to the quay

SHIP = "ship_anglo_american"
SHIP_V0, SHIP_BRAKE, SHIP_SECONDS = 4.5, 14.0, 20.0


def ship_x(t):
    return -ease_stop(SHIP_BRAKE, SHIP_BRAKE, SHIP_V0) + ease_stop(t, SHIP_BRAKE, SHIP_V0)


def rolled(quads, roll, pitch):
    out = []
    cr, sr, cp, sp = math.cos(roll), math.sin(roll), math.cos(pitch), math.sin(pitch)
    for m, v, uv in quads:
        v = v.copy()
        y, z = v[:, 1].copy(), v[:, 2].copy()
        v[:, 1], v[:, 2] = y * cr - z * sr, y * sr + z * cr
        x, y = v[:, 0].copy(), v[:, 1].copy()
        v[:, 0], v[:, 1] = x * cp - y * sp, x * sp + y * cp
        out.append((m, v, uv))
    return out


def ship_frame(i):
    t = i / FPS
    d, q = load(SHIP)
    L, B = d["length"], RA_IDX[SHIP]["width"]
    cx = ship_x(t)
    speed = max(0.0, SHIP_V0 * (1 - t / SHIP_BRAKE))
    roll = math.radians(math.sin(t * 0.9) * 1.3 + math.sin(t * 2.2) * 0.4)
    pitch = math.radians(math.sin(t * 0.62) * 0.35)
    quads = R.placed(rolled(animate(q, cx), roll, pitch), cx)
    # bow wave and wake: white water where she pushes it aside, a trail astern
    if speed > 0.2:
        k = speed / SHIP_V0
        for side in (1, -1):
            for j in range(7):                            # the bow wave, hugging the entrance
                xl = L / 2 - 3 - j * 3.2
                u = min(1.0, max(0.0, (xl / (L / 2) - 0.3) / 0.7))
                hb = B / 2 * (1 - u ** 2.0) ** 0.8
                w = (0.5 + 0.9 * k) * (1 - j / 9)
                quads += box(cx + xl - 1.7, -0.05, side * (hb + 0.1), cx + xl + 1.5, 0.12 + 0.3 * k * (1 - j / 7),
                             side * (hb + 0.1 + w), "foam")
            for j in range(9):                            # the wake: patches spreading and thinning astern
                xa = cx - L / 2 - 2 - j * 5.0
                spread = (1.5 + j * 1.3) * k
                wob = math.sin(j * 1.7 + t * 2.0) * 0.6
                quads += box(xa - 2.0, -0.04, side * (spread * 0.3) + wob, xa + 2.0, 0.03, side * spread + wob, "foam")
    # funnel smoke
    ch = RA_IDX[SHIP]["chimney"]
    puffs = []
    for k in range(max(0, i - 4 * FPS), i + 1, 3):
        tk = k / FPS
        age = t - tk
        sx = ship_x(tk) + ch[0]
        puffs.append((sx - age * 1.2, ch[1] + 0.6 + age * 1.1, 0.6 * math.sin(k), 0.8 + age * 0.55, age < 0.7))
    quads += smoke_puffs(puffs)
    # the sea, the quay, a shed
    quads += box(-200, -6, -60, 140, 0.0, B / 2 + 3.5, "sea")
    quads += box(-200, -6, B / 2 + 3.5, 140, 1.6, B / 2 + 22, "ship_bulwark")
    quads += box(-60, 1.6, B / 2 + 9, 40, 9.0, B / 2 + 21, "depot_wall")
    quads += box(-61, 9.0, B / 2 + 8, 41, 9.6, B / 2 + 22, "depot_roof")
    frame = [(-150, -1, -20), (90, -1, 30), (-150, 30, -20), (90, 30, 30)]
    return R.render(quads, yaw=-0.95, pitch=0.42, ppb=4.5, ss=2, frame=frame)


CLIPS = {"train_arrival": (train_frame, 8.0), "horse_wagon": (wagon_frame, 9.0), "truck_convoy": (truck_frame, 6.0),
         "train_runaround": (runaround_frame, RA_SECONDS), "cargo_ship": (ship_frame, SHIP_SECONDS)}


# ---------------------------------------------------------------- sound tracks (the game's own sounds)

SOUNDS = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "assets", "octocraft", "sounds", "vehicle")
SR = 44100


def snd(name):
    out = subprocess.run([shutil.which("ffmpeg"), "-loglevel", "error", "-i", os.path.join(SOUNDS, name + ".ogg"), "-f", "s16le",
                          "-ac", "1", "-ar", str(SR), "-"], capture_output=True, check=True).stdout
    return np.frombuffer(out, dtype="<i2").astype(np.float32) / 32768


def mix(track, s, at, gain):
    i = int(at * SR)
    if i >= len(track):
        return
    n = min(len(s), len(track) - i)
    track[i:i + n] += s[:n] * gain


def runaround_audio(secs):
    _ra_static()
    tr = np.zeros(int(secs * SR), np.float32)
    chuffs = [snd(f"chuff{k}") for k in range(1, 5)]
    clack, whistle, brake = snd("clack"), snd("whistle"), snd("brake")
    n = len(RA_TRAVEL)
    last_ch, last_cl = 0.0, [0.0] * len(RA_LEN)
    braked = False
    r, m1, m2, m3, end = _moves()
    for t_move in (m1[0], m2[0], m3[0], end):                # a toot before each move, a long one to leave
        mix(tr, whistle[: int(SR * (0.5 if t_move != end else 2.0))], ARRIVE_T + t_move / 20 - 0.6, 0.35)
    for i in range(1, n):
        t = i / FPS
        loco = RA_TRAVEL[i][0]
        v = abs(loco - RA_TRAVEL[i - 1][0]) * FPS
        if abs(loco - last_ch) >= 1.1:
            last_ch = loco
            mix(tr, chuffs[i % 4], t, min(0.8, 0.25 + v * 0.08))
        for k in range(len(RA_LEN)):
            if abs(RA_TRAVEL[i][k] - last_cl[k]) >= 14:
                last_cl[k] = RA_TRAVEL[i][k]
                mix(tr, clack, t, min(0.5, 0.15 + v * 0.05))
        if not braked and t > ARRIVE_T - 2.6:
            braked = True
            mix(tr, brake, t, 0.35)
    return tr


def ship_audio(secs):
    tr = np.zeros(int(secs * SR), np.float32)
    eng, horn = snd("ship_engine"), snd("ship_horn")
    i = 0
    while i < len(tr):                                        # the engine loop, easing off as she slows
        n = min(len(eng), len(tr) - i)
        t = np.arange(i, i + n) / SR
        g = 0.25 + 0.35 * np.clip(1 - t / SHIP_BRAKE, 0, 1)
        tr[i:i + n] += eng[:n] * g
        i += n
    mix(tr, horn, 1.0, 0.5)
    mix(tr, horn, SHIP_BRAKE + 0.8, 0.6)
    return tr


AUDIO = {"train_runaround": runaround_audio, "cargo_ship": ship_audio}


def _one(args):
    name, i, path = args
    CLIPS[name][0](i).save(path)
    return i


def main(out, only=None):
    os.makedirs(out, exist_ok=True)
    ff = shutil.which("ffmpeg")
    for name, (fn, secs) in CLIPS.items():
        if only and name not in only:
            continue
        d = os.path.join(out, name + "_frames")
        os.makedirs(d, exist_ok=True)
        n = int(secs * FPS)
        with Pool(max(1, (os.cpu_count() or 2) - 1)) as pool:
            todo = [(name, i, os.path.join(d, f"f{i:04d}.png")) for i in range(n)]
            todo = [a for a in todo if not os.path.exists(a[2]) or os.path.getsize(a[2]) == 0]   # resume
            pool.map(_one, todo)
        mp4 = os.path.join(out, name + ".mp4")
        subprocess.run([ff, "-y", "-loglevel", "error", "-framerate", str(FPS), "-i", os.path.join(d, "f%04d.png"),
                        "-vf", "scale=trunc(iw/2)*2:trunc(ih/2)*2", "-c:v", "libx264", "-pix_fmt", "yuv420p", "-crf", "18", mp4],
                       check=True)
        if name in AUDIO:                                     # mux the sound in
            import wave
            a = AUDIO[name](secs)
            a = a / max(1.0, float(np.max(np.abs(a))) / 0.95)
            wav = os.path.join(out, name + ".wav")
            with wave.open(wav, "wb") as w:
                w.setnchannels(1)
                w.setsampwidth(2)
                w.setframerate(SR)
                w.writeframes((a * 32767).astype("<i2").tobytes())
            tmp = mp4 + ".tmp.mp4"
            subprocess.run([ff, "-y", "-loglevel", "error", "-i", mp4, "-i", wav, "-c:v", "copy", "-c:a", "aac", "-b:a", "160k",
                            "-shortest", tmp], check=True)
            os.replace(tmp, mp4)
        print(name, "->", mp4)


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2:] or None)
