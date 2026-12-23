"""Turns blockbench/hector.bbmodel into client/HectorRig.java and his texture. Run it again after changing the model:
    python3 tools/models.py
Keyframes are used exactly as Blockbench stores them (the same way that worked in Craftsmithing)."""
import base64, json, math

SRC, NAME = 'blockbench/hector.bbmodel', 'HectorRig'
RENAME = {'bone6': 'head'}
m = json.load(open(SRC))
W, H = m['resolution']['width'], m['resolution']['height']
groups = {g['uuid']: g for g in m['groups']}
order, parent, owner = ['ROOT'], {'ROOT': None}, {}
def walk(node, g):
    if isinstance(node, str): owner[node] = g; return
    u = node['uuid']; order.append(u); parent[u] = None if g == 'ROOT' else g
    for c in node['children']: walk(c, u)
for n in m['outliner']: walk(n, 'ROOT')

def turn(p, r, o):
    x, y, z = [p[i] - o[i] for i in range(3)]
    a, b, c = map(math.radians, r)
    y, z = y * math.cos(a) - z * math.sin(a), y * math.sin(a) + z * math.cos(a)
    x, z = x * math.cos(b) + z * math.sin(b), -x * math.sin(b) + z * math.cos(b)
    x, y = x * math.cos(c) - y * math.sin(c), x * math.sin(c) + y * math.cos(c)
    return [x + o[0], y + o[1], z + o[2]]
# corners of each face from the top-left of its picture, anticlockwise seen from outside
C = {'north': ['ttf', 'tff', 'fff', 'ftf'], 'south': ['ftt', 'fft', 'tft', 'ttt'], 'east': ['ttt', 'tft', 'tff', 'ttf'],
     'west': ['ftf', 'fff', 'fft', 'ftt'], 'up': ['ftf', 'ftt', 'ttt', 'ttf'], 'down': ['fft', 'fff', 'tff', 'tft']}
N = {'north': (0, 0, -1), 'south': (0, 0, 1), 'east': (1, 0, 0), 'west': (-1, 0, 0), 'up': (0, 1, 0), 'down': (0, -1, 0)}
quads = {u: [] for u in order}
for e in m['elements']:
    for face, d in e['faces'].items():
        u0, v0, u1, v1 = d['uv']
        if u0 == u1 or v0 == v1: continue  # the edge of a flat sheet
        for (cx, cy, cz), (u, v) in zip(C[face], [(u0, v0), (u0, v1), (u1, v1), (u1, v0)]):
            p = [e['from' if w == 'f' else 'to'][i] for i, w in enumerate((cx, cy, cz))]
            r = e.get('rotation') or [0, 0, 0]
            quads[owner[e['uuid']]] += turn(p, r, e['origin']) + [u / W, v / H] + turn(N[face], r, [0, 0, 0])
f = lambda v: f'{v:.4f}'.rstrip('0').rstrip('.').replace('-0', '0') + 'f' if abs(v) < 5e-5 else f'{v:.4f}'.rstrip('0').rstrip('.') + 'f'
arr = lambda xs: '{' + ', '.join(map(f, xs)) + '}'
name = lambda u: 'body' if u == 'ROOT' else RENAME.get(groups[u]['name'], groups[u]['name'])
anims = []
for a in m['animations']:
    bones = []
    for u in order:
        chans = []
        for ch in ('position', 'rotation', 'scale'):
            ks = sorted((k for k in a['animators'].get(u, {}).get('keyframes', []) if k['channel'] == ch), key=lambda k: k['time'])
            flat = [x for k in ks for x in [k['time']] + [float(str(k['data_points'][0].get(q, 0)).strip() or 0) for q in 'xyz']]
            chans.append('new float[]' + arr(flat) if flat else 'null')
        bones.append('{' + ', '.join(chans) + '}')
    anims.append(f'                    java.util.Map.entry("{a["name"]}", new Rig.Anim({f(a["length"])}, true, new float[][][]{{{", ".join(bones)}}}))')
idx = {u: i for i, u in enumerate(order)}
out = f'''package com.massrelics.client;

/** Made by tools/models.py from {SRC}: do not edit by hand. */
final class {NAME} {{
    static final Rig RIG = new Rig(
            new String[]{{{', '.join(f'"{name(u)}"' for u in order)}}},
            new int[]{{{', '.join(str(idx[parent[u]]) if parent[u] else '-1' for u in order)}}},
            new float[][]{{{', '.join(arr([0, 0, 0] if u == 'ROOT' else groups[u]['origin']) for u in order)}}},
            new float[][]{{{(','+chr(10)+'                    ').join(arr(quads[u]) for u in order)}}},
            java.util.Map.ofEntries(
{(','+chr(10)).join(anims)}));

    private {NAME}() {{}}
}}
'''
open(f'src/main/java/com/massrelics/client/{NAME}.java', 'w').write(out)
open('src/main/resources/assets/massrelics/textures/entity/hector.png', 'wb').write(base64.b64decode(m['textures'][0]['source'].split(',')[1]))
print(len(m['elements']), 'cubes,', len(order), 'bones:', ', '.join(map(name, order)))
