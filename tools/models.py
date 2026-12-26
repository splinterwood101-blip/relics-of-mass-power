"""Turns the Blockbench models into the rigs, item models and textures the game uses. Run it again after changing a model:
    python3 tools/models.py
Keyframes are used exactly as Blockbench stores them (the same way that worked in Craftsmithing)."""
import base64, json, math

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

def rig(SRC, NAME, texture, RENAME={}):
    m = json.load(open(SRC))
    W, H = m['resolution']['width'], m['resolution']['height']
    groups = {g['uuid']: g for g in m['groups']}
    order, parent, owner = ['ROOT'], {'ROOT': None}, {}
    def walk(node, g):
        if isinstance(node, str): owner[node] = g; return
        u = node['uuid']; order.append(u); parent[u] = None if g == 'ROOT' else g
        for c in node['children']: walk(c, u)
    for n in m['outliner']: walk(n, 'ROOT')

    quads = {u: [] for u in order}
    for e in m['elements']:
        for face, d in e['faces'].items():
            u0, v0, u1, v1 = d['uv']
            if u0 == u1 or v0 == v1: continue  # the edge of a flat sheet
            if face == 'down' and e['from'][1] == e['to'][1]: continue  # a flat sheet is drawn from both sides already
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
        anims.append(f'                    java.util.Map.entry("{a["name"]}", new Rig.Anim({f(a["length"])}, {str(a["loop"] == "loop").lower()}, new float[][][]{{{", ".join(bones)}}}))')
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
    open(f'src/main/resources/assets/massrelics/textures/entity/{texture}.png', 'wb').write(base64.b64decode(m['textures'][0]['source'].split(',')[1]))
    print(len(m['elements']), 'cubes,', len(order), 'bones:', ', '.join(map(name, order)))

rig('blockbench/hector.bbmodel', 'HectorRig', 'hector', {'bone6': 'head'})
rig('blockbench/loot_chest.bbmodel', 'LootChestRig', 'loot_chest')
# the other chests are the same model in other colours, so only their pictures are needed
for n in ('better', 'nether', 'sculk', 'creaking'):
    a, b = (json.load(open(f'blockbench/loot_chest{x}.bbmodel')) for x in ('', '_' + n))
    assert a['elements'] == b['elements'], f'loot_chest_{n} has a different shape now: give it a rig of its own'
    open(f'src/main/resources/assets/massrelics/textures/entity/loot_chest_{n}.png', 'wb').write(base64.b64decode(b['textures'][0]['source'].split(',')[1]))

# ---------- relic items: java block models, made into item models that sit in the hand like vanilla items ----------
FLAT = {  # vanilla's own item/generated poses
    'ground': {'rotation': [0, 0, 0], 'translation': [0, 2, 0], 'scale': [0.5, 0.5, 0.5]},
    'head': {'rotation': [0, 180, 0], 'translation': [0, 13, 7], 'scale': [1, 1, 1]},
    'thirdperson_righthand': {'rotation': [0, 0, 0], 'translation': [0, 3, 1], 'scale': [0.55, 0.55, 0.55]},
    'firstperson_righthand': {'rotation': [0, -90, 25], 'translation': [1.13, 3.2, 1.13], 'scale': [0.68, 0.68, 0.68]},
    'fixed': {'rotation': [0, 180, 0], 'scale': [1, 1, 1]}}
def item(src, out, turn_round=False):
    m = json.load(open(f'blockbench/{src}.bbmodel'))
    w, h = m['resolution']['width'], m['resolution']['height']
    els = []
    for e in m['elements']:
        faces = {k: {'uv': [d['uv'][0] * 16 / w, d['uv'][1] * 16 / h, d['uv'][2] * 16 / w, d['uv'][3] * 16 / h], 'texture': '#0'} for k, d in e['faces'].items()}
        a, b = e['from'], e['to']
        if turn_round:  # the picture was painted on the north side; item slots show the south side
            a, b = [16 - b[0], a[1], 16 - b[2]], [16 - a[0], b[1], 16 - a[2]]
            faces = {{'north': 'south', 'south': 'north', 'east': 'west', 'west': 'east'}.get(k, k): d for k, d in faces.items()}
            for k in ('up', 'down'):
                if k in faces: faces[k]['rotation'] = 180
        els.append({'from': a, 'to': b, 'faces': faces})
    R = 'src/main/resources/assets/massrelics'
    json.dump({'textures': {'0': f'massrelics:item/{out}', 'particle': f'massrelics:item/{out}'}, 'gui_light': 'front', 'display': FLAT, 'elements': els},
              open(f'{R}/models/item/{out}.json', 'w'), indent=1)
    json.dump({'model': {'type': 'minecraft:model', 'model': f'massrelics:item/{out}'}}, open(f'{R}/items/{out}.json', 'w'), indent=1)
    open(f'{R}/textures/item/{out}.png', 'wb').write(base64.b64decode(m['textures'][0]['source'].split(',')[1]))
item('loose_tongue', 'loose_tongue', turn_round=True)

# ---------- the Stone Glutton: a moving model in the hand, still models in the inventory ----------
rig('blockbench/stone_glutton.bbmodel', 'StoneGluttonRig', 'stone_glutton')
def glutton():
    m = json.load(open('blockbench/stone_glutton.bbmodel'))
    R = 'src/main/resources/assets/massrelics'
    UP = 4.5  # lifts it to the middle of the item, so it turns around its own centre
    for name, tex in (('stone_glutton', 1), ('stone_glutton_awake', 2)):
        png = base64.b64decode(m['textures'][tex]['source'].split(',')[1])
        for kind in ('item', 'entity'): open(f'{R}/textures/{kind}/{name}.png', 'wb').write(png)
        bone = {}
        def walk(n, g):
            if isinstance(n, str): bone[n] = g
            else:
                for c in n['children']: walk(c, n['uuid'])
        for n in m['outliner']: walk(n, None)
        opened = next(a for a in m['animations'] if a['name'] == 'open')['animators']
        origin = {g['uuid']: g['origin'] for g in m['groups']}
        els = []
        for e in m['elements']:
            a, b = list(e['from']), list(e['to'])
            el = {}
            g = bone[e['uuid']]
            if tex == 2 and g:  # awake: the last frame of "open"
                last = {k['channel']: [float(k['data_points'][0][q]) for q in 'xyz'] for k in sorted(opened[g]['keyframes'], key=lambda k: k['time'])}
                p = last['position']
                a, b = [a[i] + p[i] for i in range(3)], [b[i] + p[i] for i in range(3)]
                o = [origin[g][i] + p[i] for i in range(3)]
                el['rotation'] = {'angle': last['rotation'][0], 'axis': 'x', 'origin': [o[0] + 8, o[1] + UP, o[2] + 8]}
            el['from'], el['to'] = [a[0] + 8, a[1] + UP, a[2] + 8], [b[0] + 8, b[1] + UP, b[2] + 8]
            el['faces'] = {k: {'uv': [v / 4 for v in d['uv']], 'texture': '#0'} for k, d in e['faces'].items()}
            els.append(el)
        third = {'rotation': [0, 0, 0], 'translation': [0, -1, 0], 'scale': [1, 1, 1]}
        first = {'rotation': [0, 28, 0], 'translation': [0, 3, 0], 'scale': [0.55, 0.55, 0.55]}
        display = {'gui': {'rotation': [25, 215, 0], 'translation': [0, 0, 0], 'scale': [1.15, 1.15, 1.15]}, 'ground': {'translation': [0, 2, 0], 'scale': [0.6, 0.6, 0.6]},
                   'fixed': {'rotation': [0, 0, 0], 'scale': [1, 1, 1]}, 'thirdperson_righthand': third, 'thirdperson_lefthand': third, 'firstperson_righthand': first, 'firstperson_lefthand': first}
        json.dump({'textures': {'0': f'massrelics:item/{name}', 'particle': f'massrelics:item/{name}'}, 'gui_light': 'side', 'display': display, 'elements': els}, open(f'{R}/models/item/{name}.json', 'w'), indent=1)
    still = {'type': 'minecraft:condition', 'property': 'minecraft:custom_model_data', 'index': 0,
             'on_true': {'type': 'minecraft:model', 'model': 'massrelics:item/stone_glutton_awake'}, 'on_false': {'type': 'minecraft:model', 'model': 'massrelics:item/stone_glutton'}}
    json.dump({'model': {'type': 'minecraft:select', 'property': 'minecraft:display_context', 'cases': [{'when': ['gui', 'ground', 'fixed', 'on_shelf'], 'model': still}],
                         'fallback': {'type': 'minecraft:special', 'base': 'massrelics:item/stone_glutton', 'model': {'type': 'massrelics:stone_glutton'}}}}, open(f'{R}/items/stone_glutton.json', 'w'), indent=1)
glutton()

# ---------- the Great Distraction: the rainbow in the globe flows outwards, the black and grey stay still ----------
def distraction(frames=40):
    import colorsys, io
    from PIL import Image
    item('great_distraction', 'great_distraction')
    R = 'src/main/resources/assets/massrelics'
    m = json.load(open('blockbench/great_distraction.bbmodel'))
    p = f'{R}/models/item/great_distraction.json'
    j = json.load(open(p))
    j['display'] = {**{k: v for k, v in FLAT.items() if k in ('ground', 'head', 'fixed')}, **m['display']}  # held the way it was posed in Blockbench
    json.dump(j, open(p, 'w'), indent=1)
    t = Image.open(io.BytesIO(base64.b64decode(m['textures'][0]['source'].split(',')[1]))).convert('RGBA')
    w, h = t.size
    out = Image.new('RGBA', (w, h * frames))
    for n in range(frames):
        for x in range(w):
            for y in range(h):
                r, g, b, a = t.getpixel((x, y))
                hue, s, v = colorsys.rgb_to_hsv(r / 255, g / 255, b / 255)
                if a and s > 0.3: r, g, b = (round(c * 255) for c in colorsys.hsv_to_rgb((hue - n / frames) % 1, s, v))
                out.putpixel((x, y + n * h), (r, g, b, a))
    out.save(f'{R}/textures/item/great_distraction.png')
    json.dump({'animation': {'frametime': 2}}, open(f'{R}/textures/item/great_distraction.png.mcmeta', 'w'))
distraction()

# ---------- its props, drawn here: . is empty ----------
def prop(name, colours, rows):
    from PIL import Image
    R = 'src/main/resources/assets/massrelics'
    im = Image.new('RGBA', (16, 16))
    for y, row in enumerate(rows):
        for x, c in enumerate(row):
            if c != '.': im.putpixel((x, y), tuple(int(colours[c][i:i + 2], 16) for i in (0, 2, 4)) + (255,))
    im.save(f'{R}/textures/item/{name}.png')
    json.dump({'parent': 'minecraft:item/generated', 'textures': {'layer0': f'massrelics:item/{name}'}}, open(f'{R}/models/item/{name}.json', 'w'), indent=1)
    json.dump({'model': {'type': 'minecraft:model', 'model': f'massrelics:item/{name}'}}, open(f'{R}/items/{name}.json', 'w'), indent=1)
prop('banana_peel', {'o': '6b4a10', 'y': 'f7d62e', 'd': 'd9a91c', 'w': 'fff3b0', 'b': '4a3208'}, [
    '................', '................', '.......bb.......', '......obbo......', '......oydo......', '.....oyydo......', '.....oywydo.....', '....oyywyydo....',
    '...oyyowyodyo...', '..oyyo.owo.odyo.', '.oyyo..oyo..oydo', '.oyo...oyo...odo', '.oo....oydo...oo', '........odo.....', '........oo......', '................'])
prop('tomato', {'o': '5e0d0d', 'r': 'd62a22', 'd': 'a81a18', 'l': 'f4695a', 'g': '3f9a2f', 'k': '23611c'}, [
    '................', '................', '.......kk.......', '....kk.kg.kk....', '....kggkggk.....', '...oorgggrroo...', '..orrrrkrrrrdo..', '..orllrrrrrrdo..',
    '..orllrrrrrrdo..', '..orlrrrrrrrdo..', '..orrrrrrrrddo..', '..orrrrrrrrddo..', '...orrrrrdddo...', '....oodddddo....', '......ooooo.....', '................'])

# ---------- the Dragon Pepper: a moving mill in the hand, a still one in the inventory ----------
rig('blockbench/dragon_pepper.bbmodel', 'DragonPepperRig', 'dragon_pepper')
def pepper():
    m = json.load(open('blockbench/dragon_pepper.bbmodel'))
    R = 'src/main/resources/assets/massrelics'
    open(f'{R}/textures/item/dragon_pepper.png', 'wb').write(base64.b64decode(m['textures'][0]['source'].split(',')[1]))
    K, mid = 0.34, (0, 9, 14)
    at = lambda p: [round((p[i] - mid[i]) * K + 8, 4) for i in range(3)]
    els = []
    for e in m['elements']:
        el = {'from': at(e['from']), 'to': at(e['to']), 'faces': {k: {'uv': [v / 8 for v in d['uv']], 'texture': '#0'} for k, d in e['faces'].items() if d['uv'][0] != d['uv'][2] and d['uv'][1] != d['uv'][3]}}
        r = e.get('rotation') or [0, 0, 0]
        for i in range(3):
            if r[i]: el['rotation'] = {'angle': r[i], 'axis': 'xyz'[i], 'origin': at(e['origin'])}
        els.append(el)
    display = {'gui': {'rotation': [28, 222, 0], 'translation': [-0.5, -0.5, 0], 'scale': [0.95, 0.95, 0.95]}, 'ground': {'translation': [0, 2, 0], 'scale': [0.6, 0.6, 0.6]}, 'fixed': {'rotation': [0, 90, 0], 'scale': [0.9, 0.9, 0.9]}}
    json.dump({'textures': {'0': 'massrelics:item/dragon_pepper', 'particle': 'massrelics:item/dragon_pepper'}, 'gui_light': 'side', 'display': display, 'elements': els}, open(f'{R}/models/item/dragon_pepper.json', 'w'), indent=1)
    still = {'type': 'minecraft:model', 'model': 'massrelics:item/dragon_pepper'}
    json.dump({'model': {'type': 'minecraft:select', 'property': 'minecraft:display_context', 'cases': [{'when': ['gui', 'ground', 'fixed', 'on_shelf'], 'model': still}],
                         'fallback': {'type': 'minecraft:special', 'base': 'massrelics:item/dragon_pepper', 'model': {'type': 'massrelics:dragon_pepper'}}}}, open(f'{R}/items/dragon_pepper.json', 'w'), indent=1)
pepper()

# ---------- the Earth Mirror: the ripples in its glass move ----------
def mirror(frames=18):
    import io
    from PIL import Image
    m = json.load(open('blockbench/earth_mirror.bbmodel'))
    R = 'src/main/resources/assets/massrelics'
    # built at half size, because an item model can't be this tall; the poses are twice as big to make up for it
    at = lambda p: [p[0] / 2 + 8, p[1] / 2 + 8, p[2] / 2 + 8]
    els = [{'from': at(e['from']), 'to': at(e['to']), 'faces': {k: {'uv': [v / 4 for v in d['uv']], 'texture': '#0'} for k, d in e['faces'].items()}} for e in m['elements']]
    double = lambda d: {**d, 'scale': [min(4, 2 * v) for v in d.get('scale', [1, 1, 1])]}
    display = {**{k: double(d) for k, d in m['display'].items()}, 'gui': {'rotation': [0, 180, 0], 'translation': [0, -7.6, 0], 'scale': [0.92, 0.92, 0.92]},
               'ground': {'translation': [0, -1, 0], 'scale': [0.6, 0.6, 0.6]}, 'fixed': {'translation': [0, -7.6, 0], 'scale': [0.92, 0.92, 0.92]}}
    json.dump({'textures': {'0': 'massrelics:item/earth_mirror', 'particle': 'massrelics:item/earth_mirror'}, 'gui_light': 'front', 'display': display, 'elements': els}, open(f'{R}/models/item/earth_mirror.json', 'w'), indent=1)
    json.dump({'model': {'type': 'minecraft:model', 'model': 'massrelics:item/earth_mirror'}}, open(f'{R}/items/earth_mirror.json', 'w'), indent=1)
    t = Image.open(io.BytesIO(base64.b64decode(m['textures'][0]['source'].split(',')[1]))).convert('RGBA')
    x0, y0, x1, y1 = m['elements'][0]['faces']['north']['uv']
    glass, h = t.crop((x0, y0, x1, y1)), y1 - y0
    out = Image.new('RGBA', (t.width, t.height * frames))
    for n in range(frames):
        f, s = t.copy(), n * h // frames
        f.paste(glass.crop((0, h - s, glass.width, h)), (x0, y0))
        f.paste(glass.crop((0, 0, glass.width, h - s)), (x0, y0 + s))
        out.paste(f, (0, n * t.height))
    out.save(f'{R}/textures/item/earth_mirror.png')
    json.dump({'animation': {'frametime': 4}}, open(f'{R}/textures/item/earth_mirror.png.mcmeta', 'w'))
    Image.new('RGBA', (8, 8), (255, 255, 255, 255)).save(f'{R}/textures/entity/glow.png')
mirror()
